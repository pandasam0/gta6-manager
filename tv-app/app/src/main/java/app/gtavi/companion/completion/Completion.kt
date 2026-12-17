package app.gtavi.companion.completion

import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * GTA VI completion rules for the TV: % to 100, platinum, next step, and screen-text matching.
 * Pure Kotlin + org.json (no Android classes) so it runs in JVM tests.
 * Same rules as js/completion.js; tests/completion.test.mjs runs both on the same scenarios and compares.
 * Data: assets/completion.json (built by scripts/build_completion.mjs).
 */
class CompletionData(json: JSONObject) {
    data class Mission(val id: String, val chapter: Int, val order: Int, val nameEn: String, val nameAr: String, val aliases: List<String>, val confidence: String)
    data class Trophy(val id: String, val nameEn: String, val nameAr: String, val grade: String, val howAr: String, val effort: String, val linkType: String, val linkId: String?, val linkTarget: Double)
    data class Category(val id: String, val nameEn: String, val nameAr: String, val howAr: String, val unit: String, val required: Double, val weight: Double)
    data class Warning(val id: String, val before: String?, val after: String?, val always: Boolean, val textAr: String)
    data class CounterRule(val categoryId: String, val words: Set<String>, val totals: Set<Int>)

    val missions: List<Mission>
    val trophies: List<Trophy>
    val categories: List<Category>
    val warnings: List<Warning>
    val counters: List<CounterRule>
    val missionHeaders: List<String>
    val missionMaxEdits: Int
    val trophyContext: List<String>
    val trophyMinLetters: Int

    init {
        // Android's org.json turns a JSON null into the string "null"; read optional strings with this instead.
        fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) getString(k).ifEmpty { null } else null
        fun strs(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }
        fun objs(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
        missions = objs(json.getJSONArray("missions")).map {
            Mission(it.getString("id"), it.getInt("chapter"), it.getInt("order"), it.getString("name_en"), it.getString("name_ar"), strs(it.optJSONArray("aliases_en")), it.str("confidence") ?: "")
        }.sortedWith(compareBy({ it.chapter }, { it.order }))
        trophies = objs(json.getJSONArray("trophies")).map {
            val l = it.optJSONObject("link") ?: JSONObject()
            Trophy(it.getString("id"), it.getString("name_en"), it.getString("name_ar"), it.getString("grade"), it.getString("how_ar"), it.getString("effort"),
                l.str("type") ?: "manual", l.str("id"), l.optDouble("target", 0.0))
        }
        categories = objs(json.getJSONArray("categories")).map {
            Category(it.getString("id"), it.getString("name_en"), it.getString("name_ar"), it.getString("how_ar"), it.getString("unit"), it.getDouble("required"), it.getDouble("weight_pct"))
        }
        warnings = objs(json.getJSONArray("warnings")).map {
            Warning(it.getString("id"), it.str("before_mission"), it.str("after_mission"), it.optBoolean("always", false), it.getString("text_ar"))
        }
        val ocr = json.getJSONObject("ocr")
        counters = objs(ocr.getJSONArray("counters")).map { r ->
            val t = r.getJSONArray("totals")
            CounterRule(r.getString("category_id"), strs(r.getJSONArray("words")).toSet(), (0 until t.length()).map { t.getInt(it) }.toSet())
        }
        val mp = ocr.getJSONObject("mission_passed")
        missionHeaders = strs(mp.getJSONArray("headers")); missionMaxEdits = mp.getInt("max_edits")
        val tr = ocr.getJSONObject("trophy")
        trophyContext = strs(tr.getJSONArray("context_words")); trophyMinLetters = tr.getInt("min_name_letters")
    }
}

object Completion {
    sealed class Event {
        data class MissionPassed(val missionId: String) : Event()
        data class TrophySeen(val trophyId: String) : Event()
        data class Counter(val categoryId: String, val current: Int, val total: Int) : Event()
    }

    data class State(
        val missionsDone: Set<String> = emptySet(),
        val trophiesEarned: Set<String> = emptySet(),
        val categoryValues: Map<String, Double> = emptyMap(),
        val gamePct100: Double? = null,
        val storyPct: Double? = null,
    )

    data class Step(val type: String, val id: String, val textAr: String)
    data class CatProgress(val id: String, val nameAr: String, val current: Double, val required: Double, val frac: Double, val weight: Double, val gain: Double)
    data class Progress(
        val pct100: Double, val pct100FromGame: Boolean, val pct100Estimate: Double,
        val storyDone: Int, val storyTotal: Int, val storyPct: Double, val nextMission: CompletionData.Mission?,
        val trophiesEarned: Int, val trophiesTotal: Int, val platinum: Boolean, val trophyPct: Double,
        val trophyStatus: Map<String, String>, val categories: List<CatProgress>, val steps: List<Step>,
        val lastMission: CompletionData.Mission? = null,
    )

    fun letters(s: String) = s.uppercase(Locale.ROOT).filter { it in 'A'..'Z' }

