package app.gtavi.companion.tracker

import android.content.Context
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Flushes the offline queue and keeps the category overview (for matching + "remaining for you") fresh. */
class TrackerSync(private val ctx: Context, private val scope: CoroutineScope) {
    private val store = Store(ctx)
    private var beatSent: String? = null
    private var beatAt = 0L
    private val version: String by lazy { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault("") }
    val queue = EventQueue(ctx)
    @Volatile var categories: List<Category> = emptyList()
        private set
    private var job: Job? = null
    @Volatile private var wake = false

    fun enqueue(e: JSONObject) { queue.add(e); wake = true; AppState.trackerInfo.value = info() }

    private fun info() = "طابور الإرسال: ${queue.size()}"

    fun start() {
        job = scope.launch(Dispatchers.IO) {
            var lastOverview = 0L
            while (isActive) {
                val token = store.trackerToken
                if (token == null) { AppState.trackerInfo.value = "المتتبع غير مربوط"; delay(5000); continue }
                try {
                    val now = System.currentTimeMillis()
                    if (now - lastOverview > 300_000 || wake) { categories = TrackerClient.overview(token); lastOverview = now }
                    while (queue.size() > 0) {
                        val batch = queue.peek(50)
                        TrackerClient.push(token, batch)
                        queue.drop(batch.length())
                    }
                    wake = false
                    heartbeat(token, now)
                    AppState.trackerInfo.value = "المتتبع متصل. " + info()
                } catch (e: TrackerClient.Unauthorized) {
                    AppState.trackerInfo.value = "الربط ملغي. اربط من جديد"; store.trackerToken = null
                } catch (e: Exception) {
                    AppState.trackerInfo.value = "المتتبع غير متاح الآن، سيعاد الإرسال. " + info()
                }
                repeat(15) { if (!wake) delay(1000) }
            }
        }
    }

    /**
     * Session stage to the tracker: at most once every 90 s, and when unchanged only every 10 minutes
     * (the waiting loop flips between two lines every few seconds). The PS5's address is left out.
     * An older database without 0008 just ignores it.
     */
    private fun heartbeat(token: String, now: Long) {
        // Order matters: the server keeps 200 characters, so the long advice of the self-check goes last.
        val ocr = AppState.ocrMs.takeIf { it > 0 }?.let { " | OCR " + if (it < 1000) "${(it + 50) / 100 * 100}ms" else "${(it + 500) / 1000}s" } ?: ""
        val raw = AppState.status.value + AppState.selfCheck.takeIf { it.isNotBlank() }?.let { " | " + it.take(60) }.orEmpty() + (AppState.detail.value.takeIf { it.isNotBlank() }?.let { " | $it" } ?: "") + ocr +
            // Without the "how long ago" part, which changes every few seconds and would send a write every 90 s.
            (AppState.diagnosis.value.substringBefore("، آخرها قبل").takeIf { it.isNotBlank() }?.let { " | $it" } ?: "")
        val line = raw.replace(Regex("\\s*\\([0-9a-fA-F:.]{3,}\\)"), "")
        val gap = now - beatAt
        if (gap < 90_000 || (line == beatSent && gap < 600_000)) return
        if (runCatching { TrackerClient.heartbeat(token, line, AppState.frames.value, version) }.isSuccess) { beatSent = line; beatAt = now }
        else beatAt = now   // missing function or network: try again in 2 minutes, not every pass
    }

    fun stop() { job?.cancel() }
}
