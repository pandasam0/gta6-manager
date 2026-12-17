package app.gtavi.companion.story

import android.content.Context
import app.gtavi.companion.translate.Glossary

/** Process-wide story log on the TV (plain prefs "story": dialogue text only, nothing secret). */
object SessionStory {
    @Volatile private var log: StoryLog? = null

    fun get(ctx: Context): StoryLog = log ?: synchronized(this) {
        log ?: run {
            val p = ctx.applicationContext.getSharedPreferences("story", Context.MODE_PRIVATE)
            StoryLog(object : Kv {
                override fun get(k: String) = p.getString(k, null)
                override fun put(k: String, v: String?) { p.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply() }
            }, Glossary(ctx.applicationContext))
        }.also { log = it }
    }
}
