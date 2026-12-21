package app.gtavi.companion.remoteplay

import app.gtavi.companion.data.Registration
import app.gtavi.companion.data.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.coroutines.resume

/** PS5 actions shared by the TV screens and the phone setup page. All functions block or suspend: call them off the main thread. */
object Ps5 {
    @Volatile var registState: String = ""
        private set

    /**
     * Registers this TV with the PS5 using the 8-digit code shown on PS5: Settings > System > Remote Play > Link Device.
     * [hostOrBlank] empty = find the console on the network.
     */
    suspend fun register(store: Store, pin: Int, hostOrBlank: String): Result<String> {
        val profile = store.profiles().lastOrNull() ?: return Result.failure(IllegalStateException("سجّل دخول PSN أول"))
        registState = "جاري البحث عن الـ PS5..."
        val host = hostOrBlank.trim().ifEmpty {
            Discovery.scan(2000).let { l -> l.firstOrNull { it.ps5 } ?: l.firstOrNull() }?.host
                ?: return Result.failure<String>(IllegalStateException("ما لقيت الـ PS5 على الشبكة. تأكد أنه شغّال وعلى نفس الواي فاي")).also { registState = "" }
        }
        registState = "جاري التسجيل مع $host..."
        var ptr = 0L
        val res = withTimeoutOrNull(40_000) {
            suspendCancellableCoroutine<Result<String>> { cont ->
                ptr = Native.registStart(host, true, profile.accountId(), pin, object : RegistCallback {
                    override fun onResult(ok: Boolean, message: String?, registKey: ByteArray?, morning: ByteArray?, nickname: String?) {
                        if (!cont.isActive) return   // timed out already: the user was told it failed, so don't save
                        val r = if (ok && registKey != null && morning != null) {
                            store.saveRegistration(Registration(host, true, registKey, morning, profile.label, nickname ?: ""))
                            Result.success(nickname?.ifBlank { null } ?: host)
                        } else Result.failure(IllegalStateException("فشل التسجيل: ${message ?: "خطأ"}. تأكد من الرمز وأن شاشة ربط الجهاز مفتوحة على الـ PS5"))
                        if (cont.isActive) cont.resume(r)
                    }
                })
                if (ptr == 0L && cont.isActive) cont.resume(Result.failure(IllegalStateException("تعذّر بدء التسجيل")))
            }
        } ?: Result.failure(IllegalStateException("انتهى الوقت بدون رد من الـ PS5"))
        if (ptr != 0L) runCatching { Native.registStop(ptr) }
        registState = res.fold({ "تم التسجيل مع $it" }, { it.message ?: "فشل" })
        return res
    }

    /**
     * Wakes the console from rest mode (same UDP "WAKEUP" packet chiaki sends).
     * The credential is the registration key text read as a hex number.
     */
    fun wake(reg: Registration) {
        val keyText = String(reg.registKey.takeWhile { it != 0.toByte() }.toByteArray(), Charsets.US_ASCII).trim()
        val hex = keyText.takeWhile { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        val credential = hex.toULongOrNull(16) ?: return
        val ver = if (reg.ps5) "00030010" else "00020020"
        val port = if (reg.ps5) 9302 else 987
        val msg = ("WAKEUP * HTTP/1.1\nclient-type:vr\nauth-type:R\nmodel:w\napp-type:r\n" +
            "user-credential:$credential\ndevice-discovery-protocol-version:$ver\n\n").toByteArray()
        runCatching {
            DatagramSocket().use { s ->
                s.broadcast = true
                val dst = InetAddress.getByName(reg.host)
                repeat(3) { s.send(DatagramPacket(msg, msg.size, dst, port)); Thread.sleep(150) }
            }
        }
    }

    /** Wakes the PS5 if needed and waits until Remote Play is ready. @return true when ready. */
    suspend fun wakeAndWait(start: Registration, store: Store? = null, timeoutMs: Long = 35_000, onStep: (String) -> Unit = {}): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        var sent = false
        var reg = start
        var searched = false
        while (System.currentTimeMillis() < end) {
            var c = Discovery.scan(1000, reg.host).firstOrNull()
            if (c == null && !searched && store != null) {
                // Nothing at the saved address: find the PS5 on the network once (its address may have changed), then wake it there.
                searched = true
                Ps5Locator.relocate(store, reg)?.let { reg = it; sent = false; c = Discovery.scan(1000, reg.host).firstOrNull() }
            }
            if (c?.ready == true) return true
            if (!sent || c == null || c.standby) { onStep("تشغيل الـ PS5..."); wake(reg); sent = true }
            delay(2000)
        }
        return false
    }
}
