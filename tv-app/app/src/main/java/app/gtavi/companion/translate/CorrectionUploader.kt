package app.gtavi.companion.translate

import android.content.Context
import android.util.Log
import app.gtavi.companion.data.Store
import app.gtavi.companion.tracker.TrackerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sends the player's corrections to the shared list in the tracker database, only when the TV is linked to the tracker.
 * Uses the TV's existing link token (no new keys). Anything not sent stays queued in the local database and is retried
 * at the next start or the next correction. A failure never affects translation.
 */
object CorrectionUploader {
    private val lock = Mutex()

    suspend fun flush(ctx: Context): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            val token = runCatching { Store(ctx).trackerToken }.getOrNull() ?: return@withLock 0
            val tr = Translator.get(ctx)
            var sent = 0
            for (f in tr.pendingCorrections()) {
                val ok = runCatching { TrackerClient.reportTranslation(token, f.en, f.machineAr, f.ar) }
                    .onFailure { Log.i("Corrections", "not sent yet: ${it.javaClass.simpleName}") }.getOrDefault(false)
                if (!ok) break
                tr.markUploaded(f); sent++
            }
            sent
        }
    }
}
