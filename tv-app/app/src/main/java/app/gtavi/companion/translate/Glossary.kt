package app.gtavi.companion.translate

import android.content.Context

/**
 * Fixed Arabic spellings for names/places. Protected with temporary tokens so the translator cannot alter them.
 * File: assets/glossary.tsv  (English <TAB> Arabic <TAB> optional type: p = person, l = place, o = other).
 */
class Glossary(lines: List<String>) {
    constructor(ctx: Context) : this(ctx.assets.open("glossary.tsv").bufferedReader().readLines())

    enum class Type { PERSON, PLACE, OTHER }
    class Term(val en: String, val ar: String, val type: Type, val rx: Regex)

    val terms: List<Term> = lines
        .filter { it.contains('\t') && !it.startsWith("#") }.map { it.split('\t') }
        .filter { it.size >= 2 && it[0].isNotBlank() && it[1].isNotBlank() }
        .sortedByDescending { it[0].trim().length }                 // longest first: "Vice City" before "Vice"
        .map {
            val type = when (it.getOrNull(2)?.trim()) { "p" -> Type.PERSON; "l" -> Type.PLACE; else -> Type.OTHER }
            Term(it[0].trim(), it[1].trim(), type, Regex("\\b" + Regex.escape(it[0].trim()) + "\\b", RegexOption.IGNORE_CASE))
        }

    class Protected(val text: String, val map: Map<String, String>)

    fun protect(s: String): Protected {
        var out = s
        val map = LinkedHashMap<String, String>()
        for (t in terms) {
            out = t.rx.replace(out) {
                val tok = "ZQX" + ('A' + map.size % 26) + (map.size / 26) + "Z"
                map[tok] = t.ar; tok
            }
        }
        return Protected(out, map)
    }

    /** Puts the Arabic names back. Tolerates the spaces a translator sometimes inserts inside a token ("ZQX A0 Z"). */
    fun restore(translated: String, map: Map<String, String>): String {
        var out = translated
        for ((tok, ar) in map) {
            val loose = tok.toCharArray().joinToString("\\s*") { Regex.escape(it.toString()) }
            out = Regex(loose, RegexOption.IGNORE_CASE).replace(out) { ar }
        }
        return out
    }

    /** People / places named in an English line, in Arabic (for the story recap). Longest name wins ("Lucia Caminos" over "Lucia"). */
    fun mentions(en: String): List<Term> {
        var rest = en
        val found = ArrayList<Term>()
        for (t in terms) if (t.rx.containsMatchIn(rest)) { found.add(t); rest = t.rx.replace(rest, " ") }
        return found
    }

    fun arabicFor(en: String): String? = terms.firstOrNull { it.en.equals(en.trim(), ignoreCase = true) }?.ar
}
