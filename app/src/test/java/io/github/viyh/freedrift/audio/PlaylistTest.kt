package io.github.viyh.freedrift.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTest {

    private val records = PlaylistRepository.records

    private val night = Playlist(
        id = "p1",
        name = "Night",
        entries = listOf(
            PlaylistEntry(soundId = "asset:rain.ogg", displayName = "Rain", durationMinutes = 30),
            PlaylistEntry(soundId = "scene:s1", displayName = "Storm", durationMinutes = 45),
        ),
    )

    /** The stored fields of each entry; localKey is regenerated on every load. */
    private fun Playlist.stored() = Triple(id, name, entries.map { Triple(it.soundId, it.displayName, it.durationMinutes) })

    @Test
    fun roundTripKeepsEveryStoredField() {
        val loaded = records.decode(records.encode(listOf(night), null))
        assertEquals(listOf(night.stored()), loaded.map { it.stored() })
    }

    @Test
    fun saveKeepsAPlaylistThatDoesNotParse() {
        val broken = """{"id":"p9","name":"Broken","entries":[{"soundId":"a","displayName":"A"}]}"""
        val stored = "[$broken]"

        assertTrue(records.decode(stored).isEmpty())
        val saved = records.encode(listOf(night), stored)
        assertEquals(listOf("p1"), records.decode(saved).map { it.id })
        assertTrue(saved.contains("\"p9\""))
    }

    @Test
    fun sceneEntriesAreRecognizedByTheirPrefix() {
        val (sound, scene) = night.entries
        assertFalse(sound.isScene)
        assertNull(sound.sceneId)
        assertTrue(scene.isScene)
        assertEquals("s1", scene.sceneId)
    }

    @Test
    fun totalMinutesSumsTheEntries() {
        assertEquals(75, night.totalMinutes)
        assertEquals(0, night.copy(entries = emptyList()).totalMinutes)
    }
}
