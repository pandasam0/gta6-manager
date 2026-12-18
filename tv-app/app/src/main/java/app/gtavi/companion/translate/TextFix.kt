package app.gtavi.companion.translate

/** Cleans common OCR mistakes before translation, and builds the normalized lookup key. */
object TextFix {
    private val letters = Regex("[A-Za-z]")

    fun fix(raw: String): String {
        var s = raw.replace("\r", "")
        s = s.replace(Regex("-\\s*\n\\s*"), "")          // broken words across lines
        s = s.replace(Regex("\\s*\n\\s*"), " ")           // lines -> one sentence
        s = s.replace('|', 'I').replace('¦', 'I')
        s = s.split(' ').joinToString(" ") { fixToken(it) }
        s = s.replace(Regex("\\s{2,}"), " ").trim()
        return s
    }

    private fun fixToken(t: String): String {
        if (t.length < 2) return if (t == "l") "I" else t
        val letterCount = t.count { it.isLetter() }
        if (letterCount < 2) return t
        val sb = StringBuilder(t.length)
        for ((i, c) in t.withIndex()) {
            val prevL = i > 0 && t[i - 1].isLetter()
            val nextL = i < t.length - 1 && t[i + 1].isLetter()
            sb.append(
                when {
                    c == '0' && (prevL || nextL) -> if (t.any { it.isLowerCase() }) 'o' else 'O'
                    c == '1' && prevL && nextL -> if (t.any { it.isLowerCase() }) 'l' else 'I'
                    c == '5' && prevL && nextL -> if (t.any { it.isLowerCase() }) 's' else 'S'
                    c == '8' && prevL && nextL -> 'B'
                    c == 'l' && !prevL && nextL && t.all { !it.isLowerCase() || it == 'l' } -> 'I'
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    fun key(s: String): String = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun hasLetters(s: String) = letters.containsMatchIn(s)

    private val leakedToken = Regex("Z\\s*Q\\s*X\\s*[A-Z]\\s*\\d+\\s*Z", RegexOption.IGNORE_CASE)

    /** Tidies machine Arabic: Arabic punctuation, no space before punctuation, no leftover placeholder tokens. */
    fun fixArabic(ar: String): String {
        var s = leakedToken.replace(ar, "")
        s = s.replace('?', '؟').replace(';', '؛')
        s = s.replace(Regex(",(?!\\d)"), "،")
        s = s.replace(Regex("\\s+([،؛؟.!:])"), "$1")
        s = s.replace(Regex("([،؛])(?=\\S)"), "$1 ")
        s = s.replace(Regex("[ \\t]{2,}"), " ").trim()
        return s
    }
}
