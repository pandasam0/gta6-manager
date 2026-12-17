package app.gtavi.companion.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

object Perms {
    /**
     * Opens the "display over other apps" switch for this app (Android only lets the user flip it on the TV itself).
     * Tries the app's own page first, then the full list, then the app's info page. @return true if a screen opened.
     */
    fun openOverlaySettings(ctx: Context): Boolean {
        val pkg = Uri.parse("package:${ctx.packageName}")
        val tries = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        )
        for (i in tries) {
            val ok = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }
}
