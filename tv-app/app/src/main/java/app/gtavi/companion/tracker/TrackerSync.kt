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
class TrackerSync(ctx: Context, private val scope: CoroutineScope) {
    private val store = Store(ctx)
    val queue = EventQueue(ctx)
    @Volatile var categories: List<Category> = emptyList()
        private set
    @Volatile var plan: Plan? = null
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
                    if (now - lastOverview > 300_000 || wake) { categories = TrackerClient.overview(token); plan = TrackerClient.plan(token); lastOverview = now }
                    while (queue.size() > 0) {
                        val batch = queue.peek(50)
                        TrackerClient.push(token, batch)
                        queue.drop(batch.length())
                    }
                    wake = false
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

    fun stop() { job?.cancel() }
}
