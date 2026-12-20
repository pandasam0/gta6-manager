package app.gtavi.companion.ocr

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface

/**
 * Owns the ImageReader that the MediaCodec renders into. Frames are never displayed.
 * We hold only the most recent image and copy out crops on demand (cheap: one small region, not the full frame).
 */
class FrameSource(val width: Int, val height: Int) {
    private val thread = HandlerThread("frames").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 4)
    val surface: Surface get() = reader.surface

    @Volatile var framesSeen = 0L
        private set
    @Volatile private var lastImageNs = 0L

    init {
        reader.setOnImageAvailableListener({ r ->
            // Drop frames immediately; the decoder must never stall on us. Crops use acquireLatestImage on demand.
            framesSeen++
            lastImageNs = System.nanoTime()
        }, handler)
    }

    fun msSinceLastFrame(): Long = if (lastImageNs == 0L) Long.MAX_VALUE else (System.nanoTime() - lastImageNs) / 1_000_000

    /** Newest frame we hold. Kept until a newer one arrives, so every region due in the same pass gets a picture
     *  (acquireLatestImage returns null until the next frame). One of the reader's 4 buffers. */
    private var held: android.media.Image? = null

    /** Crop a fractional region of the newest frame into a new Bitmap (ARGB_8888). Null if no frame yet. */
    @Synchronized
    fun crop(l: Float, t: Float, r: Float, b: Float): Bitmap? {
        val fresh = try { reader.acquireLatestImage() } catch (e: Exception) { null }
        if (fresh != null) { held?.close(); held = fresh }
        val img = held ?: return null
        return run {
            val plane = img.planes[0]
            val buf = plane.buffer
            val rowStride = plane.rowStride
            val pix = plane.pixelStride
            val x0 = (l.coerceIn(0f, 1f) * img.width).toInt()
            val y0 = (t.coerceIn(0f, 1f) * img.height).toInt()
            val x1 = (r.coerceIn(0f, 1f) * img.width).toInt().coerceAtLeast(x0 + 1)
            val y1 = (b.coerceIn(0f, 1f) * img.height).toInt().coerceAtLeast(y0 + 1)
            val w = x1 - x0
            val h = y1 - y0
            val out = IntArray(w * h)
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
                    out[o++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    i += pix
                }
            }
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }
    }

    @Synchronized
    fun close() {
        held?.close(); held = null
        reader.setOnImageAvailableListener(null, null)
        reader.close()
        thread.quitSafely()
    }
}
