package app.gtavi.companion.tracker

import app.gtavi.companion.Reading
import app.gtavi.companion.data.Regions
import org.json.JSONObject
import java.util.UUID

/**
 * Turns OCR readings into tracker events:
 *  - "MISSION PASSED" + mission name   (mission region)
 *  - counters like "12/100" matched to a completion category by name   (alerts/mission regions)
 *  - money changes ("$1,250")  (money region, needs the same value twice in a row)
 */
class EventDetector(private val categories: () -> List<Category>, private val emit: (JSONObject) -> Unit) {
    private var lastMissionAt = 0L
    private val lastCounter = HashMap<String, Int>()
    private var moneyCandidate: Long? = null
    private var moneySent: Long? = null

    private val counterRx = Regex("(\\d{1,3})\\s*[/\\\\]\\s*(\\d{1,3})")
    private val moneyRx = Regex("\\$\\s*([0-9][0-9,\\.]{0,12})")
    private val generic = setOf("completed", "found", "discovered", "cleared", "hit", "played", "collected", "fully", "the", "and", "of", "to", "in", "a")

    fun onReading(r: Reading) {
        when (r.regionId) {
            Regions.MISSION -> { mission(r); counters(r.text) }
            Regions.ALERTS -> counters(r.text)
            Regions.MONEY -> money(r.text)
        }
    }

    private fun lettersOnly(s: String) = s.uppercase().filter { it in 'A'..'Z' }

    private fun edit(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { var prev = d[0]; d[0] = i
            for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t } }
        return d[b.length]
    }

    private fun mission(r: Reading) {
        val lines = r.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val idx = lines.indexOfFirst { val l = lettersOnly(it); l.length in 9..16 && edit(l, "MISSIONPASSED") <= 3 }
        if (idx < 0) return
        val now = System.currentTimeMillis()
        if (now - lastMissionAt < 25_000) return
        lastMissionAt = now
        val name = lines.filterIndexed { i, l -> i != idx && l.count { it.isLetter() } >= 3 }.maxByOrNull { it.length }
        emit(event("mission_passed").put("name", name ?: ""))
    }

    private fun counters(text: String) {
        val cats = categories()
        if (cats.isEmpty()) return
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for ((i, line) in lines.withIndex()) {
            val m = counterRx.find(line) ?: continue
            val cur = m.groupValues[1].toInt(); val tot = m.groupValues[2].toInt()
            if (cur > tot || tot == 0) continue
            val label = (line.substring(0, m.range.first) + " " + line.substring(m.range.last + 1) + " " + lines.getOrElse(i - 1) { "" }).lowercase()
            val words = label.split(Regex("[^a-z]+")).filter { it.length > 2 }.toSet()
            var best: Category? = null; var bestScore = 0.0
            for (c in cats) {
                val cw = c.nameEn.lowercase().split(Regex("[^a-z]+")).filter { it.length > 2 && it !in generic }
                if (cw.isEmpty() || c.required != tot) continue
                val score = cw.count { w -> words.any { it == w || (it.length > 4 && w.length > 4 && edit(it, w) <= 1) } }.toDouble() / cw.size
                if (score > bestScore) { bestScore = score; best = c }
            }
            if (best != null && bestScore >= 0.5 && lastCounter[best.id] != cur) {
                lastCounter[best.id] = cur
                emit(event("counter").put("category_id", best.id).put("category_name", best.nameEn).put("current", cur).put("total", tot))
            }
        }
    }

    private fun money(text: String) {
        val m = moneyRx.find(text) ?: return
        val v = m.groupValues[1].replace(",", "").substringBefore('.').toLongOrNull() ?: return
        if (moneyCandidate == v && moneySent != v) {
            moneySent = v
            emit(event("money").put("amount", v))
        }
        moneyCandidate = v
    }

    private fun event(type: String) = JSONObject().put("id", UUID.randomUUID().toString()).put("type", type).put("at", System.currentTimeMillis())
}
