package io.github.viyh.freedrift.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * A list of records stored as a JSON array in SharedPreferences. A record that doesn't
 * parse is left out of [load] and written back unchanged by [save], so one bad record
 * never costs the others. A stored array that doesn't parse at all is copied aside
 * before it is overwritten.
 */
internal class JsonRecords<T>(
    private val prefsName: String,
    private val parse: (JSONObject) -> T,
    private val encode: (T) -> JSONObject,
) {
    fun load(context: Context): List<T> =
        storedArray(context)?.objects().orEmpty().mapNotNull { parseOrNull(it) }

    fun save(context: Context, records: List<T>) {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY, null)
        val stored = raw?.let { runCatching { JSONArray(it) }.getOrNull() }
        val out = JSONArray()
        records.forEach { out.put(encode(it)) }
        stored?.objects().orEmpty().filter { parseOrNull(it) == null }.forEach { out.put(it) }
        val edit = prefs.edit()
        if (raw != null && stored == null && !prefs.contains(KEY_UNREADABLE)) {
            edit.putString(KEY_UNREADABLE, raw)
        }
        edit.putString(KEY, out.toString()).apply()
    }

    private fun parseOrNull(o: JSONObject): T? = runCatching { parse(o) }.getOrNull()

    private fun storedArray(context: Context): JSONArray? =
        prefs(context).getString(KEY, null)?.let { runCatching { JSONArray(it) }.getOrNull() }

    private fun prefs(context: Context) = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { optJSONObject(it) }.filterNotNull()

    private companion object {
        const val KEY = "data"
        const val KEY_UNREADABLE = "data_unreadable"
    }
}
