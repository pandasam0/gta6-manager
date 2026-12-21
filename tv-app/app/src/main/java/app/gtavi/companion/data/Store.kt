package app.gtavi.companion.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** One PSN account usable for Remote Play. Only the numeric account id is kept (no passwords, no PSN tokens). */
data class PsnProfile(val label: String, val accountIdB64: String) {
    fun accountId(): ByteArray = Base64.decode(accountIdB64, Base64.NO_WRAP)
}

data class Registration(val host: String, val ps5: Boolean, val registKey: ByteArray, val morning: ByteArray, val profileLabel: String, val nickname: String)

/** Secrets live in EncryptedSharedPreferences (Android Keystore master key). Plain settings are in a normal prefs file. */
class Store(ctx: Context) {
    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        ctx, "secure_store",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    val plain: SharedPreferences = ctx.getSharedPreferences(PLAIN_FILE, Context.MODE_PRIVATE)

    fun profiles(): List<PsnProfile> =
        (secure.getString("profiles", "") ?: "").split('\n').filter { it.contains('|') }.map {
            val (l, a) = it.split('|', limit = 2); PsnProfile(l, a)
        }

    fun addProfile(p: PsnProfile) {
        val all = profiles().filter { it.accountIdB64 != p.accountIdB64 } + p
        secure.edit().putString("profiles", all.joinToString("\n") { "${it.label.replace('|', ' ')}|${it.accountIdB64}" }).apply()
    }

    fun removeProfile(p: PsnProfile) {
        secure.edit().putString("profiles", profiles().filter { it != p }.joinToString("\n") { "${it.label}|${it.accountIdB64}" }).apply()
    }

    fun registration(): Registration? {
        val host = secure.getString("reg_host", null) ?: return null
        val key = secure.getString("reg_key", null) ?: return null
        val morning = secure.getString("reg_morning", null) ?: return null
        return Registration(
            host, secure.getBoolean("reg_ps5", true),
            Base64.decode(key, Base64.NO_WRAP), Base64.decode(morning, Base64.NO_WRAP),
            secure.getString("reg_profile", "") ?: "", secure.getString("reg_nick", "") ?: ""
        )
    }

    fun saveRegistration(r: Registration) {
        secure.edit().putString("reg_host", r.host).putBoolean("reg_ps5", r.ps5)
            .putString("reg_key", Base64.encodeToString(r.registKey, Base64.NO_WRAP))
            .putString("reg_morning", Base64.encodeToString(r.morning, Base64.NO_WRAP))
            .putString("reg_profile", r.profileLabel).putString("reg_nick", r.nickname).apply()
    }

    fun clearRegistration() { secure.edit().remove("reg_host").remove("reg_key").remove("reg_morning").apply() }

    /** Where the background session last got to, kept across restarts so the TV screen can show why it stopped. */
    fun saveLastRun(status: String, detail: String) {
        plain.edit().putString("last_status", status).putString("last_detail", detail).putLong("last_at", System.currentTimeMillis()).apply()
    }

    fun lastRun(): app.gtavi.companion.service.IdleStatus.Last? {
        val at = plain.getLong("last_at", 0L)
        if (at == 0L) return null
        return app.gtavi.companion.service.IdleStatus.Last(
            plain.getString("last_status", "") ?: "", plain.getString("last_detail", "") ?: "", at, plain.getString(KEY_CRASH, null))
    }

    fun clearLastCrash() { plain.edit().remove(KEY_CRASH).apply() }

    var autoStart: Boolean
        get() = plain.getBoolean("auto_start", true)
        set(v) { plain.edit().putBoolean("auto_start", v).apply() }

    /** 2 = 540p, 3 = 720p, 4 = 1080p (see service.Resolution). 1080p by default: game subtitles are too small to read
     *  at 540p; the session steps down one size at a time on its own if a size keeps giving no picture. */
    var resolutionPreset: Int
        get() = plain.getInt("res_preset", 4)
        // A new choice in Settings starts over: the size the app stepped down to was for the old choice.
        set(v) { plain.edit().putInt("res_preset", v).remove("res_cap").apply() }

    /** A smaller size the app stepped down to after the chosen one gave no picture (kept across restarts). */
    var resolutionCap: Int?
        get() = plain.getInt("res_cap", 0).takeIf { it > 0 }
        set(v) { plain.edit().apply { if (v == null) remove("res_cap") else putInt("res_cap", v) }.apply() }

