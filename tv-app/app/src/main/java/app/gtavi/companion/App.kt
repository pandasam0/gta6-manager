package app.gtavi.companion

import android.app.Application
import android.util.Log
import app.gtavi.companion.data.Store

/**
 * ML Kit downloads the translation model through Android's DownloadManager. When another app holds that database
 * at the same moment, ML Kit's own thread throws "database is locked" and would crash the app with a system dialog
 * (seen once in 66 emulator runs, during the first model download). In that one case, restart quietly instead:
 * Android restarts the background service right away and the model download carries on.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { Store.migrateReadingDefaults(getSharedPreferences(Store.PLAIN_FILE, MODE_PRIVATE)) }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            if (isDownloadDbLock(e)) {
                Log.w("App", "DownloadManager database busy on ${t.name}; restarting quietly")
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
            // Kept so the TV screen can say why it stopped after the app restarts (written synchronously: the process is dying).
            runCatching {
                getSharedPreferences(app.gtavi.companion.data.Store.PLAIN_FILE, MODE_PRIVATE).edit()
                    .putString(app.gtavi.companion.data.Store.KEY_CRASH, app.gtavi.companion.service.IdleStatus.crashSummary(e))
                    .putLong("last_at", System.currentTimeMillis()).commit()
            }
            previous?.uncaughtException(t, e)
        }
    }

    private fun isDownloadDbLock(e: Throwable): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is android.database.sqlite.SQLiteException && c.stackTrace.any { it.className.startsWith("android.app.DownloadManager") }) return true
            c = c.cause
        }
        return false
    }
}
