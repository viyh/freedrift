package io.github.viyh.freedrift.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Scene(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val layers: List<Layer>,
)

data class Layer(
    val soundId: String,
    val displayName: String,
    val defaultVolume: Float,
)

object SceneRepository {
    const val MAX_LAYERS = 8

    internal val records = JsonRecords("scenes", ::parse, ::encode)

    fun load(context: Context): List<Scene> = records.load(context)

    fun save(context: Context, scenes: List<Scene>) = records.save(context, scenes)

    fun upsert(context: Context, scene: Scene) {
        val list = load(context).toMutableList()
        val idx = list.indexOfFirst { it.id == scene.id }
        if (idx >= 0) list[idx] = scene else list.add(scene)
        save(context, list)
    }

    fun delete(context: Context, id: String) {
        save(context, load(context).filter { it.id != id })
    }

    private fun parse(o: JSONObject): Scene {
        val layersArr = o.getJSONArray("layers")
        return Scene(
            id = o.getString("id"),
            name = o.getString("name"),
            layers = List(layersArr.length()) { j ->
                val l = layersArr.getJSONObject(j)
                Layer(
                    soundId = l.getString("soundId"),
                    displayName = l.getString("displayName"),
                    defaultVolume = l.getDouble("defaultVolume").toFloat().coerceIn(0f, 1f),
                )
            }
        )
    }

    private fun encode(scene: Scene): JSONObject {
        val layersArr = JSONArray()
        scene.layers.forEach { l ->
            layersArr.put(
                JSONObject()
                    .put("soundId", l.soundId)
                    .put("displayName", l.displayName)
                    .put("defaultVolume", l.defaultVolume.toDouble())
            )
        }
        return JSONObject()
            .put("id", scene.id)
            .put("name", scene.name)
            .put("layers", layersArr)
    }
}
