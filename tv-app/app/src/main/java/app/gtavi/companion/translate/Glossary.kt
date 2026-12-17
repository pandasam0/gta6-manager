package app.gtavi.companion.translate

import android.content.Context

/** Fixed Arabic spellings for names/places. Protected with temporary tokens so the translator cannot alter them. */
class Glossary(lines: List<String>) {
    constructor(ctx: Context) : this(ctx.assets.open("glossary.tsv").bufferedReader().readLines())

    private val entries: List<Pair<Regex, String>> = lines
        .filter { it.contains('\t') }.map { it.split('\t', limit = 2) }
        .sortedByDescending { it[0].length }                        // longest first: "Vice City" before "Vice"
        .map { Regex("\\b" + Regex.escape(it[0]) + "\\b", RegexOption.IGNORE_CASE) to it[1].trim() }

    class Protected(val text: String, val map: Map<String, String>)

    fun protect(s: String): Protected {
        var out = s
        val map = LinkedHashMap<String, String>()
        for ((rx, ar) in entries) {
            out = rx.replace(out) {
                val tok = "ZQX" + ('A' + map.size % 26) + (map.size / 26) + "Z"
                map[tok] = ar; tok
            }
        }
        return Protected(out, map)
    }

    fun restore(translated: String, map: Map<String, String>): String {
        var out = translated
        for ((tok, ar) in map) out = Regex(Regex.escape(tok), RegexOption.IGNORE_CASE).replace(out, ar)
        return out
    }
}
