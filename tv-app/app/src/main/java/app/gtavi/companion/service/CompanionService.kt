package app.gtavi.companion.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CompanionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var manager: SessionManager? = null
    private var controller: Controller? = null
    private var lock: WifiManager.MulticastLock? = null
    private var updates: kotlinx.coroutines.Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app.gtavi.companion.completion.CompletionWatcher.ensureStarted(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        // Only a start the player asked for clears the crash note; a sticky restart after a crash keeps it readable.
        if (intent?.getBooleanExtra(EXTRA_EXPLICIT, false) == true) app.gtavi.companion.data.Store(applicationContext).clearLastCrash()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("svc", "الخدمة", NotificationManager.IMPORTANCE_MIN))
        val n: Notification = NotificationCompat.Builder(this, "svc").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("رفيق ليونيدا يعمل").setOngoing(true).build()
        startForeground(1, n)
        lock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("rp").apply { setReferenceCounted(false); acquire() }
        app.gtavi.companion.setup.SetupServer.ensureStarted(applicationContext)
        if (controller == null) controller = Controller(applicationContext, scope).also { it.start() }
        if (updates == null) updates = scope.launch {
            // Download a newer build in the background (checked hourly); the installer opens when the player next
            // presses «افتح اللعبة» or opens the app's screen, or from the phone page.
            while (true) { app.gtavi.companion.update.Updater.check(applicationContext); kotlinx.coroutines.delay(3_600_000L) }
        }
        if (manager == null) manager = SessionManager(applicationContext, scope).also { it.start() }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        manager?.stop(); controller?.stop(); scope.cancel(); lock?.release(); super.onDestroy()
    }

    companion object {
        /** True while the service is started in this process (the TV screen uses it to tell "stopped" from "connecting"). */
        @Volatile var running = false
            private set
        private const val EXTRA_EXPLICIT = "explicit"

        private const val KEY_USER_STOPPED = "user_stopped"
        private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(app.gtavi.companion.data.Store.PLAIN_FILE, Context.MODE_PRIVATE)

        /** Set by «إيقاف» and kept across restarts: the screen and a reboot then leave the service stopped. */
        fun userStopped(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_USER_STOPPED, false)

        /** [explicit]: the player asked for it («تشغيل», «افتح اللعبة»), which also lifts a «إيقاف». */
        fun start(ctx: Context, explicit: Boolean = false) {
            if (explicit) prefs(ctx).edit().putBoolean(KEY_USER_STOPPED, false).apply()
            ctx.startForegroundService(Intent(ctx, CompanionService::class.java).putExtra(EXTRA_EXPLICIT, explicit))
        }

        fun stop(ctx: Context, byUser: Boolean = false) {
            if (byUser) prefs(ctx).edit().putBoolean(KEY_USER_STOPPED, true).apply()
            ctx.stopService(Intent(ctx, CompanionService::class.java))
        }
    }
}
