package app.gtavi.companion.service

/**
 * One Arabic line that says why no Arabic subtitle is showing (or that all is well) and what fixes it.
 * Shown on the TV's app screen, sent with the TV's status to the tracker, and shown on the phone page.
 * No Android types: unit-tested.
 */
object Diagnosis {
    data class Input(
        val overlayAllowed: Boolean,
        val connected: Boolean,
        val connectedForMs: Long,
        val frames: Long,
        val lastFrameAgeMs: Long,
        val modelReady: Boolean,
        val subtitleTranslationOn: Boolean,
        val paused: Boolean,
        /** OCR reads of the subtitle strip in this session, and how many of them found dialogue. */
        val stripReads: Long,
        val dialogueReads: Long,
        val linesShown: Long,
        val msSinceLastLine: Long?,
        /**
         * Where the picture stops while none is readable, stage by stage (-1 = not known):
         * video samples from the PS5, pictures out of the decoder, pictures drawn by the GPU, pictures that reached the reader.
         */
        val samplesIn: Long = -1,
        val decoded: Long = -1,
        val drawn: Long = -1,
        val arrivals: Long = -1,
        /** The error that stopped the picture, if one was seen (GPU setup, drawing or opening the picture). */
        val pictureError: String? = null,
    )

    /** After this long connected with no dialogue found, the game's own subtitles are probably off. */
    const val NO_DIALOGUE_AFTER_MS = 4 * 60_000L

    fun of(i: Input): String = when {
        !i.overlayAllowed -> "صلاحية العرض فوق التطبيقات مقفلة، فالترجمة ما تقدر تطلع فوق اللعبة: افتح التطبيق واضغط «صلاحية العرض فوق التطبيقات» وفعّلها"
        !i.connected -> ""   // the connection status already says what is happening
        i.frames == 0L -> noPicture(i)
        i.lastFrameAgeMs > 5_000 -> "الصورة من الـ PS5 واقفة، يعيد الاتصال تلقائيًا"
        !i.modelReady -> "نموذج الترجمة ما تحمّل بعد (يحتاج نت أول مرة)، يعيد المحاولة كل دقيقة"
        !i.subtitleTranslationOn -> "ترجمة الحوار مطفية في إعدادات التطبيق"
        i.paused -> "الترجمة موقفة مؤقتًا بزر الريموت"
        i.stripReads == 0L && i.connectedForMs > 30_000 -> "الصورة توصل بس قراءة النص ما بدأت"
        i.dialogueReads >= 5 && i.linesShown == 0L -> "يقرأ الإنجليزي بس الترجمة العربية ما طلعت"
        i.dialogueReads == 0L && i.connectedForMs > NO_DIALOGUE_AFTER_MS ->
            "ما شفت حوار إنجليزي أسفل الشاشة من أكثر من 4 دقائق؛ إذا فيه كلام وما يطلع، شغّل Subtitles في إعدادات اللعبة وكبّر حجمها"
        i.linesShown == 0L -> "يقرأ أسفل الشاشة، بانتظار أول جملة حوار"
        else -> "يترجم: ${i.linesShown} جملة" + (i.msSinceLastLine?.let { "، آخرها قبل ${ago(it)}" } ?: "")
    }

    /** Names the stage where the picture stops, so a problem on the TV can be told apart from one on the PS5. */
    private fun noPicture(i: Input): String {
        val err = i.pictureError?.let { " ($it)" } ?: ""
        return when {
            i.samplesIn == 0L -> "متصل بس الـ PS5 ما أرسل صورة بعد"
            i.samplesIn > 0 && i.decoded == 0L -> "الـ PS5 يرسل صورة بس فك الفيديو في التلفزيون ما طلع شي$err"
            i.decoded > 0 && i.drawn == 0L -> "فك الفيديو شغال بس رسم الصورة للقراءة ما اشتغل$err"
            i.arrivals > 0 -> "الصورة توصل بس ما تنفتح للقراءة$err"
            else -> "متصل بس ما وصلت صورة من الـ PS5 بعد$err"
        }
    }

    private fun ago(ms: Long): String {
        val s = ms / 1000
        return when { s < 60 -> "$s ث"; s < 3600 -> "${s / 60} د"; else -> "${s / 3600} س" }
    }
}
