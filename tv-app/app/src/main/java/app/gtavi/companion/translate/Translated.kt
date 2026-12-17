package app.gtavi.companion.translate

/** One translated line. [source]: fix, phrasebook, cache, memory, quick, mlkit or mixed. [ms]: time taken. */
data class Translated(val en: String, val ar: String, val source: String, val ms: Long)