    /** Look of the Arabic line, from ready-made choices (defaults match the earlier fixed look: 26sp, 70% box, 70% width, 90px). */
    var subtitleStyle: app.gtavi.companion.overlay.SubtitleStyle
        get() = app.gtavi.companion.overlay.SubtitleStyle(
            plain.getInt("st_size", 1), plain.getInt("st_color", 0), plain.getInt("st_bg", 2),
            plain.getInt("st_font", 1), plain.getInt("st_w", 1), plain.getInt("st_h", 1))
        set(v) { plain.edit().putInt("st_size", v.size).putInt("st_color", v.color).putInt("st_bg", v.background)
            .putInt("st_font", v.font).putInt("st_w", v.width).putInt("st_h", v.height).apply() }

    /** Put the Arabic exactly over the English subtitle line (off = fixed place near the bottom, as before). */
    var subtitleOverLine: Boolean
        get() = plain.getBoolean("st_over", false)
        set(v) { plain.edit().putBoolean("st_over", v).apply() }

    /** Random 256-bit link token for the tracker (encrypted at rest). Only sha256(token) is stored server side. */
    var trackerToken: String?
        get() = secure.getString("tracker_token", null)
        set(v) { secure.edit().apply { if (v == null) remove("tracker_token") else putString("tracker_token", v) }.apply() }

    /** Token created for a pairing that is not yet approved. */
    var pendingToken: String?
        get() = secure.getString("pending_token", null)
        set(v) { secure.edit().apply { if (v == null) remove("pending_token") else putString("pending_token", v) }.apply() }

    /** Key in the phone-setup page address (LAN only). Stays the same so a saved bookmark keeps working. */
    val setupKey: String
        get() = secure.getString("setup_key", null) ?: ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }.also { secure.edit().putString("setup_key", it).apply() }

    /** TV input (HDMI) the PS5 is plugged into; null = pick automatically. */
    var hdmiInputId: String?
        get() = plain.getString("hdmi_input", null)
        set(v) { plain.edit().apply { if (v == null) remove("hdmi_input") else putString("hdmi_input", v) }.apply() }

    var panelKey: Int
        get() = plain.getInt("panel_key", android.view.KeyEvent.KEYCODE_PROG_YELLOW)
        set(v) { plain.edit().putInt("panel_key", v).apply() }

    fun translateRegion(id: String): Boolean =
        TranslationPolicy.translatable(id) && plain.getBoolean("tr_$id", TranslationPolicy.defaultOn(id))

    fun setTranslateRegion(id: String, on: Boolean) { plain.edit().putBoolean("tr_$id", on).apply() }

    var pauseKey: Int
        get() = plain.getInt("pause_key", android.view.KeyEvent.KEYCODE_PROG_BLUE)
        set(v) { plain.edit().putInt("pause_key", v).apply() }

    /** Remote key that opens "wrong translation" for the line on screen (default: green). */
    var reportKey: Int
        get() = plain.getInt("report_key", android.view.KeyEvent.KEYCODE_PROG_GREEN)
        set(v) { plain.edit().putInt("report_key", v).apply() }

    /** "Explain slang" mode. Off by default; the owner decides. */
    /** Reconnect on its own when the PS5 picture freezes without the session ending (on by default). */
    var restartFrozenStream: Boolean
        get() = plain.getBoolean("restart_frozen", true)
        set(v) { plain.edit().putBoolean("restart_frozen", v).apply() }

    var explainSlang: Boolean
        get() = plain.getBoolean("explain_slang", false)
        set(v) { plain.edit().putBoolean("explain_slang", v).apply() }

    companion object {
        const val PLAIN_FILE = "settings"
        const val KEY_CRASH = "last_crash"

        /**
         * One-time move to this release's reading defaults, on the plain settings file (no Keystore at app start).
         * Older versions stored 540p/720p from the Settings button and, on "save regions", the old short subtitle
         * strip; both would keep the new defaults from ever applying. A subtitle strip the player moved by hand is kept.
         */
        fun migrateReadingDefaults(plain: android.content.SharedPreferences) {
            val ver = plain.getInt("prefs_v", 0)
            if (ver >= 3) return
            val e = plain.edit()
            if (ver < 2) {
                val old = mapOf("l" to 0.08f, "t" to 0.84f, "r" to 0.92f, "b" to 0.95f)
                val atOld = old.all { (k, v) ->
                    val key = "rg_subtitle_$k"
                    !plain.contains(key) || runCatching { kotlin.math.abs(plain.getFloat(key, v) - v) < 0.001f }.getOrDefault(true)
                }
                if (atOld) old.keys.forEach { e.remove("rg_subtitle_$it") }
            }
            // v2 and v3 both go back to the default picture size: v3 because 540p was set on Dec 21 only to get around
            // the missing picture (fixed in this version), and subtitles are too small to read at 540p.
            e.remove("res_preset").remove("res_cap")
            e.putInt("prefs_v", 3).apply()
        }
    }
}
