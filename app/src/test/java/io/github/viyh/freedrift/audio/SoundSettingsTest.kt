package io.github.viyh.freedrift.audio

import io.github.viyh.freedrift.audio.SoundSettings.Mode.CONTINUOUS
import io.github.viyh.freedrift.audio.SoundSettings.Mode.INTERMITTENT
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SoundSettingsTest {

    private val repo = SoundSettingsRepository

    @Test
    fun aSoundWithNothingStoredGetsTheDefaults() {
        assertEquals(SoundSettings(), repo.decode(null, "owl"))
        assertEquals(SoundSettings(), repo.decode("{}", "owl"))
        assertEquals(SoundSettings(), repo.decode("not json", "owl"))
    }

    @Test
    fun storedSettingsRoundTrip() {
        val owl = SoundSettings(mode = INTERMITTENT, minGapSec = 120)
        val raw = repo.withSettings(null, "owl", owl)
        assertEquals(owl, repo.decode(raw, "owl"))
        assertEquals(SoundSettings(), repo.decode(raw, "rain"))
    }

    @Test
    fun theGapIsClampedToItsLimits() {
        assertEquals(SoundSettings.MIN_GAP_MIN_SEC, repo.decode("""{"owl":{"mode":"INTERMITTENT","minGapSec":1}}""", "owl").minGapSec)
        assertEquals(SoundSettings.MIN_GAP_MAX_SEC, repo.decode("""{"owl":{"mode":"INTERMITTENT","minGapSec":99999}}""", "owl").minGapSec)
    }

    @Test
    fun anUnknownModeFallsBackToTheDefaults() {
        assertEquals(SoundSettings(), repo.decode("""{"owl":{"mode":"SHUFFLE","minGapSec":120}}""", "owl"))
    }

    @Test
    fun defaultSettingsAreRemovedAndOtherSoundsKept() {
        val both = repo.withSettings(
            repo.withSettings(null, "owl", SoundSettings(INTERMITTENT, 90)),
            "rain",
            SoundSettings(INTERMITTENT, 30),
        )
        val reset = repo.withSettings(both, "owl", SoundSettings())

        assertFalse(JSONObject(reset).has("owl"))
        assertEquals(SoundSettings(INTERMITTENT, 30), repo.decode(reset, "rain"))
    }

    @Test
    fun defaultsFileEntriesParseCaseInsensitively() {
        assertEquals(SoundSettings(INTERMITTENT, 120), SoundDefaults.parseSettings(JSONObject("""{"mode":"Intermittent","minGapSec":120}""")))
        assertEquals(SoundSettings(CONTINUOUS, 60), SoundDefaults.parseSettings(JSONObject("{}")))
        assertEquals(SoundSettings.MIN_GAP_MAX_SEC, SoundDefaults.parseSettings(JSONObject("""{"mode":"intermittent","minGapSec":5000}"""))?.minGapSec)
        assertNull(SoundDefaults.parseSettings(JSONObject("""{"mode":"shuffle"}""")))
    }

    @Test
    fun defaultsFilePatternsMatchByPrefixOrExactly() {
        val owls = SoundDefaults.buildMatcher("owl*")
        assertEquals(listOf(true, true, false), listOf("owl1", "owlhoot", "barnowl").map(owls))
        val thunder = SoundDefaults.buildMatcher("thunder1")
        assertEquals(listOf(true, false), listOf("thunder1", "thunder12").map(thunder))
    }

    @Test
    fun compareKeyDropsTheAudioExtensionCaseAndPunctuation() {
        assertEquals("greennoise", SoundLibrary.compareKey("Green Noise.ogg"))
        assertEquals("owl1", SoundLibrary.compareKey("Owl-1.MP3"))
        assertEquals("notesbak", SoundLibrary.compareKey("notes.bak"))
    }
}
