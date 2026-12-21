package app.gtavi.companion.remoteplay

import android.util.Log
import app.gtavi.companion.data.Registration
import app.gtavi.companion.data.Store

/**
 * Finds the registered PS5 again when it no longer answers at its saved address.
 * Routers hand out addresses that can change (after a restart or when a lease runs out); the app kept asking the old
 * address only, and the PS5 looked "not on the network" although it was on and in the same room.
 */
object Ps5Locator {
    /**
     * Which console in a broadcast answer is ours: the PS5 whose name matches the registered one,
     * or the only PS5 that answered when the name was never saved. Two unnamed matches are left alone (could be a guest's).
     */
    fun pick(found: List<Console>, nickname: String): Console? {
        val ps5s = found.filter { it.ps5 }
        // The saved name comes from registration, which keeps at most 31 bytes (a long name can end cut mid-letter):
        // a long saved name also matches the start of the full name the network search reports.
        val want = nickname.trim().trimEnd('\uFFFD').trim()
        if (want.isNotEmpty()) return ps5s.firstOrNull {
            val name = it.name.trim()
            name.equals(want, ignoreCase = true) || (want.length >= 12 && name.startsWith(want, ignoreCase = true))
        }
        return ps5s.singleOrNull()
    }

    /** Broadcast search; when our PS5 now has another address, saves it and returns the updated registration. */
    fun relocate(store: Store, reg: Registration, timeoutMs: Int = 1500): Registration? {
        val c = pick(Discovery.scan(timeoutMs), reg.nickname) ?: return null
        if (c.host == reg.host) return null
        Log.i("Ps5Locator", "PS5 moved to a new address")
        return reg.copy(host = c.host).also { store.saveRegistration(it) }
    }
}
