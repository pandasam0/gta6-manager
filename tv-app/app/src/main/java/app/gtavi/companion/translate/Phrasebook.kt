package app.gtavi.companion.translate

import android.content.Context

/** Exact-match ready translations of common game strings. No model involved. */
class Phrasebook(lines: List<String>) {
    constructor(ctx: Context) : this(ctx.assets.open("phrasebook.tsv").bufferedReader().readLines())

    private val map: Map<String, String> = lines
        .filter { it.contains('\t') && !it.startsWith("#") }.associate { l -> val p = l.split('\t', limit = 2); TextFix.key(p[0]) to p[1].trim() }

    /** (normalized key, Arabic) pairs, also loaded into the translation memory for approximate matching. */
    val entries: Map<String, String> get() = map

    fun lookup(text: String): String? = map[TextFix.key(text)]
}
