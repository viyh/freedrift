package io.github.viyh.freedrift.audio

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.annotation.OptIn
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import io.github.viyh.freedrift.MainActivity
import io.github.viyh.freedrift.R
import io.github.viyh.freedrift.FreeDriftApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// ForwardingPlayer, MediaStyleNotificationHelper and the session callbacks used here are
// all marked unstable in Media3.
@OptIn(UnstableApi::class)
class PlaybackService : LifecycleService() {

    inner class LocalBinder : Binder() {
        fun service(): PlaybackService = this@PlaybackService
    }

    private val binder = LocalBinder()

    private lateinit var playerA: ExoPlayer
    private lateinit var playerB: ExoPlayer
    private lateinit var wrappedA: ForwardingPlayer
    private lateinit var wrappedB: ForwardingPlayer
    private var activeIsA = true
    private fun activePlayer(): ExoPlayer = if (activeIsA) playerA else playerB
    private fun idlePlayer(): ExoPlayer = if (activeIsA) playerB else playerA
    private fun activeWrapped(): ForwardingPlayer = if (activeIsA) wrappedA else wrappedB

    private var mediaSession: MediaSession? = null
    private var isForeground = false

    /** Active layer players, parallel to the current Scene's layers list. Empty when not in scene mode. */
    private val scenePlayers = mutableListOf<ExoPlayer>()
    /** The previous scene's players while a playlist crossfades away from them; released after the fade. */
    private val fadingOutPlayers = mutableSetOf<ExoPlayer>()

    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var audioFocusRequest: AudioFocusRequest? = null
    /** True when we paused playback because we lost focus; used to auto-resume on GAIN. */
    private var pausedByFocus = false
    /** True while we've ducked volume in response to CAN_DUCK. Restored on GAIN. */
    private var ducked = false

    private val wantsPlaybackFlow = MutableStateFlow(false)

    /**
     * Whether playback is meant to be running: set by every play/resume path, cleared by
     * every pause and stop. It doesn't drop out while a player buffers or an intermittent
     * sound sits in its silent gap. state.isPlaying mirrors it.
     */
    private var wantsPlayback = false
        set(v) {
            field = v
            wantsPlaybackFlow.value = v
            holdWakeLock(v)
            _state.update { it.copy(isPlaying = v) }
        }

