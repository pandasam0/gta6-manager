package app.gtavi.companion

import app.gtavi.companion.tracker.EventQueue
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EventQueueTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun q(): EventQueue = EventQueue(File(tmp.root, "q.jsonl"))
    private fun ev(i: Int) = JSONObject().put("id", "e$i").put("type", "money")

    @Test fun addPeekDrop() {
        val q = q(); for (i in 1..3) q.add(ev(i))
        assertEquals(3, q.size()); assertEquals("e1", q.peek().getJSONObject(0).getString("id"))
        q.drop(2); assertEquals(1, q.size()); assertEquals("e3", q.peek().getJSONObject(0).getString("id"))
    }
    @Test fun survivesRestart() { q().add(ev(1)); assertEquals(1, q().size()) }
    @Test fun peekRespectsMax() { val q = q(); for (i in 1..60) q.add(ev(i)); assertEquals(50, q.peek(50).length()) }
    @Test fun cappedAt500KeepsNewest() {
        val q = q(); for (i in 1..520) q.add(ev(i))
        assertEquals(500, q.size()); assertEquals("e21", q.peek(1).getJSONObject(0).getString("id"))
    }
    @Test fun dropMoreThanSizeIsSafe() { val q = q(); q.add(ev(1)); q.drop(10); assertEquals(0, q.size()) }
    @Test fun emptyQueue() { val q = q(); assertEquals(0, q.size()); assertEquals(0, q.peek().length()); q.drop(1) }
}
