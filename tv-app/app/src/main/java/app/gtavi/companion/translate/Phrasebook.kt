package app.gtavi.companion.translate

import android.content.Context

/** Exact-match ready translations of common game strings. No model involved. */
class Phrasebook(ctx: Context) {
    private val map: Map<String, String> = ctx.assets.open("phrasebook.tsv").bufferedReader().readLines()
        .filter { it.contains('\t') }.associate { l -> val p = l.split('\t', limit = 2); TextFix.key(p[0]) to p[1].trim() }

    fun lookup(text: String): String? = map[TextFix.key(text)]
}
