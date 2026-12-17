package app.gtavi.companion.tracker

import app.gtavi.companion.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.security.SecureRandom

/** Starts a tracker pairing code and waits in the background until the phone approves it (supabase 0006_tv_link). */
object TrackerLinker {
    @Volatile var code: String? = null
        private set
    @Volatile var error: String? = null
        private set
    private var startedAt = 0L
    private var failedAt = 0L
    private var job: Job? = null

    /** Returns a fresh-enough code, starting a new pairing if needed. Blocking network call: run off the main thread. */
    @Synchronized
    fun ensureCode(store: Store, scope: CoroutineScope): String? {
        if (store.trackerToken != null) return null
        val c = code
        if (c != null && System.currentTimeMillis() - startedAt < 12 * 60_000 && job?.isActive == true) return c
        if (error != null && System.currentTimeMillis() - failedAt < 20_000) return null // don't hit the server on every 3 s page poll
        val token = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        store.pendingToken = token
        return try {
            val newCode = TrackerClient.linkStart(token)
            code = newCode; error = null; startedAt = System.currentTimeMillis()
            job?.cancel()
            job = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    delay(3000)
                    val st = runCatching { TrackerClient.linkStatus(token) }.getOrDefault("error")
                    if (st == "approved") { store.trackerToken = token; store.pendingToken = null; code = null; break }
                    if (st == "expired" || st == "none") { code = null; break }
                }
            }
            newCode
        } catch (e: Exception) {
            error = "تعذّر الاتصال بالمتتبع"; failedAt = System.currentTimeMillis(); null
        }
    }
}
