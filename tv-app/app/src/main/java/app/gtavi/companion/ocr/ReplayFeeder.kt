package app.gtavi.companion.ocr

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Test only (enabled from adb via TestHooks.replayDir): feeds recorded game frames (PNG/JPG, played in name order)
 * into the same surface the Remote Play decoder renders into, so OCR, translation and the overlay run exactly as in play.
 * A frame named "*_motion.png" has a see-through background: the feeder paints a new colour behind it on every draw,
 * so its subtitle sits still over a picture that never stops changing (like real play).
 * A moving frame stays up for [motionHoldMs]: one OCR read takes ~6 s on the CI emulator, and with a 2.5 s hold the reads
 * locked onto the replay loop and kept skipping the same frames. The longer hold lets every read cycle catch it.
 */
class ReplayFeeder(
    private val source: FrameSource,
    private val dir: File,
    private val holdMs: Long = 2500,
    private val motionHoldMs: Long = 8000,
) {
    suspend fun run(onFrame: (String) -> Unit = {}) {
        val files = dir.listFiles { f -> f.name.endsWith(".png") || f.name.endsWith(".jpg") }?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) { Log.w("Replay", "no frames in $dir"); return }
        val dst = Rect(0, 0, source.width, source.height)
        while (coroutineContext.isActive) {
            for (f in files) {
                val bmp = BitmapFactory.decodeFile(f.path) ?: continue
                onFrame(f.name)
                Log.i("Replay", "frame ${f.name}")
                val motion = f.name.contains("_motion")
                val end = System.currentTimeMillis() + if (motion) motionHoldMs else holdMs
                var tick = 0
                while (System.currentTimeMillis() < end && coroutineContext.isActive) {
                    val c = runCatching { source.surface.lockCanvas(null) }.getOrNull() ?: break
                    try {
                        // Three brightness levels in turn: OCR samples land 1 or 2 draws apart, so every sample differs a lot
                        // from the one before and only the moving-picture read can catch the line.
                        if (motion) c.drawColor(Color.HSVToColor(floatArrayOf((tick * 47 % 360).toFloat(), 0.6f, floatArrayOf(0.2f, 0.55f, 0.9f)[tick++ % 3])))
                        c.drawBitmap(bmp, null, dst, null)
                    } finally { source.surface.unlockCanvasAndPost(c) }
                    delay(66) // ~15 fps, like a low-res stream
                }
                bmp.recycle()
            }
        }
    }
}
