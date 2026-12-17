package app.gtavi.companion.completion

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store
import app.gtavi.companion.tracker.TrackerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Local progress the TV saw on screen (missions passed, trophy pop-ups, counters). Plain prefs: nothing secret here. */
class CompletionStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("completion", Context.MODE_PRIVATE)

    fun state(): Completion.State = synchronized(LOCK) { read() }

    private fun read(): Completion.State = Completion.State(
        missionsDone = p.getStringSet("missions", emptySet())!!.toSet(),
        trophiesEarned = p.getStringSet("trophies", emptySet())!!.toSet(),
        categoryValues = runCatching { JSONObject(p.getString("values", "{}")!!) }.getOrDefault(JSONObject())
            .let { o -> o.keys().asSequence().associateWith { o.getDouble(it) } },
        gamePct100 = if (p.contains("pct100")) p.getFloat("pct100", 0f).toDouble() else null,
        storyPct = if (p.contains("storyPct")) p.getFloat("storyPct", 0f).toDouble() else null,
    )

    private fun write(s: Completion.State, keepUndo: Boolean) {
        val e = p.edit()
        if (keepUndo) e.putString("undo", toJson(read()).toString())
        e.putStringSet("missions", HashSet(s.missionsDone)).putStringSet("trophies", HashSet(s.trophiesEarned))
            .putString("values", JSONObject(s.categoryValues as Map<*, *>).toString())
        if (s.storyPct != null) e.putFloat("storyPct", s.storyPct.toFloat()) else e.remove("storyPct")
        e.apply()
    }

    /** Read-modify-write under one lock (the watcher and the screen both write). Returns before/after. */
    fun update(undoable: Boolean = false, f: (Completion.State) -> Completion.State): Pair<Completion.State, Completion.State> = synchronized(LOCK) {
        val before = read(); val after = f(before)
        if (after != before) write(after, undoable)
        before to after
    }

    fun toggleMission(id: String, done: Boolean) = update { s -> s.copy(missionsDone = if (done) s.missionsDone + id else s.missionsDone - id) }
    fun toggleTrophy(id: String, earned: Boolean) = update { s -> s.copy(trophiesEarned = if (earned) s.trophiesEarned + id else s.trophiesEarned - id) }
    /** "My story is finished" (the game's Story % is 100): every mission counts as done. */
    fun setStoryComplete(done: Boolean) = update { s -> s.copy(storyPct = if (done) 100.0 else null) }

    fun canUndo(): Boolean = p.contains("undo")
    /** Takes back the last change that came from reading the screen (a wrong reading). */
    fun undo(): Boolean = synchronized(LOCK) {
        val j = p.getString("undo", null) ?: return@synchronized false
        val s = runCatching { fromJson(JSONObject(j)) }.getOrNull()
        p.edit().remove("undo").apply()
        if (s != null) write(s, false)
        s != null
    }

    private fun toJson(s: Completion.State) = JSONObject().put("m", JSONArray(s.missionsDone.toList())).put("t", JSONArray(s.trophiesEarned.toList()))
        .put("v", JSONObject(s.categoryValues as Map<*, *>)).put("sp", s.storyPct ?: JSONObject.NULL)
    private fun fromJson(o: JSONObject): Completion.State {
        fun set(a: JSONArray) = (0 until a.length()).map { a.getString(it) }.toSet()
        val v = o.getJSONObject("v")
        return Completion.State(set(o.getJSONArray("m")), set(o.getJSONArray("t")), v.keys().asSequence().associateWith { v.getDouble(it) },
            null, if (o.isNull("sp")) null else o.getDouble("sp"))
    }

    companion object { private val LOCK = Any() }
}

