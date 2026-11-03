package io.github.viyh.freedrift.audio

import android.content.Context

/**
 * Ships a curated set of scenes. First launch seeds them; bumping STARTERS_VERSION
 * re-seeds the specs that changed (upsert by name) so shipped tweaks to the default
 * layers land for existing installs without disturbing user-created scenes or the
 * user's levels in the other starter scenes.
 *
 * Sound lookups use SoundLibrary.compareKey (lowercased, alphanumerics only) with
 * a startsWith fallback. Missing layers are silently skipped; a spec whose layers
 * all go missing is skipped entirely.
 */
object StarterScenes {

    // Bump when a spec changes or is added, and set that spec's changedIn to the new
    // value. A launch with a stored version below this one upserts only the specs
    // changed since then, matched by scene name: a changed scene the user renamed or
    // deleted comes back under its shipped name.
    private const val STARTERS_VERSION = 8

    // changedIn is the STARTERS_VERSION a spec last changed in. Specs untouched since
    // per-spec tracking began count as 6.
    private data class Spec(val name: String, val layers: List<LayerSpec>, val changedIn: Int = 6)
    private data class LayerSpec(val key: String, val volume: Float)

    private val specs = listOf(
        Spec("Japanese Garden", listOf(
            LayerSpec("windchimesbamboo", 0.60f),
            LayerSpec("windchimeslow", 0.70f),
            LayerSpec("waterfountain", 0.30f),
            LayerSpec("birdshigh", 0.20f),
        )),
        Spec("Rainy Forest Night", changedIn = 8, layers = listOf(
            LayerSpec("rainloudtrees", 0.75f),
            LayerSpec("thunder", 0.45f),
            LayerSpec("owl02", 0.10f),
            LayerSpec("owl04", 0.10f),
            LayerSpec("windstrongtrees", 0.25f),
            LayerSpec("noisegreen", 0.13f),
        )),
        Spec("Summer Forest Day", listOf(
            LayerSpec("birdshigh", 0.55f),
            LayerSpec("windgentleleaves", 0.35f),
            LayerSpec("stream", 0.30f),
        )),
        Spec("Country Summer Night", listOf(
            LayerSpec("crickets", 0.60f),
            LayerSpec("owl01", 0.18f),
            LayerSpec("owl04", 0.15f),
            LayerSpec("windgentleleaves", 0.25f),
        )),
        Spec("Cat by the Fireplace", listOf(
            LayerSpec("firecracklestrong", 0.55f),
            LayerSpec("catpurr", 0.35f),
            LayerSpec("windstronghowl", 0.20f),
        )),
        Spec("Stormy Night", listOf(
            LayerSpec("thunder", 0.55f),
            LayerSpec("raindownpourstreet", 0.65f),
            LayerSpec("windstronghowl", 0.35f),
            LayerSpec("noisebrown", 0.05f),
        )),
        Spec("Shore", listOf(
            LayerSpec("wavesbeachireland", 0.65f),
            LayerSpec("seagulls", 0.50f),
            LayerSpec("boatmooring1", 0.40f),
        )),
        Spec("Meditation", listOf(
            LayerSpec("singingbowlseries", 0.50f),
            LayerSpec("suikinkutsu", 0.35f),
            LayerSpec("windchimeshigh", 0.20f),
        )),
        Spec("Cozy Morning", listOf(
            LayerSpec("raingarden", 0.55f),
            LayerSpec("birdsbinaural", 0.30f),
            LayerSpec("firecracklegentle", 0.35f),
        )),
        Spec("Spaceship", listOf(
            LayerSpec("noisebrown", 0.25f),
            LayerSpec("machinedrone01", 0.80f),
            LayerSpec("machinedrone02", 0.30f),
            LayerSpec("machinehigh", 0.40f),
            LayerSpec("electronicbeeps", 0.10f),
        )),
    )

    fun seedIfNeeded(context: Context) {
        val existingScenes = SceneRepository.load(context)
        val seededVersion = AppSettings.startersSeededVersion(context)
        val legacyFlag = AppSettings.startersSeeded(context)

        // Nothing to do if we've already seeded this version AND the scenes
        // store is non-empty (empty store catches migrations where the flag
        // survived but the scene prefs file didn't).
        if (seededVersion >= STARTERS_VERSION &&
            legacyFlag &&
            existingScenes.isNotEmpty()) {
            return
        }

        // Per-sound default settings come from assets/sound_defaults.json.
        SoundDefaults.apply(context)

        val library = SoundLibrary.all(context)
        val existingByName = existingScenes.associateBy { it.name }

        // A first launch (or an emptied store) gets every spec; an upgrade gets only the
        // specs changed since the version it last seeded.
        val seedAll = !legacyFlag || existingScenes.isEmpty()
        specs.filter { seedAll || it.changedIn > seededVersion }.forEach { spec ->
            val layers = spec.layers.mapNotNull { ls ->
                val match = findSound(library, ls.key) ?: return@mapNotNull null
                Layer(
                    soundId = match.id,
                    displayName = match.displayName,
                    defaultVolume = ls.volume,
                )
            }
            if (layers.isEmpty()) return@forEach
            // Preserve the original id for starter scenes that already exist so
            // any saved references (e.g. last-session pointer, playlist entries)
            // keep working after the refresh.
            val existingId = existingByName[spec.name]?.id
            val scene = if (existingId != null) {
                Scene(id = existingId, name = spec.name, layers = layers)
            } else {
                Scene(name = spec.name, layers = layers)
            }
            SceneRepository.upsert(context, scene)
        }

        AppSettings.setStartersSeeded(context, true)
        AppSettings.setStartersSeededVersion(context, STARTERS_VERSION)
    }

    private fun findSound(library: List<SoundSource>, desiredKey: String): SoundSource? {
        val target = SoundLibrary.compareKey(desiredKey)
        return library.firstOrNull { SoundLibrary.compareKey(it.displayName) == target }
            ?: library.firstOrNull { SoundLibrary.compareKey(it.displayName).startsWith(target) }
    }
}