    // Audible playback keeps the CPU awake by itself, but an intermittent sound's silent gap
    // doesn't: without a wake lock the phone can suspend mid-gap, and the coroutine timer
    // that brings the sound back stalls until something else wakes the phone up.
    private val wakeLock: PowerManager.WakeLock by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FreeDrift:playback")
            .apply { setReferenceCounted(false) }
    }

    // Acquired and released from separate calls: held exactly as long as playback is meant
    // to run, and onDestroy() clears wantsPlayback.
    @SuppressLint("WakelockTimeout", "Wakelock")
    private fun holdWakeLock(hold: Boolean) {
        if (hold && !wakeLock.isHeld) wakeLock.acquire()
        if (!hold && wakeLock.isHeld) wakeLock.release()
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        Log.d(TAG, "audioFocus onChange=$change duckOnNotifications=$duckOnNotifications wantsPlayback=$wantsPlayback")
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Permanent loss: no GAIN is coming, so give the request up and re-request on
                // the next resume. Keeping it would make that resume play without focus.
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
                if (ducked) {
                    ducked = false
                    applyVolumeScaling()
                }
                // Only the user resumes after a permanent loss.
                pausedByFocus = false
                if (wantsPlayback) {
                    log("Paused: another app took over audio")
                    pauseCurrentImmediate(reason = "another app is playing")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (wantsPlayback) {
                    log("Paused: brief audio interruption (call, alarm, assistant)")
                    pausedByFocus = true
                    pauseCurrentImmediate(reason = "interrupted")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Notification-style interruption. User setting picks duck vs pause.
                if (duckOnNotifications) {
                    Log.d(TAG, "audioFocus CAN_DUCK -> duck")
                    ducked = true
                    applyVolumeScaling()
                } else if (wantsPlayback) {
                    log("Paused: notification sound")
                    pausedByFocus = true
                    pauseCurrentImmediate(reason = "notification sound")
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d(TAG, "audioFocus GAIN (ducked=$ducked pausedByFocus=$pausedByFocus)")
                if (ducked) {
                    ducked = false
                    applyVolumeScaling()
                }
                if (pausedByFocus && hasSession()) {
                    pausedByFocus = false
                    autoResume("audio interruption ended")
                }
            }
        }
    }

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val fades = mutableMapOf<ExoPlayer, Job>()
    /** Sound players fading out after a transition, each stopped once its fade ends. */
    private val retiring = mutableMapOf<ExoPlayer, Job>()
    private var timerJob: Job? = null
    /** True while the sleep timer is fading playback out. */
    private var timerFading = false
    private var playlistJob: Job? = null

    /** Logical (pre-scaling) volume each player "wants" to be at. Actual player.volume = logical * appVolume * (duckFactor). */
    private val logicalVolumes = mutableMapOf<ExoPlayer, Float>()

    /** Per-player sound-settings snapshot (what soundId it's playing + the mode/gap for that sound). */
    private val soundSettingsForPlayer = mutableMapOf<ExoPlayer, Pair<String, SoundSettings>>()
    /** Pending intermittent-gap restart jobs. */
    private val intermittentJobs = mutableMapOf<ExoPlayer, Job>()
    private var appVolume: Float = 1f
    private var duckOnNotifications: Boolean = false
    private var pauseOnAudioDisconnect: Boolean = true
    private var resumeOnReconnect: Boolean = true

    var fadeInDuration: Duration = 1.seconds
    var crossfadeDuration: Duration = 8.seconds
    var timerFadeOutDuration: Duration = 30.seconds

    override fun onCreate() {
        super.onCreate()
        // Load persisted settings.
        crossfadeDuration = AppSettings.crossfadeSeconds(this).seconds
        fadeInDuration = AppSettings.fadeInSeconds(this).seconds
        timerFadeOutDuration = AppSettings.timerFadeOutSeconds(this).seconds
        appVolume = AppSettings.appVolume(this)
        duckOnNotifications = AppSettings.duckOnNotifications(this)
        pauseOnAudioDisconnect = AppSettings.pauseOnAudioDisconnect(this)
        resumeOnReconnect = AppSettings.resumeOnReconnect(this)
        _state.update {
            it.copy(
                appVolume = appVolume,
                duckOnNotifications = duckOnNotifications,
                pauseOnAudioDisconnect = pauseOnAudioDisconnect,
                resumeOnReconnect = resumeOnReconnect,
                lastSession = AppSettings.lastSession(this),
            )
        }
        playerA = buildPlayer()
        playerB = buildPlayer()
        wrappedA = wrap(playerA)
        wrappedB = wrap(playerB)
        mediaSession = MediaSession.Builder(this, wrappedA)
            .setCallback(sessionCallback)
            .build()
        outputs = OutputDeviceMonitor(this, ::onAudioBecomingNoisy, ::onOutputConnected, ::onOutputDisconnected)
        outputs.start()
    }

    // Headphone disconnects ("audio becoming noisy") are handled by the service, not by each
    // ExoPlayer: see the headphones section below.
    //
    // Media3's checks for a player stuck while playing are off. On a short loop (Green Noise
    // is ~10 s) the reported position can stall across a loop boundary while the audio plays
    // on, and the check would then shut the player down.
    private fun buildPlayer(): ExoPlayer = ExoPlayer.Builder(this)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            false,
        )
        .setStuckPlayingDetectionTimeoutMs(Int.MAX_VALUE)
        .setStuckPlayingNotEndingTimeoutMs(Int.MAX_VALUE)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (this@apply === activePlayer()) refreshNotification()
                }
                override fun onPlaybackStateChanged(s: Int) {
                    val settings = soundSettingsForPlayer[this@apply]?.second ?: return
                    if (s == Player.STATE_ENDED &&
                        settings.mode == SoundSettings.Mode.INTERMITTENT) {
                        scheduleIntermittentRestart(this@apply, settings)
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Player error", error)
                    recoverFromError(this@apply, error)
                }
            })
        }

    private fun wrap(p: ExoPlayer): ForwardingPlayer = object : ForwardingPlayer(p) {
        override fun play() = resumeFromController()
        override fun pause() = pauseFromController()
        // A controller's stop (a car switching sources, say) pauses, so playback can resume.
        override fun stop() = pauseFromController()
        // Looping ambient audio has no meaningful "track progress" — hide the bar
        // on the lockscreen / notification.
        override fun getDuration(): Long = C.TIME_UNSET
        override fun getContentDuration(): Long = C.TIME_UNSET
    }

    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Sessions live in memory only, so a system restart after a kill would have nothing
        // to play.
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away shouldn't cut off something that's playing or waiting to pick
        // back up (after a call, or for headphones to reconnect). Anything else is done.
        if (wantsPlayback || pausedByFocus || reconnectWait != null) {
            log("App removed from recents; playback kept running")
        } else {
            stop()
        }
    }

    override fun onDestroy() {
        if (hasSession()) log("Playback service shut down with a session loaded")
        outputs.stop()
        cancelReconnectWait()
        wantsPlayback = false
        abandonAudioFocus()
        fades.values.forEach { it.cancel() }
        fades.clear()
        retiring.values.forEach { it.cancel() }
        retiring.clear()
        intermittentJobs.values.forEach { it.cancel() }
        intermittentJobs.clear()
        soundSettingsForPlayer.clear()
        timerJob?.cancel()
        playlistJob?.cancel()
        mediaSession?.release()
        mediaSession = null
        playerA.release()
        playerB.release()
        (scenePlayers + fadingOutPlayers).forEach { runCatching { it.release() } }
        scenePlayers.clear()
        fadingOutPlayers.clear()
        super.onDestroy()
    }

    // --- Public control ---

    fun playSingle(source: SoundSource) {
        stopPlaylistScheduling()
        teardownScene()
        _state.update { it.copy(playlistSession = null, sceneSession = null) }
        playOnActive(source, fadeIn = true)
        markPlaying()
        rememberLastSession(LastSessionRef(LastSessionRef.Kind.SOUND, source.id))
        log("Playing sound: ${source.displayName}")
    }

    fun playPlaylist(playlist: Playlist) {
        // Start at the first entry that still exists; with none, leave playback as it is.
        val first = playlist.entries.indexOfFirst(::canPlay)
        if (first < 0) {
            if (playlist.entries.isNotEmpty()) log("Can't play playlist ${playlist.name}: its sounds and scenes are gone")
            return
        }
        stopPlaylistScheduling()
        teardownScene()
        stopSoundPlayers()
        _state.update { it.copy(playlistSession = PlaylistSession(playlist, first), sceneSession = null) }

        startPlaylistEntry(playlist.entries[first], fadeIn = true)
        markPlaying()
        rememberLastSession(LastSessionRef(LastSessionRef.Kind.PLAYLIST, playlist.id))
        log("Playing playlist: ${playlist.name}")

        playlistJob = lifecycleScope.launch {
            var idx = first
            while (isActive) {
                val entry = playlist.entries[idx]
                val entryMs = entry.durationMinutes.coerceAtLeast(1) * 60_000L
                val crossMs = crossfadeDuration.inWholeMilliseconds
                val waitMs = (entryMs - crossMs).coerceAtLeast(0)
                // Only playing time counts, so a pause (or a headphone drop) can't be
                // followed by the next entry starting up on its own.
                awaitPlayingTime(waitMs)

                val nextIdx = (idx + 1) % playlist.entries.size
                val nextEntry = playlist.entries[nextIdx]
                val ok = transitionPlaylistEntry(nextEntry, nextIdx)
                if (!ok) {
                    Log.w(TAG, "Skipping missing entry ${nextEntry.soundId}")
                    idx = nextIdx
                    continue
                }
                delay(crossMs)
                idx = nextIdx
            }
        }
    }

    /** Whether [entry]'s scene still exists, or its sound id is in a known format. */
    private fun canPlay(entry: PlaylistEntry): Boolean =
        if (entry.isScene) SceneRepository.load(this).any { it.id == entry.sceneId }
        else resolveSoundSource(this, entry.soundId) != null

    /** Start an entry immediately (no prior state assumed beyond playlistSession already set). */
    private fun startPlaylistEntry(entry: PlaylistEntry, fadeIn: Boolean) {
        if (entry.isScene) {
            val scene = SceneRepository.load(this).firstOrNull { it.id == entry.sceneId } ?: return
            startScenePool(scene, fadeDuration = if (fadeIn) fadeInDuration else MIN_FADE)
        } else {
            val source = resolveSoundSource(this, entry.soundId) ?: return
            playOnActive(source, fadeIn)
            _state.update { it.copy(sceneSession = null) }
        }
    }

    /**
     * Returns false if the next entry can't be resolved. Dispatches based on whether
     * the transition is sound→sound (existing crossfadeTo) or involves a scene (parallel
     * fade-out of current audible players + fade-in of new ones over crossfadeDuration).
     */
    private fun transitionPlaylistEntry(next: PlaylistEntry, nextIdx: Int): Boolean {
        val prevWasScene = _state.value.sceneSession != null
        val nextIsScene = next.isScene

        if (!prevWasScene && !nextIsScene) {
            val src = resolveSoundSource(this, next.soundId) ?: return false
            crossfadeTo(src, nextIdx)
            return true
        }

        // Resolve next
        val nextScene = if (nextIsScene) SceneRepository.load(this).firstOrNull { it.id == next.sceneId } else null
        val nextSource = if (!nextIsScene) resolveSoundSource(this, next.soundId) else null
        if (nextIsScene && nextScene == null) return false
        if (!nextIsScene && nextSource == null) return false

        val crossMs = crossfadeDuration

        // 1) Fade out whatever's currently audible.
        if (prevWasScene) {
            val outgoing = scenePlayers.toList()
            scenePlayers.clear() // logically "not current" anymore
            fadeOutAndRelease(outgoing, crossMs)
        } else {
            val outgoing = activePlayer()
            retireAfter(outgoing, fade(outgoing, logicalVolumes[outgoing] ?: 0f, 0f, crossMs))
        }

        // 2) Set up incoming.
        if (nextIsScene) {
            startScenePool(nextScene!!, fadeDuration = crossMs)
            _state.update {
                it.copy(playlistSession = it.playlistSession?.copy(currentIndex = nextIdx))
            }
        } else {
            // Swap to the idle sound player and fade it in.
            activeIsA = !activeIsA
            val p = activePlayer()
            retiring.remove(p)?.cancel()
            p.setMediaItem(buildMediaItem(nextSource!!))
            p.prepare()
            applySoundSettings(p, nextSource.id)
            setLogicalVolume(p, 0f)
            p.playWhenReady = true
            fade(p, 0f, 1f, crossMs)
            mediaSession?.setPlayer(activeWrapped())
            _state.update {
                it.copy(
                    current = nextSource,
                    sceneSession = null,
                    playlistSession = it.playlistSession?.copy(currentIndex = nextIdx),
                )
            }
        }
        refreshNotification()
        return true
    }

    /**
     * Allocates a fresh pool of ExoPlayers for [scene] and fades each layer in to its
     * defaultVolume over [fadeDuration]. Updates sceneSession/MediaSession state.
     * The caller is responsible for clearing any pre-existing scene pool first.
     */
    private fun startScenePool(scene: Scene, fadeDuration: Duration) {
        val resolved = resolveLayers(scene)
        val playable = scene.copy(layers = resolved.map { it.first })
        val primary = primaryLayerIndex(playable)
        val players = resolved.mapIndexed { i, (layer, src) ->
            buildLayerPlayer(playable, layer, src, isPrimary = i == primary)
        }
        scenePlayers.addAll(players)
        players.getOrNull(primary)?.let { mediaSession?.setPlayer(wrap(it)) }

        _state.update {
            it.copy(
                current = resolved.getOrNull(primary)?.second,
                sceneSession = SceneSession(
                    scene = playable,
                    currentVolumes = playable.layers.map { l -> l.defaultVolume.coerceIn(0f, 1f) },
                ),
            )
        }
        refreshNotification()
        players.forEach { startLayer(it, fadeDuration) }
    }

    /**
     * Brings the playing scene in line with an edit saved in the scene editor. Layers the
     * edit removed fade out, added ones fade in, and the rest play on at their live levels
     * unless the edit changed their defaults. Does nothing unless [edited] is playing.
     */
    fun applySceneEdit(edited: Scene) {
        val session = _state.value.sceneSession ?: return
        if (session.scene.id != edited.id) return
        val resolved = resolveLayers(edited)
        val scene = edited.copy(layers = resolved.map { it.first })
        if (scene == session.scene) return

        val oldLayers = session.scene.layers
        val oldPlayers = scenePlayers.toList()
        val match = matchLayers(oldLayers, scene.layers)
        val playing = wantsPlayback

        val kept = match.filterNotNull().toSet()
        val dropped = oldPlayers.filterIndexed { i, _ -> i !in kept }
        // Paused layers are already silent.
        if (playing) fadeOutAndRelease(dropped, fadeInDuration) else dropped.forEach(::releasePlayer)

        val primary = primaryLayerIndex(scene)
        val players = resolved.mapIndexed { j, (layer, src) ->
            match[j]?.let { oldPlayers[it] } ?: buildLayerPlayer(scene, layer, src, isPrimary = j == primary)
        }
        val levels = scene.layers.mapIndexed { j, layer ->
            val default = layer.defaultVolume.coerceIn(0f, 1f)
            val i = match[j] ?: return@mapIndexed default
            if (layer.defaultVolume != oldLayers[i].defaultVolume) default
            else session.currentVolumes.getOrElse(i) { default }
        }
        scenePlayers.clear()
        scenePlayers.addAll(players)
        _state.update {
            it.copy(
                current = resolved.getOrNull(primary)?.second,
                sceneSession = SceneSession(scene = scene, currentVolumes = levels),
            )
        }

        players.getOrNull(primary)?.let { p ->
            // The lock screen shows this layer's title, which carries the scene's name and
            // layer count. Same file, so Media3 swaps the item in place without a restart.
            val item = buildMediaItemForScene(resolved[primary].second, scene, isPrimary = true)
            if (p.currentMediaItem?.mediaMetadata != item.mediaMetadata) p.replaceMediaItem(0, item)
            if ((mediaSession?.player as? ForwardingPlayer)?.wrappedPlayer !== p) mediaSession?.setPlayer(wrap(p))
        }
        if (playing) {
            players.forEachIndexed { j, p ->
                val i = match[j]
                if (i == null) startLayer(p, fadeInDuration)
                else if (levels[j] != session.currentVolumes.getOrNull(i)) {
                    fade(p, logicalVolumes[p] ?: 0f, levels[j], fadeInDuration)
                }
            }
        }
        refreshNotification()
        log("Applied edits to the playing scene: ${scene.name}")
    }

    /**
     * Each layer of [scene] with its sound. A missing file still resolves, to a stand-in
     * that stays silent; only a sound id in no known format is left out.
     */
    private fun resolveLayers(scene: Scene): List<Pair<Layer, SoundSource>> =
        scene.layers.mapNotNull { layer -> resolveSoundSource(this, layer.soundId)?.let { layer to it } }

    /**
     * For each layer in [new], the index of the same layer in [old], or null for a layer
     * [old] doesn't have. Layers pair up by sound, in order, so a sound used twice in a
     * scene still matches up.
     */
    private fun matchLayers(old: List<Layer>, new: List<Layer>): List<Int?> {
        val unmatched = old.indices.groupByTo(mutableMapOf(), { old[it].soundId }, { it })
        return new.map { unmatched[it.soundId]?.removeFirstOrNull() }
    }

    /**
     * The layer the MediaSession follows: the first Continuous one, so the lock screen shows
     * "playing" straight away (an Intermittent layer is silent until its first play), or
     * else the first layer.
     */
    private fun primaryLayerIndex(scene: Scene): Int =
        scene.layers.indexOfFirst { layer ->
            SoundSettingsRepository.get(this, layer.soundId).mode == SoundSettings.Mode.CONTINUOUS
        }.takeIf { it >= 0 } ?: 0

    /** A prepared, silent player for one scene layer; [startLayer] brings it in. */
    private fun buildLayerPlayer(scene: Scene, layer: Layer, src: SoundSource, isPrimary: Boolean): ExoPlayer =
        buildPlayer().also { p ->
            p.setMediaItem(buildMediaItemForScene(src, scene, isPrimary = isPrimary))
            p.prepare()
            applySoundSettings(p, layer.soundId)
            setLogicalVolume(p, 0f)
        }

    /**
     * Fades scene layer [p] in to its level in the session. A Continuous layer starts now;
     * an Intermittent one waits a random 0..2*minGap seconds first, so several of them
     * don't all fire at once.
     */
    private fun startLayer(p: ExoPlayer, fadeDuration: Duration) {
        val settings = soundSettingsForPlayer[p]?.second ?: return
        if (settings.mode == SoundSettings.Mode.INTERMITTENT) {
            scheduleIntermittentFirstPlay(p, settings, fadeDuration)
        } else {
            p.playWhenReady = true
            fade(p, 0f, sceneLevel(p), fadeDuration)
        }
    }

    /** The session's level for scene layer [p], or 0 when [p] isn't a current layer. */
    private fun sceneLevel(p: ExoPlayer): Float =
        _state.value.sceneSession?.currentVolumes?.getOrNull(scenePlayers.indexOf(p)) ?: 0f

    /** Fades [players] out over [duration], then releases them. Intermittent ones don't come back. */
    private fun fadeOutAndRelease(players: List<ExoPlayer>, duration: Duration) {
        if (players.isEmpty()) return
        val ramps = players.map { p ->
            intermittentJobs.remove(p)?.cancel()
            soundSettingsForPlayer.remove(p)
            fadingOutPlayers += p
            fade(p, logicalVolumes[p] ?: 0f, 0f, duration)
        }
        lifecycleScope.launch {
            // A pause cancels the ramps, which releases the players early; they're silent then.
            ramps.joinAll()
            // Anything a stop or new scene already released is gone from the set.
            players.filter { it in fadingOutPlayers }.forEach(::releasePlayer)
        }
    }

    /** Random 0..2*minGap delay before first audible play of an intermittent layer. */
    private fun scheduleIntermittentFirstPlay(
        p: ExoPlayer,
        settings: SoundSettings,
        fadeDuration: Duration,
    ) {
        intermittentJobs[p]?.cancel()
        val maxDelayMs = (settings.minGapSec.toLong() * 2L * 1000L).coerceAtLeast(1L)
        val delayMs = Random.nextLong(0, maxDelayMs + 1)
        intermittentJobs[p] = lifecycleScope.launch {
            // With no wait this runs at once, before the play path marks playback started.
            if (delayMs > 0) {
                delay(delayMs)
                // Player may have been torn down while we waited.
                if (soundSettingsForPlayer[p] == null) return@launch
                // Respect a pause during the wait: resumeCurrentWithFade restarts every
                // scene player, this one included.
                if (!wantsPlayback) return@launch
            }
            p.seekTo(0)
            p.playWhenReady = true
            // The level now, not when the wait began: a slider or an edit may have moved it.
            fade(p, 0f, sceneLevel(p), fadeDuration)
        }
    }

    fun playScene(scene: Scene) {
        if (scene.layers.isEmpty()) return
        stopPlaylistScheduling()
        stopSoundPlayers()
        teardownScene()
        _state.update { it.copy(playlistSession = null) }
        startScenePool(scene, fadeDuration = fadeInDuration)
        markPlaying()
        rememberLastSession(LastSessionRef(LastSessionRef.Kind.SCENE, scene.id))
        log("Playing scene: ${scene.name}")
    }

    private fun rememberLastSession(ref: LastSessionRef) {
        AppSettings.setLastSession(this, ref)
        _state.update { it.copy(lastSession = ref) }
    }

    fun setLayerVolume(layerIndex: Int, volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        val players = scenePlayers
        if (layerIndex !in players.indices) return
        // Direct set — no fade — so slider feels responsive.
        fades[players[layerIndex]]?.cancel()
        setLogicalVolume(players[layerIndex], v)
        _state.update {
            val session = it.sceneSession ?: return@update it
            it.copy(
                sceneSession = session.copy(
                    currentVolumes = session.currentVolumes.toMutableList().also { v2 ->
                        if (layerIndex in v2.indices) v2[layerIndex] = v
                    }
                )
            )
        }
    }

    fun saveSceneLevels() {
        val session = _state.value.sceneSession ?: return
        val live = session.scene.copy(
            layers = session.scene.layers.mapIndexed { i, l ->
                l.copy(defaultVolume = session.currentVolumes.getOrElse(i) { l.defaultVolume })
            }
        )
        // Only the levels go onto the stored scene. Saving the session's copy whole could
        // undo an edit made since the scene started, or bring back a deleted scene.
        val stored = SceneRepository.load(this).firstOrNull { it.id == live.id } ?: return
        val match = matchLayers(live.layers, stored.layers)
        val updated = stored.copy(
            layers = stored.layers.mapIndexed { j, l ->
                match[j]?.let { i -> l.copy(defaultVolume = live.layers[i].defaultVolume) } ?: l
            }
        )
        SceneRepository.upsert(this, updated)
        _state.update { it.copy(sceneSession = session.copy(scene = live)) }
    }

    /** Silences and empties both sound players, dropping any pending work on them. */
    private fun stopSoundPlayers() {
        listOf(playerA, playerB).forEach { p ->
            retiring.remove(p)?.cancel()
            fades.remove(p)?.cancel()
            intermittentJobs.remove(p)?.cancel()
            soundSettingsForPlayer.remove(p)
            p.playWhenReady = false
            p.clearMediaItems()
        }
    }

    /** Stops sound player [p] once [fadeOut] ends, unless a new play claims it first. */
    private fun retireAfter(p: ExoPlayer, fadeOut: Job) {
        retiring.remove(p)?.cancel()
        retiring[p] = lifecycleScope.launch {
            fadeOut.join()
            retiring.remove(p)
            p.playWhenReady = false
            p.clearMediaItems()
            intermittentJobs.remove(p)?.cancel()
            soundSettingsForPlayer.remove(p)
        }
    }

    private fun teardownScene() {
        scenePlayers.forEach(::releasePlayer)
        scenePlayers.clear()
        fadingOutPlayers.toList().forEach(::releasePlayer)
        // Restore MediaSession to playerA wrapper for single/playlist mode.
        mediaSession?.setPlayer(activeWrapped())
    }

    /** Releases a scene player and drops every reference to it, so no pending job touches it again. */
    private fun releasePlayer(p: ExoPlayer) {
        fades.remove(p)?.cancel()
        intermittentJobs.remove(p)?.cancel()
        soundSettingsForPlayer.remove(p)
        logicalVolumes.remove(p)
        errorStreaks.remove(p)
        fadingOutPlayers.remove(p)
        runCatching {
            p.playWhenReady = false
            p.clearMediaItems()
            p.release()
        }
    }

    /** Request audio focus for any playback (all modes use central handling). Idempotent. */
    private fun requestAudioFocus(): Boolean {
        if (audioFocusRequest != null) return true
        val attrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        // willPauseWhenDucked=false lets the system send us CAN_DUCK events, which we
        // handle based on the user's "Duck during notifications" setting.
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .setWillPauseWhenDucked(false)
            .build()
        val granted = audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "requestAudioFocus granted=$granted")
        // Only a granted request is kept; a refused one is retried on the next play/resume.
        if (granted) audioFocusRequest = req else log("Audio focus request was refused; playing anyway")
        registerPlaybackCallback()
        return granted
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
        ducked = false
        pausedByFocus = false
        unregisterPlaybackCallback()
        externallyInterrupted = false
    }

    // --- External playback detection ---
    //
    // Some apps (e.g. Duolingo voice lines) play audio without requesting focus, so our
    // OnAudioFocusChangeListener never fires and Android auto-ducks our MEDIA stream.
    // AudioPlaybackCallback fires on any playback-config change system-wide, letting us
    // react to those cases and apply the same duck-vs-pause policy as the focus path.

    private var audioPlaybackCallback: AudioManager.AudioPlaybackCallback? = null
    private var externallyInterrupted = false

    private fun registerPlaybackCallback() {
        if (audioPlaybackCallback != null) return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                handlePlaybackConfigChanged(configs)
            }
        }
        audioPlaybackCallback = cb
        audioManager.registerAudioPlaybackCallback(cb, null)
    }

    private fun unregisterPlaybackCallback() {
        audioPlaybackCallback?.let { audioManager.unregisterAudioPlaybackCallback(it) }
        audioPlaybackCallback = null
    }

    private fun externalPlaybackActive(configs: List<AudioPlaybackConfiguration>): Boolean {
        // Any config whose attributes don't match ours (USAGE_MEDIA + CONTENT_TYPE_MUSIC)
        // is definitely another app.
        val distinctExternal = configs.any { c ->
            val a = c.audioAttributes
            a.usage != android.media.AudioAttributes.USAGE_MEDIA ||
                a.contentType != android.media.AudioAttributes.CONTENT_TYPE_MUSIC
        }
        if (distinctExternal) return true
        // If all configs match our attrs, fall back to a count check: anything beyond our
        // own active players must be another media app. A scene fading out during a playlist
        // crossfade is still ours, or every scene-to-next transition would look external.
        val ourActive = listOf(playerA, playerB).count { it.playWhenReady } +
            scenePlayers.count { it.playWhenReady } +
            fadingOutPlayers.count { it.playWhenReady }
        return configs.size > ourActive
    }

    private fun handlePlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
        val external = externalPlaybackActive(configs)
        Log.d(TAG, "playbackConfig total=${configs.size} external=$external interrupted=$externallyInterrupted")
        if (external && !externallyInterrupted) {
            externallyInterrupted = true
            if (duckOnNotifications) {
                Log.d(TAG, "external playback -> duck")
                ducked = true
                applyVolumeScaling()
            } else if (wantsPlayback) {
                log("Paused: another app started playing audio")
                pausedByFocus = true
                pauseCurrentImmediate(reason = "another app is playing")
            }
        } else if (!external && externallyInterrupted) {
            externallyInterrupted = false
            Log.d(TAG, "external playback ended -> restore")
            if (ducked) {
                ducked = false
                applyVolumeScaling()
            }
            if (pausedByFocus && hasSession()) {
                pausedByFocus = false
                autoResume("other audio ended")
            }
        }
    }

    // --- Logical-volume layer: all player.volume writes funnel through here so appVolume
    //     and the ducking factor apply uniformly. ---

    private fun volumeScale(): Float = appVolume * (if (ducked) 0.4f else 1f)

    private fun setLogicalVolume(p: ExoPlayer, v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        logicalVolumes[p] = clamped
        p.volume = clamped * volumeScale()
    }

    private fun applyVolumeScaling() {
        val scale = volumeScale()
        logicalVolumes.forEach { (p, lv) -> p.volume = lv * scale }
    }

    fun setAppVolume(v: Float) {
        appVolume = v.coerceIn(0f, 1f)
        AppSettings.setAppVolume(this, appVolume)
        applyVolumeScaling()
        _state.update { it.copy(appVolume = appVolume) }
    }

    fun setDuckOnNotifications(v: Boolean) {
        duckOnNotifications = v
        AppSettings.setDuckOnNotifications(this, v)
        _state.update { it.copy(duckOnNotifications = v) }
    }

    fun setPauseOnAudioDisconnect(v: Boolean) {
        pauseOnAudioDisconnect = v
        AppSettings.setPauseOnAudioDisconnect(this, v)
        if (!v) cancelReconnectWait()
        _state.update { it.copy(pauseOnAudioDisconnect = v) }
    }

    fun setResumeOnReconnect(v: Boolean) {
        resumeOnReconnect = v
        AppSettings.setResumeOnReconnect(this, v)
        _state.update { it.copy(resumeOnReconnect = v) }
    }

    // --- Per-sound settings (Continuous / Intermittent) ---

    /**
     * Looks up the latest per-sound settings for [soundId] and applies them to [p]:
     * sets the right repeatMode, clears any pending intermittent-restart job, and resets
     * the "random-init" flag so we re-seek on next STATE_READY. Call this whenever we
     * put a new media item onto a player.
     */
    private fun applySoundSettings(p: ExoPlayer, soundId: String) {
        val settings = SoundSettingsRepository.get(this, soundId)
        soundSettingsForPlayer[p] = soundId to settings
        intermittentJobs[p]?.cancel()
        intermittentJobs.remove(p)
        p.repeatMode = when (settings.mode) {
            SoundSettings.Mode.CONTINUOUS -> Player.REPEAT_MODE_ONE
            SoundSettings.Mode.INTERMITTENT -> Player.REPEAT_MODE_OFF
        }
        // If user just switched a player to CONTINUOUS while it was ENDED (mid silent gap),
        // wake it back up immediately.
        if (settings.mode == SoundSettings.Mode.CONTINUOUS &&
            p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
        }
    }

    /**
     * Re-reads settings for every loaded sound after the UI changes them. A sound whose
     * settings changed is re-armed for its new mode, so a pending play or gap isn't lost.
     */
    fun refreshSoundSettings() {
        soundSettingsForPlayer.toList().forEach { (p, loaded) ->
            val (soundId, old) = loaded
            val new = SoundSettingsRepository.get(this, soundId)
            if (new == old) return@forEach
            // A scene layer meant to be playing that hasn't started waits for its first play.
            val awaitingFirstPlay = wantsPlayback && !p.playWhenReady && p in scenePlayers
            applySoundSettings(p, soundId)
            when {
                awaitingFirstPlay -> startLayer(p, fadeInDuration)
                new.mode == SoundSettings.Mode.INTERMITTENT && p.playbackState == Player.STATE_ENDED ->
                    scheduleIntermittentRestart(p, new)
            }
        }
    }


    private fun scheduleIntermittentRestart(p: ExoPlayer, settings: SoundSettings) {
        intermittentJobs[p]?.cancel()
        val minMs = settings.minGapSec * 1000L
        val maxMs = minMs * 2L
        val gap = Random.nextLong(minMs, maxMs + 1)
        intermittentJobs[p] = lifecycleScope.launch {
            delay(gap)
            // Re-check settings at wake-time (user may have toggled to Continuous while we were sleeping).
            val currentMode = soundSettingsForPlayer[p]?.second?.mode
            if (currentMode == SoundSettings.Mode.INTERMITTENT) {
                p.seekTo(0)
                // If user paused during the gap, player stays paused at 0; resume makes it audible.
            }
        }
    }

    fun stop() {
        if (hasSession()) log("Stopped")
        wantsPlayback = false
        cancelReconnectWait()
        fades.values.forEach { it.cancel() }
        fades.clear()
        intermittentJobs.values.forEach { it.cancel() }
        intermittentJobs.clear()
        timerJob?.cancel()
        timerJob = null
        timerFading = false
        stopPlaylistScheduling()
        teardownScene()
        stopSoundPlayers()
        abandonAudioFocus()
        // Preserve lastSession so it resurfaces on next launch.
        _state.update {
            PlaybackState(
                appVolume = appVolume,
                duckOnNotifications = duckOnNotifications,
                pauseOnAudioDisconnect = pauseOnAudioDisconnect,
                resumeOnReconnect = resumeOnReconnect,
                lastSession = it.lastSession,
            )
        }
        demoteFromForeground()
        stopSelf()
    }

    /** Immediate pause from the app's own controls. Sleep timer has its own gradual
     *  fade-out path instead. */
    fun pause() = userPause("in the app")

    fun resume() {
        if (resumeCurrentWithFade()) log("Resumed in the app")
    }

    /** Play from the notification, lock screen, or a headset button. */
    private fun resumeFromController() {
        if (resumeCurrentWithFade()) log("Resumed by ${controllerLabel()}")
    }

    /** Pause from the notification, lock screen, or a headset button. */
    private fun pauseFromController() = userPause("by ${controllerLabel()}")

    /** A deliberate pause: stays paused, whatever focus or headphone events follow. */
    private fun userPause(source: String) {
        val wasPlaying = wantsPlayback
        pausedByFocus = false
        cancelReconnectWait()
        pauseCurrentImmediate()
        if (wasPlaying) log("Paused $source")
    }

    /** [reason] is shown in the player when something other than the user paused playback. */
    private fun pauseCurrentImmediate(reason: String? = null) {
        _state.update { it.copy(pausedReason = reason) }
        wantsPlayback = false
        // Also silence a scene still fading out from a playlist transition.
        fadingOutPlayers.forEach { p ->
            fades[p]?.cancel()
            p.playWhenReady = false
        }
        scenePlayers.forEach { p ->
            if (p.playWhenReady) {
                fades[p]?.cancel()
                p.playWhenReady = false
            }
        }
        // Covers a sound still fading out after a playlist moved on to a scene.
        pauseActiveImmediate()
        refreshNotification()
    }

    private fun pauseActiveImmediate() {
        listOf(playerA, playerB).forEach { p ->
            if (p.playWhenReady) {
                fades[p]?.cancel()
                p.playWhenReady = false
            }
        }
    }

    /** Returns false when there was nothing to resume. */
    private fun resumeCurrentWithFade(): Boolean {
        // Guard against a spurious play-button tap while already playing (e.g. if the
        // lockscreen button briefly showed the wrong state). Otherwise resume resets
        // every layer's volume to 0 and fades up — an audible "restart".
        if (wantsPlayback) return false
        val session = _state.value.sceneSession
        if (session != null && scenePlayers.isNotEmpty()) {
            scenePlayers.forEachIndexed { i, p ->
                val target = session.currentVolumes.getOrElse(i) { 0f }
                if (p.playbackState == Player.STATE_IDLE) p.prepare() // recover from an error
                setLogicalVolume(p, 0f)
                p.playWhenReady = true
                fade(p, 0f, target, fadeInDuration)
            }
        } else {
            val p = activePlayer()
            if (p.currentMediaItem == null) return false
            if (p.playbackState == Player.STATE_IDLE) p.prepare() // recover from an error
            setLogicalVolume(p, 0f)
            p.playWhenReady = true
            fade(p, 0f, 1f, fadeInDuration)
        }
        markPlaying()
        return true
    }

    /** Bookkeeping shared by every path that starts or resumes playback. */
    private fun markPlaying() {
        pausedByFocus = false
        cancelReconnectWait()
        requestAudioFocus()
        wantsPlayback = true
        _state.update { it.copy(pausedReason = null) }
        promoteToForeground()
    }


    fun setSleepTimer(duration: Duration) {
        cancelTimerJob()
        if (duration <= Duration.ZERO) {
            _state.update { it.copy(timerEndsAt = null, timerTotalMs = null) }
            return
        }
        val totalMs = duration.inWholeMilliseconds
        val endsAt = System.currentTimeMillis() + totalMs
        _state.update { it.copy(timerEndsAt = endsAt, timerTotalMs = totalMs) }
        log("Sleep timer set for ${duration.inWholeMinutes} min")
        timerJob = lifecycleScope.launch {
            while (true) {
                val remaining = endsAt - System.currentTimeMillis()
                if (remaining <= timerFadeOutDuration.inWholeMilliseconds) break
                delay(1_000)
            }
            // Fade out every currently-audible player (single/playlist/scene).
            timerFading = true
            val allPlayers = listOf(playerA, playerB) + scenePlayers
            val jobs = allPlayers.map { p ->
                launch {
                    fades[p]?.cancelAndJoin()
                    rampVolume(p, logicalVolumes[p] ?: 0f, 0f, timerFadeOutDuration)
                    p.playWhenReady = false
                }
            }
            jobs.forEach { it.join() }
            timerFading = false
            // Settle into an ordinary paused state, so scene state and the play button
            // agree and nothing (focus, headphones) brings playback back. A playlist only
            // counts playing time, so it picks up where it was on the next play.
            val wasPlaying = wantsPlayback
            pausedByFocus = false
            cancelReconnectWait()
            pauseCurrentImmediate(reason = if (wasPlaying) "sleep timer ended" else _state.value.pausedReason)
            _state.update { it.copy(timerEndsAt = null, timerTotalMs = null) }
            log("Sleep timer ended")
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeDuration = seconds.coerceIn(0, AppSettings.MAX_CROSSFADE_SEC).seconds
        AppSettings.setCrossfadeSeconds(this, seconds)
    }

    fun setFadeInSeconds(seconds: Int) {
        fadeInDuration = seconds.coerceIn(0, AppSettings.MAX_FADE_IN_SEC).seconds
        AppSettings.setFadeInSeconds(this, seconds)
    }

    fun setTimerFadeOutSeconds(seconds: Int) {
        timerFadeOutDuration = seconds.coerceIn(0, AppSettings.MAX_TIMER_FADE_OUT_SEC).seconds
        AppSettings.setTimerFadeOutSeconds(this, seconds)
    }

    fun cancelTimer() {
        if (timerJob?.isActive == true) log("Sleep timer cancelled")
        cancelTimerJob()
        _state.update { it.copy(timerEndsAt = null, timerTotalMs = null) }
    }

    /** Cancels the sleep timer; a fade-out already under way is undone. */
    private fun cancelTimerJob() {
        timerJob?.cancel()
        timerJob = null
        if (timerFading) {
            timerFading = false
            if (wantsPlayback) restoreLevels()
        }
    }

    /** Fades every current player back up to its level. */
    private fun restoreLevels() {
        if (_state.value.sceneSession != null) {
            scenePlayers.forEach { p -> fade(p, logicalVolumes[p] ?: 0f, sceneLevel(p), fadeInDuration) }
        } else {
            val p = activePlayer()
            if (p.currentMediaItem != null) fade(p, logicalVolumes[p] ?: 0f, 1f, fadeInDuration)
        }
    }

    /**
     * Resumes on the system's cue: focus back, other audio ended, or headphones back.
     * Android only lets a foreground service start audio from the background.
     */
    private fun autoResume(cue: String) {
        if (!isForeground) {
            log("Not resuming ($cue): the playback service isn't in the foreground")
            return
        }
        if (resumeCurrentWithFade()) log("Resumed: $cue")
    }

    // --- Playback internals ---

    private fun playOnActive(source: SoundSource, fadeIn: Boolean) {
        val p = activePlayer()
        val idle = idlePlayer()
        retiring.remove(p)?.cancel()
        retiring.remove(idle)?.cancel()
        // Stop the idle player if it was still playing from a prior crossfade that got canceled.
        idle.playWhenReady = false
        idle.clearMediaItems()
        fades[idle]?.cancel()
        intermittentJobs.remove(idle)?.cancel()
        soundSettingsForPlayer.remove(idle)

        if (p.currentMediaItem?.mediaId != source.id) {
            p.setMediaItem(buildMediaItem(source))
            p.prepare()
        }
        applySoundSettings(p, source.id)
        setLogicalVolume(p, 0f)
        p.playWhenReady = true
        _state.update {
            it.copy(current = source)
        }
        if (fadeIn) {
            fade(p, 0f, 1f, fadeInDuration)
        } else {
            setLogicalVolume(p, 1f)
        }
    }

    private fun crossfadeTo(nextSource: SoundSource, nextIndex: Int) {
        val outgoing = activePlayer()
        val incoming = idlePlayer()

        retiring.remove(incoming)?.cancel()
        incoming.setMediaItem(buildMediaItem(nextSource))
        incoming.prepare()
        applySoundSettings(incoming, nextSource.id)
        setLogicalVolume(incoming, 0f)
        incoming.playWhenReady = true

        // Swap which player is "active". Session follows the active player.
        activeIsA = !activeIsA
        mediaSession?.setPlayer(activeWrapped())

        _state.update {
            it.copy(
                current = nextSource,
                playlistSession = it.playlistSession?.copy(currentIndex = nextIndex),
            )
        }
        refreshNotification()

        val fadeOut = fade(outgoing, logicalVolumes[outgoing] ?: 0f, 0f, crossfadeDuration)
        fade(incoming, 0f, 1f, crossfadeDuration)
        retireAfter(outgoing, fadeOut)
    }

    private fun stopPlaylistScheduling() {
        playlistJob?.cancel()
        playlistJob = null
    }

    /** Suspends until [ms] of playing time has passed. Time spent paused doesn't count. */
    private suspend fun awaitPlayingTime(ms: Long) {
        var remaining = ms
        while (remaining > 0) {
            wantsPlaybackFlow.first { it }
            val start = SystemClock.elapsedRealtime()
            withTimeoutOrNull(remaining) { wantsPlaybackFlow.first { !it } }
            remaining -= SystemClock.elapsedRealtime() - start
        }
    }

    // --- Fade helpers ---

    private fun fade(p: ExoPlayer, from: Float, to: Float, duration: Duration): Job {
        fades[p]?.cancel()
        val j = lifecycleScope.launch {
            rampVolume(p, from, to, duration)
        }
        fades[p] = j
        return j
    }

    private suspend fun rampVolume(p: ExoPlayer, from: Float, to: Float, duration: Duration) {
        // Clamp to a minimum audible-safe ramp even when the setting is 0, to avoid
        // clicks/pops when a track starts mid-transient.
        val effective = if (duration < MIN_FADE) MIN_FADE else duration
        val steps = max(1, effective.inWholeMilliseconds / STEP_MS).toInt()
        val delta = (to - from) / steps
        repeat(steps) { i ->
            setLogicalVolume(p, from + delta * (i + 1))
            delay(STEP_MS)
        }
        setLogicalVolume(p, to)
    }

    // --- Foreground notification ---

    private fun promoteToForeground() {
        val notif = buildMediaNotification()
        if (!isForeground) {
            try {
                startForeground(
                    FreeDriftApp.NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
                isForeground = true
            } catch (e: Throwable) {
                Log.e(TAG, "startForeground FAILED", e)
                log("Couldn't start the playback service in the foreground (${e.javaClass.simpleName}); Android may cut playback once the screen is off")
                return
            }
            // A bound service that is foreground but was never *started* still dies when the
            // Activity unbinds (screen lock, leaving the app). Starting ourselves fixes that.
            // A plain start is allowed now that we're foreground, and unlike
            // startForegroundService() it carries no deadline to crash on.
            runCatching { startService(Intent(this, PlaybackService::class.java)) }
                .onFailure { log("Couldn't keep the playback service running (${it.javaClass.simpleName})") }
        } else {
            updateNotification(notif)
        }
    }

    private fun refreshNotification() {
        if (!isForeground) return
        updateNotification(buildMediaNotification())
    }

    // Only ever updates the foreground-service notification already posted by
    // startForeground(); without the notification permission Android just doesn't show it.
    @SuppressLint("MissingPermission")
    private fun updateNotification(notif: Notification) {
        runCatching {
            NotificationManagerCompat.from(this).notify(FreeDriftApp.NOTIF_ID, notif)
        }
    }

    private fun demoteFromForeground() {
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
    }

    private fun buildMediaItem(source: SoundSource): MediaItem =
        MediaItem.Builder()
            .setUri(source.toUri())
            .setMediaId(source.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(source.displayName)
                    .setArtist(_state.value.playlistSession?.playlist?.name ?: getString(R.string.app_name))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    private fun buildMediaItemForScene(source: SoundSource, scene: Scene, isPrimary: Boolean): MediaItem {
        // The PRIMARY layer is the one the MediaSession binds to, so its metadata is what
        // the lockscreen/notification shows. Give it the scene name. Others get layer names
        // (not shown, but useful for debugging / future layer switching UI).
        val metadata = MediaMetadata.Builder()
            .setTitle(if (isPrimary) scene.name else source.displayName)
            .setArtist(if (isPrimary) "${scene.layers.size} layers" else scene.name)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder()
            .setUri(source.toUri())
            .setMediaId(source.id)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun buildMediaNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val s = _state.value
        val title = when {
            s.sceneSession != null -> s.sceneSession.scene.name
            else -> s.current?.displayName ?: getString(R.string.app_name)
        }
        val subtitle = when {
            s.sceneSession != null -> "${s.sceneSession.scene.layers.size} layers"
            s.playlistSession != null -> "${s.playlistSession.playlist.name} · ${s.playlistSession.currentIndex + 1} of ${s.playlistSession.playlist.entries.size}"
            else -> getString(R.string.app_name)
        }
        val session = mediaSession
        val builder = NotificationCompat.Builder(this, FreeDriftApp.CHANNEL_PLAYBACK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (session != null) {
            builder.setStyle(MediaStyleNotificationHelper.MediaStyle(session))
        }
        return builder.build()
    }

    // --- Headphones dropping and coming back ---
    //
    // "Audio becoming noisy" is handled here rather than by each ExoPlayer. Per-player
    // handling paused scene layers behind the service's back (state kept saying "playing"),
    // and the service needs to know *why* it paused to resume when the same headphones
    // reconnect.

    private lateinit var outputs: OutputDeviceMonitor

    private class ReconnectWait(val since: Long, var device: OutputDevice?)

    /** Set while paused because headphones dropped; any deliberate play or pause clears it. */
    private var reconnectWait: ReconnectWait? = null
    private var reconnectJob: Job? = null

    private val reconnectWakeLock: PowerManager.WakeLock by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FreeDrift:reconnect")
            .apply { setReferenceCounted(false) }
    }

    private fun onAudioBecomingNoisy() {
        // A pending resume after a call counts too, or the call ending would start playback
        // on the speaker.
        if (!wantsPlayback && !pausedByFocus) return
        if (!pauseOnAudioDisconnect) {
            log("Headphones disconnected; kept playing on the phone (pausing is turned off)")
            return
        }
        pausedByFocus = false
        pauseCurrentImmediate(reason = "headphones disconnected")
        // The broadcast usually lands a moment before the device disappears, so which
        // headphones dropped may only be known once onOutputDisconnected runs.
        val dropped = outputs.recentlyRemoved(DISCONNECT_MATCH_MS)
        reconnectWait = ReconnectWait(SystemClock.elapsedRealtime(), dropped)
        log("Paused: headphones disconnected" + (dropped?.let { " (${it.label})" } ?: ""))
    }

    private fun onOutputDisconnected(device: OutputDevice) {
        log("Audio output disconnected: ${device.label}")
        val wait = reconnectWait ?: return
        if (wait.device == null && SystemClock.elapsedRealtime() - wait.since <= DISCONNECT_MATCH_MS) {
            wait.device = device
        }
    }

    private fun onOutputConnected(device: OutputDevice) {
        log("Audio output connected: ${device.label}")
        val wait = reconnectWait ?: return
        if (!resumeOnReconnect || wait.device?.sameAs(device) == false) return
        val awayMs = SystemClock.elapsedRealtime() - wait.since
        if (awayMs > RECONNECT_WINDOW.inWholeMilliseconds) {
            log("Not resuming: ${device.label} came back after ${awayMs / 60_000} min")
            reconnectWait = null
            return
        }
        if (reconnectJob?.isActive == true) return
        reconnectWakeLock.acquire(ROUTE_WAIT_TIMEOUT_MS)
        reconnectJob = lifecycleScope.launch {
            try {
                // Let the system move media back onto the headphones first, so the opening
                // second doesn't come out of the phone speaker.
                repeat(ROUTE_CHECKS) {
                    delay(ROUTE_CHECK_INTERVAL_MS)
                    if (reconnectWait !== wait || !outputs.isConnected(device)) return@launch
                    if (outputs.mediaRoutedToHeadphones()) {
                        reconnectJob = null
                        autoResume("${device.label} reconnected")
                        return@launch
                    }
                }
                log("Not resuming: audio isn't playing through ${device.label} yet")
            } finally {
                if (reconnectWakeLock.isHeld) reconnectWakeLock.release()
            }
        }
    }

    private fun cancelReconnectWait() {
        reconnectWait = null
        reconnectJob?.cancel()
        reconnectJob = null
    }

    // --- Player errors ---
    //
    // A player that hits an error (its audio output vanishing mid-write during a Bluetooth
    // hiccup, say) goes idle and stays silent until prepare() is called again.

    private class ErrorStreak(var count: Int, var lastAt: Long)

    private val errorStreaks = mutableMapOf<ExoPlayer, ErrorStreak>()

    private fun recoverFromError(p: ExoPlayer, error: PlaybackException) {
        val name = p.currentMediaItem?.mediaMetadata?.title ?: "sound"
        // A lone sound has nothing else playing, so a dead player means a silent session:
        // show it as paused so the play button starts over. A failed scene layer leaves the
        // other layers playing, and a playlist moves on at the next entry.
        val loneSound = p === activePlayer() &&
            _state.value.sceneSession == null && _state.value.playlistSession == null
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION) {
            log("Can't play $name: file is missing or no longer accessible")
            if (loneSound) pauseCurrentImmediate(reason = "sound file missing")
            return
        }
        val now = SystemClock.elapsedRealtime()
        val streak = errorStreaks[p]?.takeIf { now - it.lastAt < ERROR_STREAK_RESET_MS } ?: ErrorStreak(0, now)
        streak.count++
        streak.lastAt = now
        errorStreaks[p] = streak
        val wait = ERROR_RETRY_BACKOFF.getOrNull(streak.count - 1)
        val detail = error.cause?.message?.let { ": $it" }.orEmpty()
        if (wait == null) {
            log("Playback error on $name (${error.errorCodeName}$detail); giving up after ${streak.count - 1} retries")
            if (loneSound) pauseCurrentImmediate(reason = "playback error")
            return
        }
        log("Playback error on $name (${error.errorCodeName}$detail); retrying in ${wait.inWholeSeconds}s")
        lifecycleScope.launch {
            delay(wait)
            val stillCurrent = p === activePlayer() || p in scenePlayers
            // Go by the state, not playerError: Media3 can clear the error while the player
            // stays idle (it did after its own stuck-player stop, leaving the layer silent).
            if (stillCurrent && wantsPlayback && p.playbackState == Player.STATE_IDLE) p.prepare()
        }
    }

    // --- Who pressed play/pause ---
    //
    // For the playback log: a pause from a headset button (earbuds pressed into a pillow)
    // reads very differently from one on the lock screen.

    private var lastMediaKey: String? = null
    private var lastMediaKeyAt = 0L

    private val sessionCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            val key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            if (key?.action == KeyEvent.ACTION_DOWN) {
                lastMediaKey = KeyEvent.keyCodeToString(key.keyCode).removePrefix("KEYCODE_")
                lastMediaKeyAt = SystemClock.elapsedRealtime()
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    /** Who sent the play/pause being handled. Only meaningful inside a session controller call. */
    private fun controllerLabel(): String {
        val pkg = mediaSession?.controllerForCurrentRequest?.packageName ?: "unknown controller"
        val key = lastMediaKey
        if (key != null && SystemClock.elapsedRealtime() - lastMediaKeyAt < MEDIA_KEY_ATTRIBUTION_MS) {
            return "media button $key ($pkg)"
        }
        return if (pkg == "com.android.systemui") "notification / lock screen" else pkg
    }

    private fun hasSession(): Boolean = _state.value.current != null || _state.value.sceneSession != null

    private fun log(message: String) = PlaybackLog.add(this, message)

    companion object {
        private const val TAG = "FreeDrift"
        private const val STEP_MS = 50L
        private val MIN_FADE: Duration = 50.milliseconds

        private val RECONNECT_WINDOW: Duration = AppSettings.RECONNECT_WINDOW_MIN.minutes
        /** How far apart the "becoming noisy" broadcast and the device removal may land. */
        private const val DISCONNECT_MATCH_MS = 10_000L
        private const val ROUTE_CHECKS = 5
        private const val ROUTE_CHECK_INTERVAL_MS = 1_500L
        private const val ROUTE_WAIT_TIMEOUT_MS = 15_000L
        private const val MEDIA_KEY_ATTRIBUTION_MS = 2_000L

        private val ERROR_RETRY_BACKOFF = listOf(2.seconds, 5.seconds, 15.seconds, 30.seconds, 60.seconds)
        /** Errors further apart than this count as a fresh problem with fresh retries. */
        private const val ERROR_STREAK_RESET_MS = 10 * 60_000L
    }
}

data class PlaybackState(
    val current: SoundSource? = null,
    /** Playback is meant to be running; stays true while buffering or in an intermittent gap. */
    val isPlaying: Boolean = false,
    val timerEndsAt: Long? = null,
    val timerTotalMs: Long? = null,
    val playlistSession: PlaylistSession? = null,
    val sceneSession: SceneSession? = null,
    val appVolume: Float = 1f,
    val duckOnNotifications: Boolean = false,
    val pauseOnAudioDisconnect: Boolean = true,
    val resumeOnReconnect: Boolean = true,
    val lastSession: LastSessionRef? = null,
    /** Why playback is paused, when something other than the user paused it. */
    val pausedReason: String? = null,
)

data class PlaylistSession(
    val playlist: Playlist,
    val currentIndex: Int,
)

data class SceneSession(
    val scene: Scene,
    /** Current volume per layer, parallel to scene.layers. Updated live as sliders move. */
    val currentVolumes: List<Float>,
)
