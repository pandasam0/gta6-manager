package app.gtavi.companion.story

import app.gtavi.companion.translate.Glossary
import org.json.JSONArray
import org.json.JSONObject

/**
 * "What happened last time": built on the TV from the subtitle lines translated during one play session.
 * No model and no internet: who spoke or was named, where, which missions finished, and the last thing said.
 */
object StoryRecap {
    data class Line(val en: String, val ar: String, val at: Long)

    private val speakerRx = Regex("^([A-Za-z][A-Za-z.'-]*(?: [A-Za-z][A-Za-z.'-]*){0,2})\\s*:\\s+\\S")

    /** "LUCIA: We need to go" -> "Lucia". Null when the line has no speaker label. */
    fun speaker(en: String): String? = speakerRx.find(en.trim())?.groupValues?.get(1)
        ?.split(' ')?.joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

    fun build(lines: List<Line>, glossary: Glossary, events: List<String> = emptyList()): List<String> {
        if (lines.isEmpty() && events.isEmpty()) return emptyList()
        val people = LinkedHashMap<String, Int>()
        val places = LinkedHashMap<String, Int>()
        for (l in lines) {
            speaker(l.en)?.let { s -> val ar = glossary.arabicFor(s) ?: s; people[ar] = (people[ar] ?: 0) + 2 }
            for (t in glossary.mentions(l.en)) when (t.type) {
                Glossary.Type.PERSON -> people[t.ar] = (people[t.ar] ?: 0) + 1
                Glossary.Type.PLACE -> places[t.ar] = (places[t.ar] ?: 0) + 1
                else -> {}
            }
        }
        val out = ArrayList<String>()
        if (lines.isNotEmpty()) {
            val mins = ((lines.last().at - lines.first().at) / 60_000L).coerceAtLeast(1)
            out.add("آخر جلسة: $mins دقيقة، ${lines.size} جملة حوار")
        }
        top(people, 4)?.let { out.add("الشخصيات: $it") }
        top(places, 3)?.let { out.add("الأماكن: $it") }
        if (events.isNotEmpty()) out.add("اللي صار: " + events.takeLast(3).joinToString("، "))
        lines.lastOrNull()?.let { out.add("آخر كلام: «" + it.ar.lineSequence().first().take(120) + "»") }
        return out
    }

    private fun top(m: Map<String, Int>, n: Int): String? =
        m.entries.sortedByDescending { it.value }.take(n).joinToString("، ") { it.key }.ifEmpty { null }
}

/** Where the story log keeps its state (SharedPreferences on the TV, a map in tests). */
interface Kv { fun get(k: String): String?; fun put(k: String, v: String?) }

/**
 * Collects the translated subtitle lines of the current session. A gap of [gapMs] without dialogue starts a new session;
 * the finished one is turned into a recap and kept until the next one ends.
 */
class StoryLog(private val kv: Kv, private val glossary: Glossary, private val gapMs: Long = 10 * 60_000L, private val maxLines: Int = 600) {
    // The running session is kept in memory and written out at most every [saveEveryMs] (not on every line).
    private var cache: MutableList<StoryRecap.Line>? = null
    private var savedAt = Long.MIN_VALUE / 2
    private val saveEveryMs = 15_000L

    private fun cur(): MutableList<StoryRecap.Line> = cache ?: lines("cur").toMutableList().also { cache = it }

    @Synchronized
    fun add(en: String, ar: String, now: Long) {
        val cur = cur()
        if (cur.isNotEmpty() && now - cur.last().at > gapMs) { finish(cur); cur.clear(); save("cur", cur); savedAt = now }
        if (cur.lastOrNull()?.en == en) return
        cur.add(StoryRecap.Line(en, ar, now))
        while (cur.size > maxLines) cur.removeAt(0)
        if (now - savedAt >= saveEveryMs || cur.size == 1) { save("cur", cur); savedAt = now }
    }

    /** A mission or other milestone seen on screen during this session ("خلصت مهمة: ..."). */
    @Synchronized
    fun event(text: String, now: Long) {
        val cur = cur()
        if (cur.isNotEmpty() && now - cur.last().at > gapMs) { finish(cur); cur.clear(); save("cur", cur) }
        val ev = events().toMutableList().apply { add(text); while (size > 10) removeAt(0) }
        kv.put("ev", JSONArray(ev).toString())
    }

    /** Recap of the last finished session (the running one counts as finished after [gapMs] of quiet). */
    @Synchronized
    fun lastRecap(now: Long): List<String> {
        val cur = cur()
        if (cur.isNotEmpty() && now - cur.last().at > gapMs) return StoryRecap.build(cur, glossary, events())
        return strings(kv.get("prev"))
    }

    /** The session being played now, so far (empty when no dialogue for [gapMs]). */
    @Synchronized
    fun currentRecap(now: Long): List<String> {
        val cur = cur()
        if (cur.isEmpty() || now - cur.last().at > gapMs) return emptyList()
        return StoryRecap.build(cur, glossary, events()).map { it.replace("آخر جلسة:", "هذي الجلسة:") }
    }

    private fun finish(cur: List<StoryRecap.Line>) {
        kv.put("prev", JSONArray(StoryRecap.build(cur, glossary, events())).toString())
        kv.put("ev", null)
    }

    private fun events(): List<String> = strings(kv.get("ev"))
    private fun strings(j: String?): List<String> = runCatching { JSONArray(j ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
    private fun lines(k: String): List<StoryRecap.Line> = runCatching {
        val a = JSONArray(kv.get(k) ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> StoryRecap.Line(o.getString("en"), o.getString("ar"), o.getLong("at")) } }
    }.getOrDefault(emptyList())
    private fun save(k: String, l: List<StoryRecap.Line>) =
        kv.put(k, JSONArray(l.map { JSONObject().put("en", it.en).put("ar", it.ar).put("at", it.at) }).toString())
}
