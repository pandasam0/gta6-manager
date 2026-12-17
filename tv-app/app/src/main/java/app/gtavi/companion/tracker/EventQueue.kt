package app.gtavi.companion.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Offline queue: one JSON object per line in a private file. Survives restarts. Capped at 500 events. */
class EventQueue(private val file: File) {
    constructor(ctx: Context) : this(File(ctx.filesDir, "tracker_queue.jsonl"))

    @Synchronized fun add(e: JSONObject) {
        val lines = if (file.exists()) file.readLines().takeLast(499) else emptyList()
        file.writeText((lines + e.toString()).joinToString("\n") + "\n")
    }

    @Synchronized fun peek(max: Int = 50): JSONArray {
        val arr = JSONArray()
        if (file.exists()) file.readLines().filter { it.isNotBlank() }.take(max).forEach { arr.put(JSONObject(it)) }
        return arr
    }

    @Synchronized fun drop(n: Int) {
        if (!file.exists()) return
        val rest = file.readLines().filter { it.isNotBlank() }.drop(n)
        file.writeText(if (rest.isEmpty()) "" else rest.joinToString("\n") + "\n")
    }

    @Synchronized fun size(): Int = if (file.exists()) file.readLines().count { it.isNotBlank() } else 0
}
