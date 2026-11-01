package io.github.viyh.freedrift.audio

import android.content.Context

/**
 * User-tweakable settings, persisted in SharedPreferences.
 */
object AppSettings {
    private const val PREFS = "settings"

    private const val KEY_CROSSFADE_SEC = "crossfade_sec"
    private const val KEY_FADE_IN_SEC = "fade_in_sec"
    private const val KEY_TIMER_FADE_OUT_SEC = "timer_fade_out_sec"
    private const val KEY_APP_VOLUME = "app_volume"
    private const val KEY_DUCK_ON_NOTIFICATIONS = "duck_on_notifications"
    private const val KEY_PAUSE_ON_AUDIO_DISCONNECT = "pause_on_audio_disconnect"
    private const val KEY_RESUME_ON_RECONNECT = "resume_on_reconnect"
    private const val KEY_AUTO_RESUME_ON_LAUNCH = "auto_resume_on_launch"
    private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
    private const val KEY_SCREEN_DIM_WHILE_PLAYING = "screen_dim_while_playing"
    private const val KEY_LAST_SESSION = "last_session"
    private const val KEY_LAST_TAB = "last_tab"
    private const val KEY_STARTERS_SEEDED = "starters_seeded"
    private const val KEY_STARTERS_SEEDED_VERSION = "starters_seeded_version"

    private const val DEFAULT_CROSSFADE_SEC = 8
    private const val DEFAULT_FADE_IN_SEC = 1
    private const val DEFAULT_TIMER_FADE_OUT_SEC = 30
    private const val DEFAULT_APP_VOLUME = 1f
    private const val DEFAULT_DUCK_ON_NOTIFICATIONS = false
    private const val DEFAULT_PAUSE_ON_AUDIO_DISCONNECT = true
    private const val DEFAULT_RESUME_ON_RECONNECT = true
    private const val DEFAULT_AUTO_RESUME_ON_LAUNCH = true
    private const val DEFAULT_HAPTIC_FEEDBACK = true
    private const val DEFAULT_SCREEN_DIM_WHILE_PLAYING = false

    const val MAX_CROSSFADE_SEC = 30
    const val MAX_FADE_IN_SEC = 30
    const val MAX_TIMER_FADE_OUT_SEC = 120

    /** How long after dropping out the same headphones can reconnect and resume playback. */
    const val RECONNECT_WINDOW_MIN = 15

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun crossfadeSeconds(c: Context): Int =
        prefs(c).getInt(KEY_CROSSFADE_SEC, DEFAULT_CROSSFADE_SEC).coerceIn(0, MAX_CROSSFADE_SEC)

