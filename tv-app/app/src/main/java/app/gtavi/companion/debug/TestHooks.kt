package app.gtavi.companion.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import app.gtavi.companion.data.PsnProfile
import app.gtavi.companion.data.Registration
import app.gtavi.companion.data.Store

/**
 * Hooks for the automated end-to-end test on the emulator (scripts/emulator).
 * Reachable only from adb: the receiver requires android.permission.DUMP, which apps can't hold.
 * Overrides live in memory only (gone when the app restarts) and may point only at the emulator's host (10.0.2.2) or localhost.
 */
object TestHooks {
    @Volatile var psnTokenUrl: String? = null
    @Volatile var trackerBase: String? = null
    @Volatile var replayDir: String? = null

    fun allowed(url: String) = Regex("^http://(10\\.0\\.2\\.2|127\\.0\\.0\\.1):\\d{2,5}$").matches(url)
}

class TestHookReceiver : BroadcastReceiver() {
    @android.annotation.SuppressLint("PrivateApi")
    private fun isEmulator() = runCatching {
        val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        get.invoke(null, "ro.kernel.qemu") == "1" || get.invoke(null, "ro.boot.qemu") == "1"
    }.getOrDefault(false)

    override fun onReceive(ctx: Context, i: Intent) {
        // Emulator only: on a real TV these hooks do nothing.
        if (!isEmulator()) { resultData = "refused"; Log.w("TestHooks", "not an emulator"); return }
        val v = i.getStringExtra("value") ?: ""
        val r = when (i.getStringExtra("cmd")) {
            "mock_base" -> if (TestHooks.allowed(v)) { TestHooks.psnTokenUrl = "$v/2.0/oauth/token"; TestHooks.trackerBase = v; "ok" } else "refused"
            "replay" -> when {
                v.isBlank() -> { TestHooks.replayDir = null; "ok" }
                TestHooks.allowed(v) -> {
                    // Download the recorded frames from the test machine into the app's own cache, then use them as the stream.
                    val pending = goAsync()
                    Thread {
                        val r = runCatching {
                            val dir = java.io.File(ctx.cacheDir, "replay").apply { deleteRecursively(); mkdirs() }
                            val names = java.net.URL("$v/frames/index.txt").readText().lines().map { it.trim() }
                                .filter { Regex("^[A-Za-z0-9_.-]+\\.(png|jpg)$").matches(it) }
                            names.forEach { n -> java.net.URL("$v/frames/$n").openStream().use { inp -> java.io.File(dir, n).outputStream().use { inp.copyTo(it) } } }
                            if (names.isEmpty()) error("no frames")
                            TestHooks.replayDir = dir.path
                            "ok"
                        }.getOrElse { Log.w("TestHooks", "replay download failed", it); "failed" }
                        Log.i("TestHooks", "replay -> $r")
                        pending.resultData = r
                        pending.finish()
                    }.start()
                    return
                }
                else -> "refused"
            }
            "fake_registration" -> if (TestHooks.allowed("http://$v:80")) {
                // Registration key text is hex, like a real PS5's; the mock console checks the wake credential against it.
                val key = "a1b2c3d4".toByteArray() + ByteArray(8)
                val store = Store(ctx)
                if (store.profiles().isEmpty()) store.addProfile(PsnProfile("PSN", Base64.encodeToString(ByteArray(8) { 7 }, Base64.NO_WRAP)))
                store.saveRegistration(Registration(v, true, key, ByteArray(16) { 1 }, store.profiles().last().label, "MockPS5"))
                "ok"
            } else "refused"
            "wipe" -> {
                // Fresh-user state for the next test run, but keep the downloaded translation model (saves a 30 MB download per run).
                // Delete the files and stop at once, so nothing still in memory can write the old values back.
                ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
                ctx.getSharedPreferences("secure_store", Context.MODE_PRIVATE).edit().clear().commit()
                listOf("settings.xml", "secure_store.xml").forEach { java.io.File(ctx.dataDir, "shared_prefs/$it").delete() }
                resultData = "ok"
                Log.i("TestHooks", "wipe -> ok")
                android.os.Process.killProcess(android.os.Process.myPid())
                return
            }
            "state" -> {
                val store = Store(ctx)
                "psn=${store.profiles().size},ps5=${if (store.registration() == null) 0 else 1},tracker=${if (store.trackerToken == null) 0 else 1}"
            }
            "reset" -> { TestHooks.psnTokenUrl = null; TestHooks.trackerBase = null; TestHooks.replayDir = null; "ok" }
            else -> "unknown"
        }
        Log.i("TestHooks", "${i.getStringExtra("cmd")} -> $r")
        resultData = r
    }
}
