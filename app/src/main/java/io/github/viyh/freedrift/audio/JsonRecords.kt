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
    private val fromJson: (JSONObject) -> T,
    private val toJson: (T) -> JSONObject,
) {
    fun load(context: Context): List<T> = decode(prefs(context).getString(KEY, null))

    fun save(context: Context, records: List<T>) {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY, null)
        val edit = prefs.edit()
        if (raw != null && arrayOrNull(raw) == null && !prefs.contains(KEY_UNREADABLE)) {
            edit.putString(KEY_UNREADABLE, raw)
        }
        edit.putString(KEY, encode(records, raw)).apply()
    }

    /** The records in [raw] that parse. */
    fun decode(raw: String?): List<T> =
        raw?.let(::arrayOrNull)?.objects().orEmpty().mapNotNull(::parseOrNull)

    /** [records] as a JSON array, followed by the records in [stored] that don't parse. */
    fun encode(records: List<T>, stored: String?): String {
        val out = JSONArray()
        records.forEach { out.put(toJson(it)) }
        stored?.let(::arrayOrNull)?.objects().orEmpty()
            .filter { parseOrNull(it) == null }
            .forEach { out.put(it) }
        return out.toString()
    }

    private fun parseOrNull(o: JSONObject): T? = runCatching { fromJson(o) }.getOrNull()

    private fun arrayOrNull(raw: String): JSONArray? = runCatching { JSONArray(raw) }.getOrNull()

    private fun prefs(context: Context) = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { optJSONObject(it) }.filterNotNull()

    private companion object {
        const val KEY = "data"
        const val KEY_UNREADABLE = "data_unreadable"
    }
}
