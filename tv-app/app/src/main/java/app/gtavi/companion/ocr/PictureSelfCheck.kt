package app.gtavi.companion.ocr

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import app.gtavi.companion.data.Regions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Proves on the TV itself, with no PS5 and nothing for the player to do, that the picture can be read:
 * plays a 2-second 1080p H.264 clip shipped with the app (one English line where game subtitles sit) through this
 * device's own video decoder, the GPU step and the reader, then reads the line with the same text recognition.
 * Runs once each time the app starts; the result goes into the TV's status line (and so to the tracker).
 */
object PictureSelfCheck {
    data class Result(val ok: Boolean, val line: String)

    private const val ASSET = "selfcheck.mp4"
    private const val EXPECTED = "going tonight"

    suspend fun run(ctx: Context): Result = withContext(Dispatchers.IO) {
        try { check(ctx) } catch (t: Throwable) {
            Log.w("SelfCheck", "failed", t)
            Result(false, "فحص الصورة ✗: ${t.javaClass.simpleName} ${t.message ?: ""}".take(110))
        }
    }

    private suspend fun check(ctx: Context): Result {
        val ex = MediaExtractor()
        ctx.assets.openFd(ASSET).use { ex.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val w = fmt.getInteger(MediaFormat.KEY_WIDTH); val h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
        val source = FrameSource(w, h)
        var dec: MediaCodec? = null
        try {
            source.setupError?.let { return Result(false, "فحص الصورة ✗: $it") }
            dec = open(fmt, source.surface)
            decodeAll(dec, ex, source)
            if (source.framesSeen == 0L) {
                val why = source.readError ?: source.drawError
                return Result(false, "فحص الصورة ✗: " + when {
                    source.drawn == 0L -> "فك الفيديو ما طلع صورة"
                    else -> "الصورة ما تنفتح للقراءة"
                } + (why?.let { " ($it)" } ?: ""))
            }
            val r = Regions.defaults().first { it.id == Regions.SUBTITLE }
            val crop = source.crop(r.l, r.t, r.r, r.b) ?: return Result(false, "فحص الصورة ✗: ما قدر يقص السطر")
            val engine = OcrEngine()
            val text = try { engine.read(crop) } finally { engine.close() }
            return if (text.contains(EXPECTED, ignoreCase = true)) Result(true, "فحص الصورة ✓ (${w}×$h)")
            else Result(false, "فحص الصورة ✗: الصورة توصل بس القراءة طلعت «${text.take(40)}»")
        } finally {
            runCatching { dec?.stop() }; runCatching { dec?.release() }
            ex.release()
            source.close()
        }
    }

    /** Same two tries as the Remote Play decoder: low latency first, then without it. */
    private fun open(fmt: MediaFormat, surface: Surface): MediaCodec {
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        var dec = MediaCodec.createDecoderByType(mime)
        try {
            dec.configure(MediaFormat(fmt).apply { setInteger("low-latency", 1) }, surface, null, 0)
        } catch (e: MediaCodec.CodecException) {
            dec.release()
            dec = MediaCodec.createDecoderByType(mime)
            dec.configure(fmt, surface, null, 0)
        }
        dec.start()
        return dec
    }

    private fun decodeAll(dec: MediaCodec, ex: MediaExtractor, source: FrameSource) {
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        val end = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end) {
            if (!inputDone) {
                val i = dec.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                    if (n < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                    else { dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                }
            }
            val o = dec.dequeueOutputBuffer(info, 10_000)
            if (o >= 0) {
                dec.releaseOutputBuffer(o, info.size != 0)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        // The last pictures pass the GPU step and reach the reader.
        val settle = System.currentTimeMillis() + 1_000
        while (source.framesSeen == 0L && System.currentTimeMillis() < settle) Thread.sleep(20)
        Thread.sleep(200)
    }
}
