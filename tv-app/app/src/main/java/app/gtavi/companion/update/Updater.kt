package app.gtavi.companion.update

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import app.gtavi.companion.debug.TestHooks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from the app's own download link:
 *  1. read version.json; if newer, download leonida.apk in the background,
 *  2. check its size, SHA-256, package name and that it is signed with the same key as the installed app,
 *  3. when the player is on the app's screen, hand it to Android's installer: one press on «تثبيت».
 * Android itself refuses an update signed with another key; step 2 just avoids offering one that would fail.
 */
object Updater {
    private const val TAG = "Updater"
    private val lock = Mutex()
    @Volatile var ready: Pair<UpdateInfo, File>? = null
        private set
    /** Shown once per app process: a declined installer isn't reopened on every return to the screen. */
    @Volatile private var offeredCode = 0

    /** "0.1.67": shown on the TV's main screen and on the phone page. */
    fun installedName(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"

    fun installedCode(ctx: Context): Long =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode }.getOrDefault(Long.MAX_VALUE)

    /** Off in the automated emulator test (its mocks stand in for the internet) and in debug builds (instrumented tests). */
    private fun disabled(ctx: Context) = TestHooks.trackerBase != null || isEmulator() ||
        (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @android.annotation.SuppressLint("PrivateApi")
    private fun isEmulator() = runCatching {
        val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        get.invoke(null, "ro.kernel.qemu") == "1" || get.invoke(null, "ro.boot.qemu") == "1"
    }.getOrDefault(false)

    private const val PREFS = "updates"
    /** Whole downloads that didn't match version.json before that build is set aside (network drops don't count). */
    const val MAX_BAD_FILES = 3
    /** The downloaded file isn't the one version.json describes (as opposed to a dropped connection). */
    private class BadFile(msg: String) : Exception(msg)
    private fun rejectedKey(info: UpdateInfo) = "${info.versionCode}:${info.sha256}"

    /** Checks the link and downloads a newer build if there is one. Safe to call often; returns the ready update or null. */
    suspend fun check(ctx: Context): Pair<UpdateInfo, File>? = withContext(Dispatchers.IO) {
        if (disabled(ctx)) return@withContext null
        lock.withLock {
            val app = ctx.applicationContext
            val info = runCatching { UpdateInfo.parse(get(UpdateInfo.INFO_URL)) }.getOrNull() ?: return@withLock ready
            if (!info.isNewerThan(installedCode(app))) { cleanup(app, keep = null); ready = null; return@withLock null }
            ready?.takeIf { it.first.versionCode == info.versionCode && it.second.exists() }?.let { return@withLock it }
            // A build that failed the checks (e.g. signed with another key) isn't downloaded again until a new one is published.
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString("rejected", null) == rejectedKey(info)) return@withLock null
            val dir = File(app.cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "leonida-${info.versionCode}.apk")
            // A failed or cut-off download is tried again on the next check; only a file that fails the checks is set aside.
            // (Before, a dropped connection mid-download marked the build as rejected, so the TV never offered it.)
            val got = runCatching {
                if (!(apk.exists() && apk.length() == info.size && sha256(apk) == info.sha256)) download(info, apk)
            }.onFailure { Log.w(TAG, "update ${info.versionName} download failed: ${it.message}") }
            if (got.isFailure) {
                apk.delete()
                // A file that arrived whole but doesn't match version.json (a half-finished publish, a stale cache) is
                // tried again a few times, then set aside, so a bad file can't cost a 70 MB download every hour.
                if (got.exceptionOrNull() is BadFile) {
                    val n = prefs.getInt("bad:" + rejectedKey(info), 0) + 1
                    prefs.edit().putInt("bad:" + rejectedKey(info), n).apply()
                    if (n >= MAX_BAD_FILES) prefs.edit().putString("rejected", rejectedKey(info)).apply()
                }
                return@withLock null
            }
            val ok = runCatching { verify(app, info, apk) }.getOrDefault(false)
            if (!ok) { apk.delete(); prefs.edit().putString("rejected", rejectedKey(info)).apply(); return@withLock null }
            cleanup(app, keep = apk)
            (info to apk).also { ready = it; Log.i(TAG, "update ${info.versionName} ready") }
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000; c.instanceFollowRedirects = false
        c.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            // version.json is a few hundred bytes; read at most 16 KB.
            val bytes = c.inputStream.use { inp -> val out = java.io.ByteArrayOutputStream(); val b = ByteArray(4096)
                while (out.size() < 16_384) { val n = inp.read(b); if (n < 0) break; out.write(b, 0, n) }; out.toByteArray() }
            return String(bytes, Charsets.UTF_8)
        } finally { c.disconnect() }
    }

