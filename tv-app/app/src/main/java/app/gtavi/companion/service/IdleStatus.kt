package app.gtavi.companion.service

/**
 * What the TV screen says while the background service is not running.
 * The old fixed "غير متصل" gave no clue whether setup was missing, the service was never started, or it stopped on an error.
 */
object IdleStatus {
    data class Last(val status: String, val detail: String, val atMs: Long, val crash: String?)

    /** Main line on the screen. */
    fun headline(registered: Boolean, hasProfile: Boolean): String = when {
        !hasProfile -> "الإعداد ما كمل: اضغط «الإعداد من الجوال» واربط حساب PSN"
        !registered -> "الإعداد ما كمل: اضغط «الإعداد من الجوال» وسجّل الـ PS5 برمز الربط"
        else -> "الخدمة متوقفة: اضغط «تشغيل» أو «افتح اللعبة»"
    }

    /** Second line: where the last run stopped, so a stop on the real TV can be read off the screen. Null when there is nothing to say. */
    fun lastRun(last: Last?, nowMs: Long): String? {
        if (last == null || (last.status.isBlank() && last.crash.isNullOrBlank())) return null
        val ago = ago(nowMs - last.atMs)
        val parts = mutableListOf<String>()
        if (last.status.isNotBlank()) parts += "آخر حالة ($ago): ${last.status}"
        if (last.detail.isNotBlank()) parts += last.detail
        if (!last.crash.isNullOrBlank()) parts += "توقف بسبب خطأ: ${last.crash}"
        return parts.joinToString(" | ")
    }

    fun ago(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> "قبل ${s} ث"
            s < 3600 -> "قبل ${s / 60} د"
            s < 86_400 -> "قبل ${s / 3600} س"
            else -> "قبل ${s / 86_400} يوم"
        }
    }

    /** Short crash text for the screen: exception type and first line of the message, capped. */
    fun crashSummary(e: Throwable): String {
        var root: Throwable = e
        var steps = 0
        while (steps++ < 10) { val c = root.cause ?: break; if (c === root) break; root = c }
        val msg = (root.message ?: "").lineSequence().firstOrNull().orEmpty().trim()
        return (root.javaClass.simpleName + if (msg.isNotEmpty()) ": $msg" else "").take(160)
    }
}
