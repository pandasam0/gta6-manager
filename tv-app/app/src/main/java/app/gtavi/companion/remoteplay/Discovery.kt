package app.gtavi.companion.remoteplay

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

data class Console(val host: String, val ready: Boolean, val standby: Boolean, val name: String, val ps5: Boolean)

/** LAN discovery of PS5/PS4 (UDP broadcast). PS5 listens on 9302, PS4 on 987. */
object Discovery {
    private fun parse(text: String, from: String, ps5: Boolean): Console? {
        val lines = text.split('\n')
        val status = lines.firstOrNull() ?: return null
        val code = Regex("HTTP/1.1 (\\d+)").find(status)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val name = lines.firstOrNull { it.startsWith("host-name:") }?.substringAfter(':')?.trim() ?: ""
        return Console(from, code == 200, code == 620, name, ps5)
    }

    /** Sends a search and collects replies for [timeoutMs]. Pass [unicastHost] to query one known console. */
    fun scan(timeoutMs: Int = 1500, unicastHost: String? = null): List<Console> {
        val found = LinkedHashMap<String, Console>()
        for ((port, ps5) in listOf(9302 to true, 987 to false)) {
            try {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    sock.soTimeout = 400
                    val ver = if (ps5) "00030010" else "00020020"
                    val msg = "SRCH * HTTP/1.1\ndevice-discovery-protocol-version:$ver\n\n".toByteArray()
                    val dst = InetAddress.getByName(unicastHost ?: "255.255.255.255")
                    sock.send(DatagramPacket(msg, msg.size, dst, port))
                    val end = System.currentTimeMillis() + timeoutMs
                    val buf = ByteArray(2048)
                    while (System.currentTimeMillis() < end) {
                        try {
                            val p = DatagramPacket(buf, buf.size)
                            sock.receive(p)
                            parse(String(p.data, 0, p.length), p.address.hostAddress ?: continue, ps5)?.let { found[it.host] = it }
                        } catch (_: SocketTimeoutException) { }
                    }
                }
            } catch (_: Exception) { }
        }
        return found.values.toList()
    }
}
