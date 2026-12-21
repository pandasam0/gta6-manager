package app.gtavi.companion.service

/**
 * chiaki-ng's quit reasons (ChiakiQuitReason in lib/include/chiaki/session.h, v1.10.1), in plain Arabic for the status
 * line on the phone page. The bare number ("انتهت الجلسة: 4") told the player nothing. No Android types: unit-tested.
 */
object QuitReason {
    const val STOPPED = 1
    const val CONNECTION_REFUSED = 3
    const val RP_IN_USE = 4
    const val RP_CRASH = 5
    const val VERSION_MISMATCH = 6
    const val CTRL_CONNECT_FAILED = 8
    const val REMOTE_DISCONNECTED = 11
    const val REMOTE_SHUTDOWN = 12
    const val PSN_REGIST_FAILED = 13

    fun text(code: Int): String? = when (code) {
        CONNECTION_REFUSED -> "الـ PS5 رفض الاتصال (تأكد أن Remote Play مفعّل في إعدادات الـ PS5)"
        RP_IN_USE -> "الـ PS5 مشغول بجلسة Remote Play ثانية"
        RP_CRASH -> "Remote Play في الـ PS5 علّق"
        VERSION_MISMATCH -> "نسخة Remote Play في الـ PS5 ما تتوافق"
        CTRL_CONNECT_FAILED -> "ما قدر يتصل بالـ PS5"
        REMOTE_DISCONNECTED -> "الـ PS5 قطع الاتصال"
        REMOTE_SHUTDOWN -> "الـ PS5 انطفى أو دخل السكون"
        PSN_REGIST_FAILED -> "تسجيل الـ PS5 ما عاد صالح، سجّله من جديد من الجوال"
        else -> null
    }
}
