package app.gtavi.companion.completion

import android.content.Context
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Regions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Local progress the TV saw on screen (missions passed, trophy pop-ups, counters). Plain prefs: nothing secret here. */
class CompletionStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("completion", Context.MODE_PRIVATE)
    fun state(): Completion.State = Completion.State(
        missionsDone = p.getStringSet("missions", emptySet())!!.toSet(),
        trophiesEarned = p.getStringSet("trophies", emptySet())!!.toSet(),
        categoryValues = runCatching { JSONObject(p.getString("values", "{}")!!) }.getOrDefault(JSONObject()).let { o -> o.keys().asSequence().associateWith { o.getDouble(it) } },
        gamePct100 = if (p.contains("pct100")) p.getFloat("pct100", 0f).toDouble() else null,
        storyPct = if (p.contains("storyPct")) p.getFloat("storyPct", 0f).toDouble() else null,
    )
    /** "My story is finished" (the game's Story % is 100): every mission counts as done. */
    fun setStoryComplete(done: Boolean) { if (done) p.edit().putFloat("storyPct", 100f).apply() else p.edit().remove("storyPct").apply() }
    fun save(s: Completion.State) {
        p.edit().putStringSet("missions", HashSet(s.missionsDone)).putStringSet("trophies", HashSet(s.trophiesEarned))
            .putString("values", JSONObject(s.categoryValues as Map<*, *>).toString()).apply()
    }
    fun toggleMission(id: String, done: Boolean) {
        val s = state(); save(s.copy(missionsDone = if (done) s.missionsDone + id else s.missionsDone - id))
    }
}

/** Watches every OCR reading (except the subtitle strip) and turns recognised screens into progress. Started once per process. */
object CompletionWatcher {
    @Volatile private var started = false
    @Volatile var data: CompletionData? = null
        private set
    /** Bumped on every change so screens can refresh. */
    val changes = MutableStateFlow(0L)
    val lastEvent = MutableStateFlow("")
    private val _alerts = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 8)
    /** Missable warnings ("do this now or it's gone"), for the overlay or the phone screen. */
    val alerts = _alerts.asSharedFlow()
    private val main = Handler(Looper.getMainLooper())

    fun load(ctx: Context): CompletionData? {
        data?.let { return it }
        return runCatching { CompletionData(JSONObject(ctx.assets.open("completion.json").bufferedReader().readText())) }
            .getOrNull().also { data = it }
    }

    fun ensureStarted(ctx: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            val d = load(ctx) ?: return
            val store = CompletionStore(ctx)
            started = true
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                AppState.readings.collect { r ->
                    if (r.regionId == Regions.SUBTITLE || r.text.isBlank()) return@collect
                    val ev = Completion.readScreen(d, r.text)
                    if (ev.isEmpty()) return@collect
                    val before = store.state()
                    val after = Completion.apply(before, ev)
                    if (after != before) {
                        store.save(after)
                        for (a in Completion.newAlerts(d, before, after)) { _alerts.tryEmit(a.textAr); toast(ctx, "انتبه: " + a.textAr) }
                        lastEvent.value = describe(d, ev.first())
                        changes.value = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    private fun toast(ctx: Context, msg: String) = main.post { Toast.makeText(ctx.applicationContext, msg, Toast.LENGTH_LONG).show() }

    fun progress(ctx: Context): Completion.Progress? = load(ctx)?.let { Completion.progress(it, CompletionStore(ctx).state()) }

    /** Two lines: where you stopped and what's next. Shown when the game session starts. */
    fun sessionSummary(ctx: Context): List<String> = progress(ctx)?.let { Completion.summary(it) } ?: emptyList()

    fun announceSession(ctx: Context) {
        val lines = sessionSummary(ctx); if (lines.isEmpty()) return
        toast(ctx, lines.joinToString("\n"))
        progress(ctx)?.steps?.filter { it.type == "warning" }?.forEach { _alerts.tryEmit(it.textAr) }
    }

    /** Everything the phone screen needs, as one JSON object (no secrets in it). */
    fun snapshotJson(ctx: Context): JSONObject {
        val p = progress(ctx) ?: return JSONObject().put("ok", false)
        return JSONObject().put("ok", true)
            .put("pct100", p.pct100).put("pct100_source", if (p.pct100FromGame) "game" else "estimate")
            .put("trophies", JSONObject().put("earned", p.trophiesEarned).put("total", p.trophiesTotal).put("platinum", p.platinum))
            .put("story", JSONObject().put("done", p.storyDone).put("total", p.storyTotal).put("next", p.nextMission?.let { JSONObject().put("id", it.id).put("name_en", it.nameEn).put("name_ar", it.nameAr).put("chapter", it.chapter) } ?: JSONObject.NULL))
            .put("summary", JSONArray(Completion.summary(p)))
            .put("steps", JSONArray(p.steps.map { JSONObject().put("type", it.type).put("id", it.id).put("text_ar", it.textAr) }))
            .put("alerts", JSONArray(p.steps.filter { it.type == "warning" }.map { it.textAr }))
            .put("last_event", lastEvent.value)
    }

    fun describe(d: CompletionData, e: Completion.Event): String = when (e) {
        is Completion.Event.MissionPassed -> "خلصت مهمة: " + (d.missions.firstOrNull { it.id == e.missionId }?.nameEn ?: e.missionId)
        is Completion.Event.TrophySeen -> "كأس جديدة: " + (d.trophies.firstOrNull { it.id == e.trophyId }?.nameEn ?: e.trophyId)
        is Completion.Event.Counter -> (d.categories.firstOrNull { it.id == e.categoryId }?.nameAr ?: e.categoryId) + ": ${e.current}/${e.total}"
    }
}
