package app.gtavi.companion

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.gtavi.companion.ocr.FrameSource
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The picture's real path on the TV: H.264 video, as the PS5 sends it, decoded by the device's own decoder into
 * FrameSource.surface, then read back as pixels. Until Dec 21 nothing tested this path: the emulator runs fed pictures
 * with a canvas, and on the TV the decoder's frames could not be opened (no picture at any size).
 *
 * The test video is made on the device by its H.264 encoder: a bright block in the top-left quarter on a dark picture,
 * so the read-back also proves the picture is upright and not mirrored.
 */
@RunWith(AndroidJUnit4::class)
class PicturePathTest {
    private class Packet(val data: ByteArray, val flags: Int)

    @Test fun decodedVideoIsReadable540p() = decodeAndRead(960, 540)
    @Test fun decodedVideoIsReadable720p() = decodeAndRead(1280, 720)
    @Test fun decodedVideoIsReadable1080p() = decodeAndRead(1920, 1080)

    /** The self-check the app runs on the TV at start: the shipped clip through this device's decoder, GPU step and OCR. */
    @Test fun appSelfCheckPasses() {
        val r = kotlinx.coroutines.runBlocking { app.gtavi.companion.ocr.PictureSelfCheck.run(androidx.test.core.app.ApplicationProvider.getApplicationContext()) }!!
        assertTrue(r.line, r.ok)
    }

    /** The test feeder (and anything else that draws with a canvas) still reaches the reader through the new path. */
    @Test fun canvasDrawingIsReadable() {
        val source = FrameSource(960, 540)
        try {
            val end = System.currentTimeMillis() + 5_000
            while (source.framesSeen == 0L && System.currentTimeMillis() < end) {
                val c = source.surface.lockCanvas(null)
                try {
                    c.drawColor(Color.BLACK)
                    c.drawRect(Rect(0, 0, 480, 270), android.graphics.Paint().apply { color = Color.WHITE })
                } finally { source.surface.unlockCanvasAndPost(c) }
                Thread.sleep(50)
            }
            assertTrue("no picture reached the reader: ${source.setupError ?: source.drawError ?: source.readError}", source.framesSeen > 0)
            assertUpright(source)
        } finally { source.close() }
    }

