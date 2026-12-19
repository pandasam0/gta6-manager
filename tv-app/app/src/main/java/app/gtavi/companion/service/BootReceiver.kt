package app.gtavi.companion.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.gtavi.companion.data.Store

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (Store(ctx).autoStart && !CompanionService.userStopped(ctx)) runCatching { CompanionService.start(ctx) }
    }
}