/** Watches every OCR reading (except the subtitle strip) and turns recognised screens into progress. Started once per process. */
object CompletionWatcher {
    private const val NEW_SESSION_GAP_MS = 10 * 60 * 1000L
    @Volatile private var started = false
    @Volatile var data: CompletionData? = null
        private set
    /** Counters from the linked tracker (phone/site), merged with what the TV read itself. */
    @Volatile var trackerValues: Map<String, Double> = emptyMap()
    @Volatile private var lastReadingAt = 0L
    /** Bumped on every change so screens can refresh. */
    val changes = MutableStateFlow(0L)
    val lastEvent = MutableStateFlow("")
    private val _alerts = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 8)
    /** Missable warnings ("do this now or it's gone"), for the overlay or the phone screen. */
    val alerts = _alerts.asSharedFlow()
    private val main = Handler(Looper.getMainLooper())

    fun load(ctx: Context): CompletionData? {
        data?.let { return it }
        return runCatching { CompletionData(JSONObject(ctx.assets.open("completion.json").bufferedReader().use { it.readText() })) }
            .getOrNull().also { data = it }
    }

    fun ensureStarted(ctx: Context) {
        if (started) return
        val app = ctx.applicationContext
        synchronized(this) {
            if (started) return
            val d = load(app) ?: return
            val store = CompletionStore(app)
            started = true
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            scope.launch {
                AppState.readings.collect { r ->
                    if (r.regionId == Regions.SUBTITLE || r.text.isBlank()) return@collect
                    runCatching {
                        val now = System.currentTimeMillis()
                        // First reading after a quiet spell = the game stream just started: show where you stopped.
                        if (now - lastReadingAt > NEW_SESSION_GAP_MS) announceSession(app)
                        lastReadingAt = now
                        val ev = Completion.readScreen(d, r.text)
                        if (ev.isNotEmpty()) {
                            val (before, after) = store.update(undoable = true) { Completion.apply(it, ev) }
                            if (after != before) {
                                lastEvent.value = describe(d, ev.first())
                                ev.filterIsInstance<Completion.Event.MissionPassed>().forEach { app.gtavi.companion.story.SessionStory.get(app).event(describe(d, it), now) }
                                for (a in Completion.newAlerts(d, merged(before), merged(after))) { _alerts.tryEmit(a.textAr); toast(app, "انتبه: " + a.textAr) }
                                changes.value = now
                            }
                        }
                    }
                }
            }
            scope.launch {
                while (true) {
                    refreshTracker(app)
                    delay(10 * 60 * 1000L)
                }
            }
        }
    }

    /** Pulls counters from the linked tracker, if the TV is linked. Safe to call from any thread off the main one. */
    fun refreshTracker(ctx: Context) {
        val token = runCatching { Store(ctx.applicationContext).trackerToken }.getOrNull() ?: return
        val cats = runCatching { TrackerClient.overview(token) }.getOrNull() ?: return
        trackerValues = cats.associate { it.id to it.current.toDouble() }
        changes.value = System.currentTimeMillis()
    }

    /** Local readings + tracker counters (the higher value wins). */
    fun merged(s: Completion.State): Completion.State {
        val m = trackerValues.toMutableMap()
        for ((k, v) in s.categoryValues) m[k] = maxOf(v, m[k] ?: 0.0)
        return s.copy(categoryValues = m)
    }

    private fun toast(ctx: Context, msg: String) { main.post { Toast.makeText(ctx.applicationContext, msg, Toast.LENGTH_LONG).show() } }

    fun progress(ctx: Context): Completion.Progress? = load(ctx)?.let { Completion.progress(it, merged(CompletionStore(ctx).state())) }

    /** Two lines: where you stopped and what's next. */
    fun sessionSummary(ctx: Context): List<String> = progress(ctx)?.let { Completion.summary(it) } ?: emptyList()

    fun announceSession(ctx: Context) {
        val p = progress(ctx) ?: return
        val recap = runCatching { app.gtavi.companion.story.SessionStory.get(ctx).lastRecap(System.currentTimeMillis()) }.getOrDefault(emptyList())
        toast(ctx, (Completion.summary(p) + recap).joinToString("\n"))
        p.steps.filter { it.type == "warning" }.forEach { _alerts.tryEmit(it.textAr) }
    }

    /** Everything the phone screen needs, as one JSON object (no secrets in it). */
    fun snapshotJson(ctx: Context): JSONObject {
        val p = progress(ctx) ?: return JSONObject().put("ok", false)
        return JSONObject().put("ok", true)
            .put("pct100", p.pct100).put("pct100_source", if (p.pct100FromGame) "game" else "estimate")
            .put("trophies", JSONObject().put("earned", p.trophiesEarned).put("total", p.trophiesTotal).put("platinum", p.platinum))
            .put("story", JSONObject().put("done", p.storyDone).put("total", p.storyTotal)
                .put("next", p.nextMission?.let { JSONObject().put("id", it.id).put("name_en", it.nameEn).put("name_ar", it.nameAr).put("chapter", it.chapter) } ?: JSONObject.NULL))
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
