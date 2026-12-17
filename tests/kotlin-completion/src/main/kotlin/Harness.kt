import app.gtavi.companion.completion.Completion
import app.gtavi.companion.completion.CompletionData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** args: completion.json scenarios.json out.json. Writes what the Kotlin engine makes of each scenario. */
fun main(args: Array<String>) {
    val d = CompletionData(JSONObject(File(args[0]).readText()))
    val scenarios = JSONArray(File(args[1]).readText())
    val out = JSONArray()
    for (i in 0 until scenarios.length()) {
        val sc = scenarios.getJSONObject(i)
        val start = state(sc.optJSONObject("state") ?: JSONObject())
        var s = start
        val events = JSONArray()
        val texts = sc.optJSONArray("texts") ?: JSONArray()
        for (j in 0 until texts.length()) {
            val ev = Completion.readScreen(d, texts.getString(j))
            events.put(JSONArray(ev.map(::evJson)))
            s = Completion.apply(s, ev)
        }
        val p = Completion.progress(d, s)
        out.put(JSONObject()
            .put("events", events)
            .put("pct100", p.pct100).put("pct100_estimate", p.pct100Estimate).put("pct100_source", if (p.pct100FromGame) "game" else "estimate")
            .put("story_done", p.storyDone).put("story_pct", p.storyPct).put("next", p.nextMission?.id ?: JSONObject.NULL).put("last", p.lastMission?.id ?: JSONObject.NULL)
            .put("trophies_earned", p.trophiesEarned).put("trophies_total", p.trophiesTotal).put("platinum", p.platinum).put("trophy_pct", p.trophyPct)
            .put("trophy_status", JSONObject(p.trophyStatus as Map<*, *>))
            .put("steps", JSONArray(p.steps.map { JSONObject().put("type", it.type).put("id", it.id).put("text_ar", it.textAr) }))
            .put("summary", JSONArray(Completion.summary(p)))
            .put("alerts", JSONArray(Completion.newAlerts(d, start, s).map { it.id }))
            .put("missions_done", JSONArray(s.missionsDone.sorted()))
            .put("trophies_seen", JSONArray(s.trophiesEarned.sorted()))
            .put("values", JSONObject(s.categoryValues.toSortedMap() as Map<*, *>)))
    }
    File(args[2]).writeText(out.toString())
}

private fun evJson(e: Completion.Event): JSONObject = when (e) {
    is Completion.Event.MissionPassed -> JSONObject().put("type", "mission_passed").put("mission_id", e.missionId)
    is Completion.Event.TrophySeen -> JSONObject().put("type", "trophy").put("trophy_id", e.trophyId)
    is Completion.Event.Counter -> JSONObject().put("type", "counter").put("category_id", e.categoryId).put("current", e.current).put("total", e.total)
}

private fun state(o: JSONObject): Completion.State {
    fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
    val v = o.optJSONObject("categoryValues")?.let { m -> m.keys().asSequence().associateWith { m.getDouble(it) } } ?: emptyMap()
    return Completion.State(set("missionsDone"), set("trophiesEarned"), v,
        if (o.has("gamePct100") && !o.isNull("gamePct100")) o.getDouble("gamePct100") else null,
        if (o.has("storyPct") && !o.isNull("storyPct")) o.getDouble("storyPct") else null)
}
