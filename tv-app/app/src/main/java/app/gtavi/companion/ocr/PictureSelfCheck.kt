package app.gtavi.companion.ocr

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import app.gtavi.companion.data.Regions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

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

    /** One check at a time in the whole app: two at once would hold two decoders (a TV may have only one). */
    private val running = AtomicBoolean(false)

    /** Null when a check is already running. Never throws (but passes on cancellation). */
    suspend fun run(ctx: Context): Result? = withContext(Dispatchers.IO) {
        if (!running.compareAndSet(false, true)) return@withContext null
        try { check(ctx) } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.w("SelfCheck", "failed", t)
            Result(false, "فحص الصورة ✗: ${t.javaClass.simpleName} ${t.message ?: ""}".take(60))
        } finally { running.set(false) }
    }

    private suspend fun check(ctx: Context): Result {
        val ex = MediaExtractor()
        var source: FrameSource? = null
        var dec: MediaCodec? = null
        try {
            ctx.assets.openFd(ASSET).use { ex.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val w = fmt.getInteger(MediaFormat.KEY_WIDTH); val h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
            // Like the PS5 stream: the stream header (SPS/PPS, with start codes) goes in as the first input, not as setup data.
            val header = listOf("csd-0", "csd-1").mapNotNull { k -> fmt.getByteBuffer(k)?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } } }
            listOf("csd-0", "csd-1").forEach { fmt.removeKey(it) }
            val source = FrameSource(w, h).also { source = it }
            source.setupError?.let { return Result(false, "فحص الصورة ✗: $it") }
            dec = open(fmt, source.surface)
            decodeAll(dec, ex, source, header.fold(ByteArray(0)) { a, b -> a + b })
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
            val text = try { withTimeoutOrNull(8_000) { engine.read(crop) } ?: "" } finally { engine.close() }
            return if (text.contains(EXPECTED, ignoreCase = true)) Result(true, "فحص الصورة ✓ (${w}×$h)")
            else Result(false, "فحص الصورة ✗: القراءة طلعت «${text.take(25)}»")
        } finally {
            runCatching { dec?.stop() }; runCatching { dec?.release() }
            runCatching { ex.release() }
            runCatching { source?.close() }
        }
    }

    /** Same tries as the Remote Play decoder: low latency first, then without it. A refused decoder is always released
     *  (configure can refuse with CodecException, IllegalArgumentException or IllegalStateException). */
    private fun open(fmt: MediaFormat, surface: Surface): MediaCodec {
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        for (lowLatency in listOf(true, false)) {
            val dec = MediaCodec.createDecoderByType(mime)
            try {
                dec.configure(MediaFormat(fmt).apply { if (lowLatency) setInteger("low-latency", 1) }, surface, null, 0)
                dec.start()
                return dec
            } catch (e: Exception) {
                runCatching { dec.release() }
                if (!lowLatency) throw e
            }
        }
        error("unreachable")
    }

    private fun decodeAll(dec: MediaCodec, ex: MediaExtractor, source: FrameSource, header: ByteArray) {
        val info = MediaCodec.BufferInfo()
        var headerSent = header.isEmpty()
        var inputDone = false
        val end = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end) {
            if (!headerSent) {
                val i = dec.dequeueInputBuffer(10_000)
                if (i >= 0) { dec.getInputBuffer(i)!!.apply { clear(); put(header) }; dec.queueInputBuffer(i, 0, header.size, 0, 0); headerSent = true }
            } else if (!inputDone) {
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
