package app.gtavi.companion.play

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import app.gtavi.companion.data.Store

/** The TV's HDMI inputs, and switching the screen to the one the PS5 is on. */
object TvInputs {
    data class Input(val id: String, val label: String, val connected: Boolean)

    fun list(ctx: Context): List<Input> {
        val tim = ctx.getSystemService(TvInputManager::class.java) ?: return emptyList()
        return runCatching {
            tim.tvInputList.filter { it.isPassthroughInput }.map {
                val connected = runCatching { tim.getInputState(it.id) == TvInputManager.INPUT_STATE_CONNECTED }.getOrDefault(false)
                Input(it.id, it.loadLabel(ctx)?.toString() ?: it.id, connected)
            }
        }.getOrDefault(emptyList())
    }

    /** Saved choice first, then a connected input whose name mentions PlayStation, then any connected input. */
    fun pick(ctx: Context): Input? {
        val all = list(ctx)
        val saved = Store(ctx).hdmiInputId
        return all.firstOrNull { it.id == saved }
            ?: all.firstOrNull { it.connected && (it.label.contains("PS", true) || it.label.contains("PlayStation", true)) }
            ?: all.firstOrNull { it.connected }
            ?: all.firstOrNull()
    }

    /** Opens the input in the TV's own viewer. Works from the background because the app holds the overlay permission. */
    fun switchTo(ctx: Context, input: Input): Boolean = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