    private fun download(info: UpdateInfo, out: File) {
        val tmp = File(out.path + ".part")
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000; c.instanceFollowRedirects = false
        try {
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
            var total = 0L
            c.inputStream.use { inp -> tmp.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = inp.read(buf); if (n < 0) break; total += n; if (total > info.size) throw BadFile("too big"); o.write(buf, 0, n) }
            } }
            // A short read is a dropped connection; a full-size file with the wrong checksum is a bad file.
            if (total != info.size) throw java.io.IOException("size $total != ${info.size}")
            if (sha256(tmp) != info.sha256) throw BadFile("checksum mismatch")
            if (!tmp.renameTo(out)) error("rename failed")
        } finally { c.disconnect(); tmp.delete() }
    }

    /** Same package, newer version, same signing key as the installed app. */
    private fun verify(ctx: Context, info: UpdateInfo, apk: File): Boolean {
        if (apk.length() != info.size || sha256(apk) != info.sha256) return false
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val pkg = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        if (pkg.packageName != ctx.packageName || pkg.longVersionCode <= installedCode(ctx)) return false
        val mine = pm.getPackageInfo(ctx.packageName, flags).signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: return false
        val theirs = pkg.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: return false
        if (mine != theirs) { Log.w(TAG, "update signed with another key: needs a manual install"); return false }
        return true
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun cleanup(ctx: Context, keep: File?) {
        File(ctx.cacheDir, "updates").listFiles()?.filter { it != keep }?.forEach { it.delete() }
    }

    /**
     * On the app's own screen: open Android's installer for a ready update (once per app run).
     * The first time, Android asks to allow installs from this app; that switch is a one-time press.
     */
    suspend fun offer(activity: Activity, force: Boolean = false): Boolean {
        val (info, apk) = ready ?: return false
        if (!apk.exists() || (!force && offeredCode == info.versionCode)) return false
        offeredCode = info.versionCode
        val pm = activity.packageManager
        if (!pm.canRequestPackageInstalls()) {
            Toast.makeText(activity, "تحديث ${info.versionName} جاهز. فعّل «السماح بالتثبيت» لرفيق ليونيدا مرة وحدة، وارجع", Toast.LENGTH_LONG).show()
            val opened = runCatching {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName)))
            }.isSuccess || runCatching { activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }.isSuccess
            if (!opened) Toast.makeText(activity, "من الإعدادات: التطبيقات ← وصول خاص ← تثبيت التطبيقات غير المعروفة ← رفيق ليونيدا", Toast.LENGTH_LONG).show()
            return true
        }
        // Writing 70 MB into the installer session is disk work: off the main thread.
        return withContext(Dispatchers.IO) { runCatching { install(activity.applicationContext, apk) } }
            .onFailure { Log.w(TAG, "install failed to start", it) }.isSuccess
    }

    private fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName); setSize(apk.length())
        }
        val id = pi.createSession(params)
        try {
            pi.openSession(id).use { s ->
                apk.inputStream().use { inp -> s.openWrite("base.apk", 0, apk.length()).use { out -> inp.copyTo(out); s.fsync(out) } }
                val cb = Intent(ctx, InstallResultReceiver::class.java).setPackage(ctx.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                s.commit(PendingIntent.getBroadcast(ctx, id, cb, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { pi.abandonSession(id) }
            throw e
        }
    }
}

/** Android's answer to the install session: it first needs the player's «تثبيت», then reports the result. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i("Updater", "update installed")
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                Log.w("Updater", "install ended: $msg")
                if (!msg.contains("abort", true)) Toast.makeText(ctx, "ما تم التحديث: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}