    /**
     * For the record only (never fails): the old path, decoder straight into an RGBA reader. On the TV it gave no frame.
     * The result shows in the test report as the reason this test was skipped.
     */
    @Test fun oldDirectPathForTheRecord() {
        val (w, h) = 960 to 540
        val packets = encode(w, h)
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 4)
        val t = HandlerThread("old").apply { start() }
        var arrived = 0; var opened = 0; var err: String? = null
        reader.setOnImageAvailableListener({ r ->
            arrived++
            try { r.acquireLatestImage()?.let { opened++; it.close() } } catch (e: Exception) { err = "${e.javaClass.simpleName}: ${e.message}" }
        }, Handler(t.looper))
        try { decode(w, h, packets, reader.surface) { opened > 0 || err != null } } catch (e: Exception) { err = err ?: e.toString() }
        reader.close(); t.quitSafely()
        assumeTrue("old direct path on this device: arrived=$arrived opened=$opened error=$err", false)
    }

    private fun decodeAndRead(w: Int, h: Int) {
        val packets = encode(w, h)
        val source = FrameSource(w, h)
        try {
            assertTrue("GPU path did not start: ${source.setupError}", source.setupError == null)
            decode(w, h, packets, source.surface) { source.framesSeen > 0 }
            assertTrue("no readable picture at ${w}x$h: drawn=${source.drawn} arrived=${source.arrivals} " +
                "error=${source.drawError ?: source.readError}", source.framesSeen > 0)
            assertUpright(source)
        } finally { source.close() }
    }

    /** Top-left quarter bright, bottom-right quarter dark. */
    private fun assertUpright(source: FrameSource) {
        val bright = mean(source.crop(0.05f, 0.05f, 0.45f, 0.45f))
        val dark = mean(source.crop(0.55f, 0.55f, 0.95f, 0.95f))
        assertTrue("picture not as drawn: top-left $bright, bottom-right $dark", bright > 170 && dark < 70)
    }

    private fun mean(b: Bitmap?): Int {
        requireNotNull(b) { "no crop" }
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return (px.sumOf { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3L } / px.size).toInt()
    }

    /** About one second of H.264 from the device's encoder (in-band SPS/PPS first, as the PS5 stream carries them). */
    private fun encode(w: Int, h: Int, count: Int = 20): List<Packet> {
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val out = mutableListOf<Packet>()
        val info = MediaCodec.BufferInfo()
        var queued = 0; var eos = false
        val end = System.currentTimeMillis() + 20_000
        try {
            while (!eos && System.currentTimeMillis() < end) {
                if (queued <= count) {
                    val i = enc.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        if (queued == count) enc.queueInputBuffer(i, 0, 0, queued * 33_333L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        else {
                            val img = enc.getInputImage(i)!!
                            for ((p, plane) in img.planes.withIndex()) {
                                val pw = if (p == 0) w else w / 2; val ph = if (p == 0) h else h / 2
                                val buf = plane.buffer
                                val ps = plane.pixelStride
                                val top = ByteArray((pw - 1) * ps + 1); val bottom = ByteArray(top.size)
                                for (x in 0 until pw) {
                                    top[x * ps] = (if (p != 0) 128 else if (x < pw / 2) 235 else 16).toByte()
                                    bottom[x * ps] = (if (p != 0) 128 else 16).toByte()
                                }
                                for (y in 0 until ph) {
                                    val row = if (y < ph / 2) top else bottom
                                    // Interleaved chroma (pixel stride 2): write only this plane's own bytes.
                                    if (ps == 1) { buf.position(y * plane.rowStride); buf.put(row) }
                                    else for (x in 0 until pw) buf.put(y * plane.rowStride + x * ps, row[x * ps])
                                }
                            }
                            enc.queueInputBuffer(i, 0, w * h * 3 / 2, queued * 33_333L, 0)
                        }
                        queued++
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    if (info.size > 0) {
                        val b = enc.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size)
                        out += Packet(ByteArray(info.size).also { b.get(it) }, info.flags)
                    }
                    eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    enc.releaseOutputBuffer(o, false)
                }
            }
        } finally { enc.stop(); enc.release() }
        assertTrue("encoder gave nothing", out.size > 2)
        return out
    }

    /** Decodes like the app's native bridge does: no codec data up front, low latency, every picture rendered. */
    private fun decode(w: Int, h: Int, packets: List<Packet>, surface: android.view.Surface, done: () -> Boolean) {
        // Same two tries as the native bridge: low latency first, then without it (the emulator's decoder refuses it).
        var dec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            dec.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply { setInteger("low-latency", 1) }, surface, null, 0)
        } catch (e: Exception) {   // CodecException, IllegalArgumentException or IllegalStateException
            dec.release()
            dec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            dec.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h), surface, null, 0)
        }
        dec.start()
        val info = MediaCodec.BufferInfo()
        var next = 0
        val end = System.currentTimeMillis() + 15_000
        try {
            while (System.currentTimeMillis() < end) {
                if (next < packets.size) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val p = packets[next]
                        dec.getInputBuffer(i)!!.apply { clear(); put(p.data) }
                        dec.queueInputBuffer(i, 0, p.data.size, next * 33_333L, 0)
                        next++
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) dec.releaseOutputBuffer(o, info.size != 0)
                if (done() && next >= packets.size) break
                if (next >= packets.size) Thread.sleep(20)
            }
            Thread.sleep(300)   // last rendered pictures reach the reader
        } finally { dec.stop(); dec.release() }
    }
}
