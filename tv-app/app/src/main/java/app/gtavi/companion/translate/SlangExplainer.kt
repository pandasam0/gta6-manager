package app.gtavi.companion.translate

import android.content.Context

/**
 * Optional "explain the street slang" mode (off by default, controlled by the user).
 * Rewrites slang to plain English before translation (so the translator is not fooled by idioms) and returns short Arabic notes.
 * Offline dictionary: assets/slang.tsv  (slang <TAB> plain English <TAB> optional Arabic note).
 */
class SlangExplainer(lines: List<String>) {
    constructor(ctx: Context) : this(ctx.assets.open("slang.tsv").bufferedReader().readLines())

    private class Entry(val rx: Regex, val plain: String, val slang: String, val note: String)
    private val entries: List<Entry> = lines.filter { it.contains('\t') }.map { it.split('\t') }
        .sortedByDescending { it[0].length }
        .map { Entry(Regex("\\b" + Regex.escape(it[0]) + "\\b", RegexOption.IGNORE_CASE), it.getOrElse(1) { "" }.trim(), it[0], it.getOrElse(2) { "" }.trim()) }

    class Result(val plain: String, val notes: List<Pair<String, String>>)

    fun normalize(text: String): Result {
        var out = text
        val notes = ArrayList<Pair<String, String>>()
        for (e in entries) {
            if (e.rx.containsMatchIn(out)) {
                out = e.rx.replace(out, e.plain)
                if (e.note.isNotEmpty()) notes.add(e.slang to e.note)
            }
        }
        return Result(out, notes)
    }
}
