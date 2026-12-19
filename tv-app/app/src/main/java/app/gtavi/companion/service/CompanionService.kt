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

class CompanionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var manager: SessionManager? = null
    private var controller: Controller? = null
    private var lock: WifiManager.MulticastLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app.gtavi.companion.completion.CompletionWatcher.ensureStarted(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("svc", "الخدمة", NotificationManager.IMPORTANCE_MIN))
        val n: Notification = NotificationCompat.Builder(this, "svc").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("رفيق ليونيدا يعمل").setOngoing(true).build()
        startForeground(1, n)
        lock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("rp").apply { setReferenceCounted(false); acquire() }
        app.gtavi.companion.setup.SetupServer.ensureStarted(applicationContext)
        if (controller == null) controller = Controller(applicationContext, scope).also { it.start() }
        if (manager == null) app.gtavi.companion.data.Store(applicationContext).clearLastCrash()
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
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, CompanionService::class.java))
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, CompanionService::class.java)) }
    }
}
