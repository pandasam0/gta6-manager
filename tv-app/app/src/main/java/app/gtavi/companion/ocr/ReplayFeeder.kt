package app.gtavi.companion.ocr

import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Test only (enabled from adb via TestHooks.replayDir): feeds recorded game frames (PNG/JPG, played in name order)
 * into the same surface the Remote Play decoder renders into, so OCR, translation and the overlay run exactly as in play.
 */
class ReplayFeeder(private val source: FrameSource, private val dir: File, private val holdMs: Long = 2500) {
    suspend fun run(onFrame: (String) -> Unit = {}) {
        val files = dir.listFiles { f -> f.name.endsWith(".png") || f.name.endsWith(".jpg") }?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) { Log.w("Replay", "no frames in $dir"); return }
        val dst = Rect(0, 0, source.width, source.height)
        while (coroutineContext.isActive) {
            for (f in files) {
                val bmp = BitmapFactory.decodeFile(f.path) ?: continue
                onFrame(f.name)
                Log.i("Replay", "frame ${f.name}")
                val end = System.currentTimeMillis() + holdMs
                while (System.currentTimeMillis() < end && coroutineContext.isActive) {
                    val c = runCatching { source.surface.lockCanvas(null) }.getOrNull() ?: break
                    try { c.drawBitmap(bmp, null, dst, null) } finally { source.surface.unlockCanvasAndPost(c) }
                    delay(66) // ~15 fps, like a low-res stream
                }
                bmp.recycle()
            }
        }
    }
}
