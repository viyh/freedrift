package io.github.viyh.freedrift.audio

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneStorageTest {

    private val records = SceneRepository.records

    private val rain = Scene(
        id = "s1",
        name = "Rain",
        layers = listOf(
            Layer(soundId = "asset:rain.ogg", displayName = "Rain", defaultVolume = 0.7f),
            Layer(soundId = "user:content://x/owl", displayName = "Owl", defaultVolume = 0.25f),
        ),
    )
    private val fire = Scene(
        id = "s2",
        name = "Fire",
        layers = listOf(Layer(soundId = "asset:fire.ogg", displayName = "Fire", defaultVolume = 1f)),
    )

    /** A stored scene with no layers array, as an older or newer format might leave. */
    private val broken = """{"id":"s9","name":"Broken"}"""

    @Test
    fun roundTripKeepsEveryField() {
        assertEquals(listOf(rain, fire), records.decode(records.encode(listOf(rain, fire), null)))
    }

    @Test
    fun loadClampsLayerVolumes() {
        val raw = """[{"id":"s1","name":"Loud","layers":[
            {"soundId":"a","displayName":"A","defaultVolume":1.5},
            {"soundId":"b","displayName":"B","defaultVolume":-0.2}]}]"""
        val volumes = records.decode(raw).single().layers.map { it.defaultVolume }
        assertEquals(listOf(1f, 0f), volumes)
    }

    @Test
    fun loadSkipsARecordThatDoesNotParse() {
        val stored = "[${records.encode(listOf(rain), null).removeSurrounding("[", "]")},$broken]"
        assertEquals(listOf(rain), records.decode(stored))
    }

    @Test
    fun saveKeepsARecordThatDoesNotParse() {
        val stored = "[${records.encode(listOf(rain), null).removeSurrounding("[", "]")},$broken]"
        val saved = records.encode(records.decode(stored) + fire, stored)

        assertEquals(listOf(rain, fire), records.decode(saved))
        val ids = JSONArray(saved).let { arr -> List(arr.length()) { arr.getJSONObject(it).getString("id") } }
        assertEquals(listOf("s1", "s2", "s9"), ids)
    }

    @Test
    fun saveDropsADeletedRecord() {
        val stored = records.encode(listOf(rain, fire), null)
        assertEquals(listOf(fire), records.decode(records.encode(listOf(fire), stored)))
    }

    @Test
    fun anUnreadableStoreLoadsEmptyAndSaveStartsFresh() {
        assertTrue(records.decode(null).isEmpty())
        assertTrue(records.decode("not json").isEmpty())
        assertEquals(listOf(rain), records.decode(records.encode(listOf(rain), "not json")))
    }

    @Test
    fun loadIgnoresArrayElementsThatAreNotObjects() {
        val stored = "[1,\"x\",null,${records.encode(listOf(fire), null).removeSurrounding("[", "]")}]"
        assertEquals(listOf(fire), records.decode(stored))
        assertFalse(records.encode(listOf(fire), stored).contains("\"x\""))
    }
}