    fun setCrossfadeSeconds(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_CROSSFADE_SEC, v.coerceIn(0, MAX_CROSSFADE_SEC)).apply()
    }

    fun fadeInSeconds(c: Context): Int =
        prefs(c).getInt(KEY_FADE_IN_SEC, DEFAULT_FADE_IN_SEC).coerceIn(0, MAX_FADE_IN_SEC)

    fun setFadeInSeconds(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_FADE_IN_SEC, v.coerceIn(0, MAX_FADE_IN_SEC)).apply()
    }

    fun timerFadeOutSeconds(c: Context): Int =
        prefs(c).getInt(KEY_TIMER_FADE_OUT_SEC, DEFAULT_TIMER_FADE_OUT_SEC)
            .coerceIn(0, MAX_TIMER_FADE_OUT_SEC)

    fun setTimerFadeOutSeconds(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_TIMER_FADE_OUT_SEC, v.coerceIn(0, MAX_TIMER_FADE_OUT_SEC)).apply()
    }

    fun appVolume(c: Context): Float =
        prefs(c).getFloat(KEY_APP_VOLUME, DEFAULT_APP_VOLUME).coerceIn(0f, 1f)

    fun setAppVolume(c: Context, v: Float) {
        prefs(c).edit().putFloat(KEY_APP_VOLUME, v.coerceIn(0f, 1f)).apply()
    }

    fun duckOnNotifications(c: Context): Boolean =
        prefs(c).getBoolean(KEY_DUCK_ON_NOTIFICATIONS, DEFAULT_DUCK_ON_NOTIFICATIONS)

    fun setDuckOnNotifications(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_DUCK_ON_NOTIFICATIONS, v).apply()
    }

    fun pauseOnAudioDisconnect(c: Context): Boolean =
        prefs(c).getBoolean(KEY_PAUSE_ON_AUDIO_DISCONNECT, DEFAULT_PAUSE_ON_AUDIO_DISCONNECT)

    fun setPauseOnAudioDisconnect(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_PAUSE_ON_AUDIO_DISCONNECT, v).apply()
    }

    fun resumeOnReconnect(c: Context): Boolean =
        prefs(c).getBoolean(KEY_RESUME_ON_RECONNECT, DEFAULT_RESUME_ON_RECONNECT)

    fun setResumeOnReconnect(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_RESUME_ON_RECONNECT, v).apply()
    }

    fun autoResumeOnLaunch(c: Context): Boolean =
        prefs(c).getBoolean(KEY_AUTO_RESUME_ON_LAUNCH, DEFAULT_AUTO_RESUME_ON_LAUNCH)

    fun setAutoResumeOnLaunch(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_AUTO_RESUME_ON_LAUNCH, v).apply()
    }

    fun hapticFeedback(c: Context): Boolean =
        prefs(c).getBoolean(KEY_HAPTIC_FEEDBACK, DEFAULT_HAPTIC_FEEDBACK)

    fun setHapticFeedback(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_HAPTIC_FEEDBACK, v).apply()
    }

    fun screenDimWhilePlaying(c: Context): Boolean =
        prefs(c).getBoolean(KEY_SCREEN_DIM_WHILE_PLAYING, DEFAULT_SCREEN_DIM_WHILE_PLAYING)

    fun setScreenDimWhilePlaying(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_SCREEN_DIM_WHILE_PLAYING, v).apply()
    }

    /** Serialized "kind:targetId" e.g. "sound:asset:rain.ogg", "playlist:<uuid>", "scene:<uuid>". */
    fun lastSession(c: Context): LastSessionRef? {
        val raw = prefs(c).getString(KEY_LAST_SESSION, null) ?: return null
        val parts = raw.split(":", limit = 2)
        if (parts.size != 2) return null
        val kind = when (parts[0]) {
            "sound" -> LastSessionRef.Kind.SOUND
            "playlist" -> LastSessionRef.Kind.PLAYLIST
            "scene" -> LastSessionRef.Kind.SCENE
            else -> return null
        }
        return LastSessionRef(kind, parts[1])
    }

    fun setLastSession(c: Context, ref: LastSessionRef) {
        val prefix = when (ref.kind) {
            LastSessionRef.Kind.SOUND -> "sound"
            LastSessionRef.Kind.PLAYLIST -> "playlist"
            LastSessionRef.Kind.SCENE -> "scene"
        }
        prefs(c).edit().putString(KEY_LAST_SESSION, "$prefix:${ref.targetId}").apply()
    }

    fun clearLastSession(c: Context) {
        prefs(c).edit().remove(KEY_LAST_SESSION).apply()
    }

    /** Name of the tab the app was last showing, so the next launch opens on it. */
    fun lastTab(c: Context): String? = prefs(c).getString(KEY_LAST_TAB, null)

    fun setLastTab(c: Context, name: String) {
        prefs(c).edit().putString(KEY_LAST_TAB, name).apply()
    }

    fun startersSeeded(c: Context): Boolean =
        prefs(c).getBoolean(KEY_STARTERS_SEEDED, false)

    fun setStartersSeeded(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(KEY_STARTERS_SEEDED, v).apply()
    }

    fun startersSeededVersion(c: Context): Int =
        prefs(c).getInt(KEY_STARTERS_SEEDED_VERSION, 0)

    fun setStartersSeededVersion(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_STARTERS_SEEDED_VERSION, v).apply()
    }
}

data class LastSessionRef(val kind: Kind, val targetId: String) {
    enum class Kind { SOUND, PLAYLIST, SCENE }
}
