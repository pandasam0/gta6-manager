package app.gtavi.companion.ocr

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface

/**
 * Owns the ImageReader the picture is read from. Frames are never displayed.
 * The decoder does not write into the reader itself: it renders into [GlFrameBridge], which draws each frame into the
 * reader as plain RGBA (a TV's hardware decoder can't write RGBA, and the reader then got no readable frame at all).
 * Every new frame is taken off the reader as it arrives (so the decoder never waits on OCR) and held until the next
 * one replaces it; regions read their change grid or copy their crop from the held frame.
 */
class FrameSource(val width: Int, val height: Int) {
    companion object { const val SIG_W = 48; const val SIG_H = 12 }

    private val thread = HandlerThread("frames").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 4)
    // Declared before [bridge]: its setup writes setupError.
    /** Why the GPU path could not start, or why the newest picture could not be opened: shown in the TV's status. */
    @Volatile var setupError: String? = null
        private set
    @Volatile var readError: String? = null
        private set
    /** Null only if the GPU path could not start (then the decoder writes into the reader directly, as before). */
    private val bridge: GlFrameBridge? = try { GlFrameBridge(width, height, reader.surface) } catch (t: Throwable) {
        Log.w("FrameSource", "GPU path failed, decoder writes straight to the reader", t)
        setupError = "GPU: ${t.message}".take(120); null
    }
    /** Where the decoder (or the test feeder) draws. */
    val surface: Surface get() = bridge?.inputSurface ?: reader.surface

    @Volatile var framesSeen = 0L
        private set
    /** Pictures that reached the reader, readable or not (more than [framesSeen] means they could not be opened). */
    @Volatile var arrivals = 0L
        private set
    /** Frames the GPU drew into the reader (0 while the decoder gives nothing). */
    val drawn: Long get() = bridge?.drawn ?: 0L
    val drawError: String? get() = bridge?.drawError
    @Volatile private var lastImageNs = 0L
    private val lock = Any()
    private var held: Image? = null
    /** Number of the held frame (0 = none yet): a region with nothing new since its last look is skipped. */
    @Volatile var frameSeq = 0L
        private set
    private var closed = false

    init {
        reader.setOnImageAvailableListener({ r ->
            arrivals++
            val img = try { r.acquireLatestImage() } catch (e: Exception) {
                readError = "${e.javaClass.simpleName}: ${e.message}".take(120); null
            } ?: return@setOnImageAvailableListener
            synchronized(lock) {
                if (closed) { img.close(); return@setOnImageAvailableListener }
                held?.close(); held = img; frameSeq++
            }
            framesSeen++
            lastImageNs = System.nanoTime()
        }, handler)
    }

    fun msSinceLastFrame(): Long = if (lastImageNs == 0L) Long.MAX_VALUE else (System.nanoTime() - lastImageNs) / 1_000_000

    private inline fun <T> withFrame(block: (Image) -> T): T? = synchronized(lock) { held?.let(block) }

    private fun box(img: Image, l: Float, t: Float, r: Float, b: Float): IntArray {
        val x0 = (l.coerceIn(0f, 1f) * img.width).toInt()
        val y0 = (t.coerceIn(0f, 1f) * img.height).toInt()
        val x1 = (r.coerceIn(0f, 1f) * img.width).toInt().coerceIn(x0 + 1, img.width.coerceAtLeast(x0 + 1))
        val y1 = (b.coerceIn(0f, 1f) * img.height).toInt().coerceIn(y0 + 1, img.height.coerceAtLeast(y0 + 1))
        return intArrayOf(x0, y0, x1, y1)
    }

    /**
     * 48x12 grayscale grid of a region (each cell the mean of 3x3 sample points), read straight from the held frame:
     * the change check needs no full copy. Same scale as before: (3R + 6G + B) / 10.
     */
    fun signature(l: Float, t: Float, r: Float, b: Float): IntArray? = withFrame { img ->
        val p = img.planes[0]; val buf = p.buffer; val rs = p.rowStride; val ps = p.pixelStride
        val (x0, y0, x1, y1) = box(img, l, t, r, b).let { listOf(it[0], it[1], it[2], it[3]) }
        val cw = (x1 - x0).toFloat() / SIG_W; val ch = (y1 - y0).toFloat() / SIG_H
        IntArray(SIG_W * SIG_H) { i ->
            val gx = i % SIG_W; val gy = i / SIG_W
            var sum = 0
            for (sy in 0 until 3) for (sx in 0 until 3) {
                val x = (x0 + (gx + (sx + 0.5f) / 3f) * cw).toInt().coerceIn(x0, x1 - 1)
                val y = (y0 + (gy + (sy + 0.5f) / 3f) * ch).toInt().coerceIn(y0, y1 - 1)
                val o = y * rs + x * ps
                sum += ((buf.get(o).toInt() and 0xFF) * 3 + (buf.get(o + 1).toInt() and 0xFF) * 6 + (buf.get(o + 2).toInt() and 0xFF)) / 10
            }
            sum / 9
        }
    }

    /** Crop a fractional region of the held frame into a new Bitmap (ARGB_8888). Null if no frame yet.
     *  Pixels are copied under the lock; the Bitmap is made after it, so the frames thread is not held up. */
    fun crop(l: Float, t: Float, r: Float, b: Float): Bitmap? {
        var w = 0; var h = 0
        val out = withFrame { img ->
            val plane = img.planes[0]
            val buf = plane.buffer
            val rowStride = plane.rowStride
            val pix = plane.pixelStride
            val bx = box(img, l, t, r, b)
            val x0 = bx[0]; val y0 = bx[1]
            w = bx[2] - x0; h = bx[3] - y0
            val px = IntArray(w * h)
            val row = ByteArray(w * pix)
            for (y in 0 until h) {
                buf.position((y0 + y) * rowStride + x0 * pix)
                buf.get(row, 0, w * pix)
                var o = y * w
                var i = 0
                while (i < row.size) {
                    val rr = row[i].toInt() and 0xFF
                    val gg = row[i + 1].toInt() and 0xFF
                    val bb = row[i + 2].toInt() and 0xFF
                    px[o++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    i += pix
                }
            }
            px
        } ?: return null
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        bridge?.release()
        reader.setOnImageAvailableListener(null, null)
        synchronized(lock) { closed = true; held?.close(); held = null }
        reader.close()
        thread.quitSafely()
    }
}
