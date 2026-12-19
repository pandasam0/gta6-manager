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

    /** Session stage to the tracker when it changes, or every 2 minutes. An older database without 0008 just ignores it. */
    private fun heartbeat(token: String, now: Long) {
        val line = AppState.status.value + (AppState.detail.value.takeIf { it.isNotBlank() }?.let { " | $it" } ?: "")
        if (line == beatSent && now - beatAt < 120_000) return
        if (runCatching { TrackerClient.heartbeat(token, line, AppState.frames.value, version) }.isSuccess) { beatSent = line; beatAt = now }
        else beatAt = now   // missing function or network: try again in 2 minutes, not every pass
    }

    fun stop() { job?.cancel() }
}
