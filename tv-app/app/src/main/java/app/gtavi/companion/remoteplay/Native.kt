package app.gtavi.companion.remoteplay

import android.view.Surface

interface RegistCallback {
    /** Called from a native thread. */
    fun onResult(ok: Boolean, message: String?, registKey: ByteArray?, morning: ByteArray?, nickname: String?)
}

interface SessionCallback {
    /** Called from a native thread. */
    fun onConnected()
    fun onQuit(reason: Int, reasonStr: String?)
}

object Native {
    init { System.loadLibrary("rpbridge") }

    external fun registStart(host: String, ps5: Boolean, accountId: ByteArray, pin: Int, cb: RegistCallback): Long
    external fun registStop(ptr: Long)

    external fun sessionStart(
        host: String, ps5: Boolean, registKey: ByteArray, morning: ByteArray, accountId: ByteArray,
        width: Int, height: Int, fps: Int, bitrate: Int, h265: Boolean, surface: Surface, cb: SessionCallback
    ): Long

    /** [video samples from the PS5, their bytes, pictures the decoder produced, last decoder error (0 = none)] */
    external fun sessionStats(ptr: Long): LongArray
    external fun sessionStop(ptr: Long)
}