    fun edit(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t }
        }
        return d[b.length]
    }

    private fun tolerance(n: Int) = when { n <= 4 -> 0; n <= 8 -> 1; n <= 14 -> 2; else -> 3 }

    private fun <T> bestNameD(list: List<T>, text: String, names: (T) -> List<String>): Pair<T, Int>? {
        val t = letters(text)
        if (t.length < 4) return null
        var best: T? = null; var bestD = Int.MAX_VALUE
        for (x in list) for (n in names(x)) {
            val k = letters(n); if (k.isEmpty()) continue
            val dd = edit(t, k)
            if (dd <= tolerance(k.length) && dd < bestD) { best = x; bestD = dd }
        }
        return best?.let { it to bestD }
    }

    private fun lines(text: String) = text.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    private fun words(text: String) = text.uppercase(Locale.ROOT).split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }

    /** OCR often splits one caption over two lines ("MISSION" / "PASSED", "Feng" / "Shui"): each line and each adjacent pair. */
    private fun pieces(l: List<String>, skip: Set<Int>): List<String> {
        val out = ArrayList<String>()
        for (i in l.indices) {
            if (i in skip) continue
            out += l[i]
            if (i + 1 < l.size && (i + 1) !in skip) out += l[i] + " " + l[i + 1]
        }
        return out
    }

    private fun <T> bestOf(list: List<T>, texts: List<String>, names: (T) -> List<String>): T? {
        var best: Pair<T, Int>? = null
        for (t in texts) { val r = bestNameD(list, t, names); if (r != null && (best == null || r.second < best.second)) best = r }
        return best?.first
    }

    private val missionNames: (CompletionData.Mission) -> List<String> = { listOf(it.nameEn) + it.aliases }

    fun missionByName(d: CompletionData, name: String): String? = bestNameD(d.missions, name, missionNames)?.first?.id

    private fun header(d: CompletionData, line: String) = d.missionHeaders.any { h -> val a = letters(line); val b = letters(h)
        a.length >= b.length - d.missionMaxEdits && a.length <= b.length + d.missionMaxEdits && edit(a, b) <= d.missionMaxEdits }

    fun matchMission(d: CompletionData, text: String): String? {
        val l = lines(text)
        if (l.any { "FAIL" in letters(it) }) return null
        var head: Set<Int>? = null
        for (i in l.indices) {
            if (header(d, l[i])) { head = setOf(i); break }
            if (i + 1 < l.size && header(d, l[i] + " " + l[i + 1])) { head = setOf(i, i + 1); break }
        }
        if (head == null) return null
        return bestOf(d.missions, pieces(l, head), missionNames)?.id
    }

    fun matchTrophy(d: CompletionData, text: String): String? {
        val w = words(text).toSet()
        if (d.trophyContext.none { it in w }) return null
        val l = lines(text)
        val skip = l.indices.filter { letters(l[it]) in d.trophyContext }.toSet()
        val texts = pieces(l, skip).filter { letters(it).length >= d.trophyMinLetters }
        return bestOf(d.trophies, texts) { listOf(it.nameEn) }?.id
    }

    private val counterRx = Regex("(\\d{1,3})\\s*[/\\\\]\\s*(\\d{1,3})")

    fun matchCounter(d: CompletionData, text: String): Event.Counter? {
        val l = lines(text)
        for ((i, line) in l.withIndex()) {
            val m = counterRx.find(line) ?: continue
            val cur = m.groupValues[1].toInt(); val tot = m.groupValues[2].toInt()
            if (tot == 0 || cur > tot) continue
            val ctx = words(line + " " + l.getOrElse(i - 1) { "" }).filter { it.length > 2 }.toSet()
            var best: CompletionData.CounterRule? = null; var score = 0
            for (r in d.counters) {
                if (tot !in r.totals) continue
                val s = r.words.count { it in ctx }
                if (s > score) { score = s; best = r }
            }
            if (best != null) return Event.Counter(best.categoryId, cur, tot)
        }
        return null
    }

    fun readScreen(d: CompletionData, text: String): List<Event> {
        val out = ArrayList<Event>()
        matchMission(d, text)?.let { out += Event.MissionPassed(it) }
        matchTrophy(d, text)?.let { out += Event.TrophySeen(it) }
        matchCounter(d, text)?.let { out += it }
        return out
    }

    fun apply(s: State, events: List<Event>): State {
        val m = s.missionsDone.toMutableSet(); val t = s.trophiesEarned.toMutableSet(); val v = s.categoryValues.toMutableMap()
        for (e in events) when (e) {
            is Event.MissionPassed -> m += e.missionId
            is Event.TrophySeen -> t += e.trophyId
            is Event.Counter -> v[e.categoryId] = maxOf(v[e.categoryId] ?: 0.0, e.current.toDouble())
        }
        return s.copy(missionsDone = m, trophiesEarned = t, categoryValues = v)
    }

    private fun r1(x: Double) = Math.round(x * 10) / 10.0

    private val nf = DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.US)).apply { roundingMode = java.math.RoundingMode.HALF_UP }
    fun fmtNum(v: Double, unit: String): String { val n = nf.format(v); return when (unit) { "usd" -> "$$n"; "percent" -> "$n%"; else -> n } }

    fun progress(d: CompletionData, s: State): Progress {
        // The game's own Story % at 100 means every mission is done, even if none were ticked here.
        val done = if (s.storyPct != null && s.storyPct >= 100) d.missions.map { it.id }.toSet() + s.missionsDone else s.missionsDone
        val doneCount = d.missions.count { it.id in done }
        val next = d.missions.firstOrNull { it.id !in done }
        val last = d.missions.lastOrNull { it.id in done }
        val storyFrac = if (s.storyPct != null) (s.storyPct / 100).coerceIn(0.0, 1.0) else doneCount.toDouble() / d.missions.size

        var est = 0.0
        val cats = d.categories.map { c ->
            val cur = if (c.id == "cat.story") r1(storyFrac * 100) else s.categoryValues[c.id] ?: 0.0
            val req = if (c.id == "cat.story") 100.0 else c.required
            val frac = (cur / req).coerceIn(0.0, 1.0)
            est += c.weight * frac
            CatProgress(c.id, c.nameAr, cur, req, frac, c.weight, c.weight * (1 - frac))
        }
        est = r1(est)
        val pct = if (s.gamePct100 != null) r1(s.gamePct100.coerceIn(0.0, 100.0)) else est
        val storyDone = next == null

        val catVal = { id: String -> cats.firstOrNull { it.id == id }?.current ?: 0.0 }
        val earned = LinkedHashMap<String, String>()
        for (t in d.trophies) {
            if (t.id in s.trophiesEarned) { earned[t.id] = "seen"; continue }
            when (t.linkType) {
                "mission" -> if (t.linkId != null && t.linkId in done) earned[t.id] = "derived"
                "category" -> if (t.linkId != null && catVal(t.linkId) >= t.linkTarget) earned[t.id] = "derived"
                "percent100" -> if (storyDone && pct >= 100) earned[t.id] = "derived"
            }
        }
        val plat = d.trophies.firstOrNull { it.grade == "platinum" }
        val others = d.trophies.filter { it !== plat }
        val othersEarned = others.count { it.id in earned }
        if (plat != null && othersEarned == others.size && plat.id !in earned) earned[plat.id] = "derived"

        val steps = ArrayList<Step>()
        for (w in d.warnings) {
            if (w.always) continue
            val beforeDone = w.before != null && w.before in done
            val show = if (w.after != null) w.after in done && !beforeDone else next != null && next.id == w.before
            if (show) steps += Step("warning", w.id, w.textAr)
        }
        if (next != null) steps += Step("mission", next.id, "المهمة الجاية: ${next.nameEn} (${next.nameAr})، الفصل ${next.chapter}.")
        val cat = cats.filter { it.id != "cat.story" && it.frac < 1 }
            .sortedWith(compareByDescending<CatProgress> { it.gain }.thenBy { it.required - it.current }).firstOrNull()
        if (cat != null) {
            val c = d.categories.first { it.id == cat.id }
            steps += Step("category", cat.id, "${cat.nameAr}: ${fmtNum(cat.current, c.unit)} من ${fmtNum(cat.required, c.unit)}. ${c.howAr}")
        }
        val quick = others.firstOrNull { it.id !in earned && it.effort == "quick" }
        if (quick != null && (storyDone || steps.size < 3)) steps += Step("trophy", quick.id, "كأس سهلة: ${quick.nameEn} (${quick.nameAr}). ${quick.howAr}")

        return Progress(pct, s.gamePct100 != null, est, doneCount, d.missions.size, r1(storyFrac * 100), next,
            othersEarned, others.size, plat != null && plat.id in earned, r1(othersEarned.toDouble() / others.size * 100),
            earned, cats, steps.take(4), last)
    }

    /** Two lines for when the game opens: where you stopped, and the next thing to do. */
    fun summary(p: Progress): List<String> {
        val l = p.lastMission
        val where = when {
            p.nextMission == null -> "خلصت القصة."
            l != null -> "وقفت بعد مهمة ${l.nameEn} (${l.nameAr})، الفصل ${l.chapter}."
            p.storyPct > 0 -> "القصة ${fmtNum(p.storyPct, "")}%."
            else -> "ما بديت القصة للحين."
        }
        val line1 = "$where الإنجاز ${fmtNum(p.pct100, "")}%، الكؤوس ${p.trophiesEarned}/${p.trophiesTotal}."
        val s = p.steps.firstOrNull()
        val line2 = when {
            s == null -> "خلصت كل شي. مبروك البلاتينيوم."
            s.type == "warning" -> "انتبه: " + s.textAr
            else -> "الجاية: " + s.textAr.removePrefix("المهمة الجاية: ")
        }
        return listOf(line1, line2)
    }

    /** Missable warnings that became active between two states (for a pop-up alert). */
    fun newAlerts(d: CompletionData, before: State, after: State): List<Step> {
        val had = progress(d, before).steps.filter { it.type == "warning" }.map { it.id }.toSet()
        return progress(d, after).steps.filter { it.type == "warning" && it.id !in had }
    }
}
