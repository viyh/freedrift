package io.github.viyh.freedrift.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.viyh.freedrift.audio.AppSettings
import io.github.viyh.freedrift.audio.LastSessionRef
import io.github.viyh.freedrift.audio.Scene
import io.github.viyh.freedrift.audio.PlaybackState
import io.github.viyh.freedrift.audio.Playlist
import io.github.viyh.freedrift.audio.SoundSettings
import io.github.viyh.freedrift.audio.SoundSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

enum class Tab(val label: String, val subtitle: String) {
    SOUNDS("Sounds", "Individual sounds and loops"),
    SCENES("Scenes", "Layered soundscapes"),
    PLAYLISTS("Playlists", "Sequences of sounds and scenes"),
    SETTINGS("Settings", "Preferences and info"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: PlaybackState,
    sounds: List<SoundSource>,
    playlists: List<Playlist>,
    scenes: List<Scene>,
    crossfadeSeconds: Int,
    fadeInSeconds: Int,
    timerFadeOutSeconds: Int,
    appVolume: Float,
    duckOnNotifications: Boolean,
    pauseOnAudioDisconnect: Boolean,
    resumeOnReconnect: Boolean,
    autoResumeOnLaunch: Boolean,
    hapticFeedback: Boolean,
    screenDimWhilePlaying: Boolean,
    onSetCrossfadeSeconds: (Int) -> Unit,
    onSetFadeInSeconds: (Int) -> Unit,
    onSetTimerFadeOutSeconds: (Int) -> Unit,
    onSetAppVolume: (Float) -> Unit,
    onSetDuckOnNotifications: (Boolean) -> Unit,
    onSetPauseOnAudioDisconnect: (Boolean) -> Unit,
    onSetResumeOnReconnect: (Boolean) -> Unit,
    onSetAutoResumeOnLaunch: (Boolean) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onSetScreenDimWhilePlaying: (Boolean) -> Unit,
    onResumeLastSession: () -> Unit,
    lastSessionName: String?,
    onPlay: (SoundSource) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onEditPlaylist: (Playlist) -> Unit,
    onNewPlaylist: () -> Unit,
    onPlayScene: (Scene) -> Unit,
    onEditScene: (Scene) -> Unit,
    onNewScene: () -> Unit,
    onReorderScenes: (List<Scene>) -> Unit,
    onSetLayerVolume: (Int, Float) -> Unit,
    onSaveSceneLevels: () -> Unit,
    onUpdateSceneDefaults: (Scene) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSetTimer: (Duration) -> Unit,
    onCancelTimer: () -> Unit,
    onPickSound: () -> Unit,
    onRemoveUserSound: (SoundSource.UserFile) -> Unit,
    soundSettings: Map<String, SoundSettings>,
    onSetSoundSettings: (String, SoundSettings) -> Unit,
    onRequestBatteryExemption: () -> Unit,
    isBatteryExempt: Boolean,
    tab: Tab,
    onTabChange: (Tab) -> Unit,
    canGoBack: Boolean,
    onBack: () -> Unit,
) {
    var timerDialogOpen by remember { mutableStateOf(false) }
    var batteryTipDismissed by rememberSaveable { mutableStateOf(false) }

    // Screen-dim mode: keep the window awake but drop its brightness far below
    // normal, so the phone can play at bedside without auto-locking or lighting
    // up the room. Only active while something is actually playing.
    val window = LocalActivity.current?.window
    val isPlaying = state.isPlaying
    DisposableEffect(window, screenDimWhilePlaying, isPlaying) {
        val w = window
        val dim = screenDimWhilePlaying && isPlaying
        if (w != null) {
            val lp = w.attributes
            lp.screenBrightness = if (dim) 0.02f
            else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            w.attributes = lp
            if (dim) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            w?.let {
                val lp = it.attributes
                lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                it.attributes = lp
                it.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // Single drag-progress that drives the Now Playing transition: 0 = closed
    // (off-screen, below), 1 = fully open. Swipe-up on the mini-player and
    // swipe-down on the Now Playing top bar both adjust this value directly,
    // so the drag is continuous — the expanded panel follows your finger as
    // it slides up from behind the mini-player (or back down when closing).
    val dragScope = rememberCoroutineScope()
    val expandProgress = remember { Animatable(0f) }
    val isExpanded = expandProgress.value > 0.5f

    val hasPlayback = state.current != null || state.sceneSession != null
    val showMini = hasPlayback || (state.lastSession != null && lastSessionName != null)

    var navBarHeightPx by remember { mutableIntStateOf(0) }
    var miniColHeightPx by remember { mutableIntStateOf(0) }

    // If nothing is available to show, ensure the expanded panel is fully closed
    // and drop the stale mini-player height so tab content reclaims the space.
    LaunchedEffect(showMini) {
        if (!showMini) {
            if (expandProgress.value > 0f) expandProgress.animateTo(0f)
            miniColHeightPx = 0
        }
    }

    BackHandler(enabled = !isExpanded) {
        if (canGoBack) onBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat()
        val statusBarTopPx = WindowInsets.statusBars.getTop(LocalDensity.current)
        // The drawer lives between the status bar and the nav bar; anchoring it
        // here means the expanded panel's TopAppBar sits below the status bar
        // when fully open without any per-Scaffold inset gymnastics.
        val panelTopPx = statusBarTopPx
        val panelHeightPx = (totalHeightPx - navBarHeightPx - statusBarTopPx).coerceAtLeast(1f)

        val openPanel: () -> Unit = {
            dragScope.launch { expandProgress.animateTo(1f, tween(220)) }
        }
        val closePanel: () -> Unit = {
            dragScope.launch { expandProgress.animateTo(0f, tween(220)) }
        }
        // Long-press-play action: clear the session and re-start it from the
        // beginning (scene, playlist, or single sound — whatever last played).
        val restartFromBeginning: () -> Unit = {
            onStop()
            onResumeLastSession()
        }

        // Swipe-up on the mini-player: increase progress as user drags up.
        // Down-drag is clamped so it never lowers progress below 0.
        val miniDragModifier = Modifier.pointerInput(panelHeightPx) {
            detectVerticalDragGestures(
                onVerticalDrag = { _, dy ->
                    dragScope.launch {
                        val delta = -dy / panelHeightPx
                        expandProgress.snapTo((expandProgress.value + delta).coerceIn(0f, 1f))
                    }
                },
                onDragEnd = {
                    dragScope.launch {
                        expandProgress.animateTo(
                            if (expandProgress.value > 0.15f) 1f else 0f,
                            tween(220),
                        )
                    }
                },
                onDragCancel = {
                    dragScope.launch { expandProgress.animateTo(0f, tween(220)) }
                },
            )
        }

        // Drag-down on the Now Playing top bar: decrease progress.
        val expandedDragModifier = Modifier.pointerInput(panelHeightPx) {
            detectVerticalDragGestures(
                onVerticalDrag = { _, dy ->
                    dragScope.launch {
                        val delta = -dy / panelHeightPx
                        expandProgress.snapTo((expandProgress.value + delta).coerceIn(0f, 1f))
                    }
                },
                onDragEnd = {
                    dragScope.launch {
                        expandProgress.animateTo(
                            if (expandProgress.value < 0.85f) 0f else 1f,
                            tween(220),
                        )
                    }
                },
                onDragCancel = {
                    dragScope.launch { expandProgress.animateTo(1f, tween(220)) }
                },
            )
        }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(tab.label, fontWeight = FontWeight.Light)
                            Text(
                                tab.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        when (tab) {
                            Tab.SOUNDS -> IconButton(onClick = onPickSound) {
                                Icon(Icons.Default.Add, "Add sound", tint = MaterialTheme.colorScheme.primary)
                            }
                            Tab.SCENES -> IconButton(onClick = onNewScene) {
                                Icon(Icons.Default.Add, "New scene", tint = MaterialTheme.colorScheme.primary)
                            }
                            Tab.PLAYLISTS -> IconButton(onClick = onNewPlaylist) {
                                Icon(Icons.Default.Add, "New playlist", tint = MaterialTheme.colorScheme.primary)
                            }
                            Tab.SETTINGS -> {}
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    )
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        },
        bottomBar = {
            Column(modifier = Modifier.onSizeChanged { navBarHeightPx = it.height }) {
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                NavigationBar(containerColor = Color.Black) {
                    Tab.values().forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = {
                                onTabChange(t)
                                closePanel()
                            },
                            icon = { Icon(iconFor(t), contentDescription = t.label) },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(pad)
                .padding(bottom = with(LocalDensity.current) { miniColHeightPx.toDp() })
        ) {
            Column(Modifier.fillMaxSize()) {
                val showBatteryTip = !isBatteryExempt &&
                    !batteryTipDismissed &&
                    tab != Tab.SETTINGS
                if (showBatteryTip) {
                    BatteryExemptionTip(
                        onGoToSettings = { onTabChange(Tab.SETTINGS) },
                        onDismiss = { batteryTipDismissed = true },
                    )
                }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                Tab.SOUNDS -> SoundsTab(
                    sounds = sounds,
                    current = state.current,
                    onPlay = onPlay,
                    onRemoveUserSound = onRemoveUserSound,
                    soundSettings = soundSettings,
                    onSetSoundSettings = onSetSoundSettings,
                )
                Tab.SCENES -> ScenesTab(
                    scenes = scenes,
                    sounds = sounds,
                    state = state,
                    onPlayScene = onPlayScene,
                    onEditScene = onEditScene,
                    onReorderScenes = onReorderScenes,
                )
                Tab.PLAYLISTS -> PlaylistsTab(
                    playlists = playlists,
                    sounds = sounds,
                    scenes = scenes,
                    state = state,
                    onPlayPlaylist = onPlayPlaylist,
                    onEditPlaylist = onEditPlaylist,
                )
                Tab.SETTINGS -> SettingsTab(
                    crossfadeSeconds = crossfadeSeconds,
                    fadeInSeconds = fadeInSeconds,
                    timerFadeOutSeconds = timerFadeOutSeconds,
                    duckOnNotifications = duckOnNotifications,
                    pauseOnAudioDisconnect = pauseOnAudioDisconnect,
                    resumeOnReconnect = resumeOnReconnect,
                    autoResumeOnLaunch = autoResumeOnLaunch,
                    hapticFeedback = hapticFeedback,
                    screenDimWhilePlaying = screenDimWhilePlaying,
                    onSetCrossfadeSeconds = onSetCrossfadeSeconds,
                    onSetFadeInSeconds = onSetFadeInSeconds,
                    onSetTimerFadeOutSeconds = onSetTimerFadeOutSeconds,
                    onSetDuckOnNotifications = onSetDuckOnNotifications,
                    onSetPauseOnAudioDisconnect = onSetPauseOnAudioDisconnect,
                    onSetResumeOnReconnect = onSetResumeOnReconnect,
                    onSetAutoResumeOnLaunch = onSetAutoResumeOnLaunch,
                    onSetHapticFeedback = onSetHapticFeedback,
                    onSetScreenDimWhilePlaying = onSetScreenDimWhilePlaying,
                    isBatteryExempt = isBatteryExempt,
                    onRequestBatteryExemption = onRequestBatteryExemption,
                )
                    }
                }
            }
        }
    }

        // Drawer above the nav bar. Size it exactly to panelHeightPx pixels via
        // Modifier.layout so its measured height can't drift from the pixel value
        // we use for positioning (dp<->px rounding would otherwise leave a 1px
        // gap between the mini-player and the expanded panel mid-drag).
        if (showMini || expandProgress.value > 0f) {
            val panelHeightInt = panelHeightPx.toInt()
            val boundaryY = ((1f - expandProgress.value) * panelHeightPx).roundToInt()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .offset { IntOffset(0, panelTopPx) }
                    .layout { measurable, incomingConstraints ->
                        val placeable = measurable.measure(
                            incomingConstraints.copy(
                                minHeight = panelHeightInt,
                                maxHeight = panelHeightInt,
                            )
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .clipToBounds(),
            ) {
                // Expanded panel: anchored to the top of the drawer, pushed down
                // by (1 - progress) * panelHeight at rest so only the mini-player
                // strip above it is visible until the user drags up.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, boundaryY) },
                ) {
                    val focusedSound = state.current
                        ?: state.lastSession
                            ?.takeIf { it.kind == LastSessionRef.Kind.SOUND }
                            ?.let { ref -> sounds.firstOrNull { it.id == ref.targetId } }
                    val focusedScene = state.sceneSession?.scene
                        ?: state.lastSession
                            ?.takeIf { it.kind == LastSessionRef.Kind.SCENE }
                            ?.let { ref -> scenes.firstOrNull { it.id == ref.targetId } }
                    ExpandedPlayer(
                        state = state,
                        appVolume = appVolume,
                        hapticsEnabled = hapticFeedback,
                        onSetAppVolume = onSetAppVolume,
                        onSetLayerVolume = onSetLayerVolume,
                        onSaveSceneLevels = onSaveSceneLevels,
                        onPause = onPause,
                        onResume = {
                            // Active playback (including scenes): resume in place.
                            // Stopped with a last session: restart that session fresh.
                            if (state.current != null || state.sceneSession != null) {
                                onResume()
                            } else {
                                onResumeLastSession()
                            }
                        },
                        onStop = onStop,
                        onRestart = restartFromBeginning,
                        onOpenTimer = { timerDialogOpen = true },
                        onClose = closePanel,
                        lastSessionName = lastSessionName,
                        dragModifier = expandedDragModifier,
                        soundSettings = soundSettings,
                        onSetSoundSettings = onSetSoundSettings,
                        focusedSound = focusedSound,
                        focusedScene = focusedScene,
                        onUpdateSceneDefaults = onUpdateSceneDefaults,
                    )
                }

                // Mini-player: anchored to the bottom of the drawer, offset up
                // by progress * panelHeight so its bottom tracks the top of the
                // expanded panel exactly at every drag position.
                if (showMini) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .offset { IntOffset(0, boundaryY - panelHeightInt) }
                            .background(Color.Black)
                            .onSizeChanged { miniColHeightPx = it.height },
                    ) {
                        HorizontalDivider(
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        )
                        MiniPlayer(
                            state = state,
                            lastSessionName = lastSessionName,
                            hapticsEnabled = hapticFeedback,
                            onPause = onPause,
                            onResume = onResume,
                            onStop = onStop,
                            onRestart = restartFromBeginning,
                            onResumeLast = onResumeLastSession,
                            onOpenTimer = { timerDialogOpen = true },
                            onTap = openPanel,
                            dragModifier = miniDragModifier,
                        )
                        HorizontalDivider(
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        )
                    }
                }
            }
        }
    }

    if (timerDialogOpen) {
        TimerDialog(
            state = state,
            onSetTimer = {
                onSetTimer(it)
                timerDialogOpen = false
            },
            onCancelTimer = {
                onCancelTimer()
                timerDialogOpen = false
            },
            onDismiss = { timerDialogOpen = false },
        )
    }
}

private fun iconFor(t: Tab) = when (t) {
    Tab.SOUNDS -> Icons.Default.MusicNote
    Tab.SCENES -> Icons.Default.GraphicEq
    Tab.PLAYLISTS -> Icons.Default.LibraryMusic
    Tab.SETTINGS -> Icons.Default.Settings
}

// ---------- Circular play/pause button (mini + expanded) ----------

/**
 * Filled circular play/pause button. Tap toggles play/pause via [onClick];
 * long-press stops (when playing) or restarts the focused session from the
 * beginning (when paused/stopped) via [onLongClick]. Large hit target so it
 * works half-asleep.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CircularPlayButton(
    isPlaying: Boolean,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .combinedClickable(
                onClick = {
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                },
                onLongClick = {
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onLongClick()
                },
                onLongClickLabel = if (isPlaying) "Stop" else "Restart from beginning",
            ),
    ) {
        Icon(
            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(iconSize),
        )
    }
}

// ---------- Mini player ----------

@Composable
private fun MiniPlayer(
    state: PlaybackState,
    lastSessionName: String?,
    hapticsEnabled: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onResumeLast: () -> Unit,
    onOpenTimer: () -> Unit,
    onTap: () -> Unit,
    dragModifier: Modifier,
) {
    val hasPlayback = state.current != null || state.sceneSession != null
    val title = when {
        state.sceneSession != null -> state.sceneSession.scene.name
        state.current != null -> state.current.displayName
        lastSessionName != null -> lastSessionName
        else -> ""
    }
    val subtitle = when {
        hasPlayback && !state.isPlaying && state.pausedReason != null -> "Paused · ${state.pausedReason}"
        state.sceneSession != null -> "${state.sceneSession.scene.layers.size} layers"
        state.playlistSession != null ->
            "${state.playlistSession.playlist.name} · ${state.playlistSession.currentIndex + 1} of ${state.playlistSession.playlist.entries.size}"
        !hasPlayback && lastSessionName != null -> "Last played"
        else -> null
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        onClick = onTap,
        modifier = Modifier
            .fillMaxWidth()
            .then(dragModifier),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onOpenTimer) {
                    Icon(
                        Icons.Default.Bedtime,
                        contentDescription = "Sleep timer",
                        tint = if (state.timerEndsAt != null)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(8.dp))
                CircularPlayButton(
                    isPlaying = state.isPlaying,
                    hapticsEnabled = hapticsEnabled,
                    onClick = when {
                        state.isPlaying -> onPause
                        hasPlayback -> onResume
                        else -> onResumeLast
                    },
                    onLongClick = if (state.isPlaying) onStop else onRestart,
                    size = 52.dp,
                    iconSize = 28.dp,
                )
            }
            // Sleep-timer progress thread
            if (state.timerEndsAt != null && state.timerTotalMs != null && state.timerTotalMs > 0) {
                var remainingMs by remember { mutableIntStateOf(0) }
                LaunchedEffect(state.timerEndsAt) {
                    val endsAt = state.timerEndsAt
                    while (true) {
                        remainingMs = (endsAt - System.currentTimeMillis())
                            .coerceAtLeast(0L).toInt()
                        if (remainingMs == 0) break
                        delay(500)
                    }
                }
                val fraction = (remainingMs.toFloat() / state.timerTotalMs.toFloat())
                    .coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}

// ---------- Timer dialog (opened from mini player) ----------

@Composable
private fun TimerDialog(
    state: PlaybackState,
    onSetTimer: (Duration) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val active = state.timerEndsAt != null
    var sliderMinutes by remember {
        mutableStateOf(
            if (active && state.timerTotalMs != null)
                (state.timerTotalMs / 60_000f).coerceAtLeast(1f)
            else 0f
        )
    }

    var remainingMs by remember { mutableStateOf(0L) }
    LaunchedEffect(state.timerEndsAt) {
        while (state.timerEndsAt != null) {
            remainingMs = (state.timerEndsAt - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1_000)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column {
                Text(
                    when {
                        active -> "Remaining: ${formatMs(remainingMs)}"
                        sliderMinutes.roundToInt() == 0 -> "Off"
                        else -> formatMinutes(sliderMinutes.roundToInt())
                    },
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = sliderMinutes,
                    onValueChange = { sliderMinutes = it },
                    valueRange = 0f..720f,
                    enabled = !active,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    )
                )
                if (!active) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 60, 90).forEach { m ->
                            TextButton(onClick = { onSetTimer(m.minutes) }) { Text("${m}m") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (active) {
                TextButton(onClick = onCancelTimer) { Text("Cancel timer") }
            } else {
                TextButton(
                    onClick = { onSetTimer(sliderMinutes.roundToInt().minutes) },
                    enabled = sliderMinutes.roundToInt() > 0,
                ) { Text("Start") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------- Sounds tab ----------

@Composable
private fun SoundsTab(
    sounds: List<SoundSource>,
    current: SoundSource?,
    onPlay: (SoundSource) -> Unit,
    onRemoveUserSound: (SoundSource.UserFile) -> Unit,
    soundSettings: Map<String, SoundSettings>,
    onSetSoundSettings: (String, SoundSettings) -> Unit,
) {
    var gapEditingFor: SoundSource? by remember { mutableStateOf(null) }

    if (sounds.isEmpty()) {
        EmptyState("No sounds yet.\nDrop .ogg files in app/src/main/assets/sounds/ or tap + to add one from your device.")
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(sounds, key = { it.id }) { s ->
            val settings = soundSettings[s.id] ?: SoundSettings()
            Surface(
                onClick = { onPlay(s) },
                color = if (current?.id == s.id)
                    MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        s.displayName,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    ModeChip(
                        settings = settings,
                        onClick = {
                            if (settings.mode == SoundSettings.Mode.INTERMITTENT) {
                                gapEditingFor = s
                            } else {
                                onSetSoundSettings(
                                    s.id,
                                    settings.copy(mode = SoundSettings.Mode.INTERMITTENT),
                                )
                            }
                        },
                    )
                    if (s is SoundSource.UserFile) {
                        IconButton(onClick = { onRemoveUserSound(s) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    gapEditingFor?.let { s ->
        val current = soundSettings[s.id] ?: SoundSettings()
        GapSliderDialog(
            soundName = s.displayName,
            initial = current.minGapSec,
            onConfirm = { newMin ->
                onSetSoundSettings(s.id, current.copy(minGapSec = newMin))
                gapEditingFor = null
            },
            onSwitchToContinuous = {
                onSetSoundSettings(s.id, current.copy(mode = SoundSettings.Mode.CONTINUOUS))
                gapEditingFor = null
            },
            onDismiss = { gapEditingFor = null },
        )
    }
}

@Composable
private fun ModeChip(
    settings: SoundSettings,
    onClick: () -> Unit,
) {
    val intermittent = settings.mode == SoundSettings.Mode.INTERMITTENT
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(
            imageVector = if (intermittent) Icons.Default.Timelapse else Icons.Default.AllInclusive,
            contentDescription = if (intermittent)
                "Intermittent — tap to adjust gap"
            else "Continuous — tap to switch to intermittent",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GapSliderDialog(
    soundName: String,
    initial: Int,
    onConfirm: (Int) -> Unit,
    onSwitchToContinuous: () -> Unit,
    onDismiss: () -> Unit,
) {
    var seconds by remember(initial) { mutableStateOf(initial.toFloat()) }
    val rounded = seconds.roundToInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(soundName) },
        text = {
            Column {
                Text(
                    "Minimum gap between plays: ${formatSeconds(rounded)}",
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    "Maximum is ${formatSeconds(rounded * 2)} (2× min).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = seconds,
                    onValueChange = { seconds = it },
                    valueRange = SoundSettings.MIN_GAP_MIN_SEC.toFloat()..SoundSettings.MIN_GAP_MAX_SEC.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                TextButton(onClick = onSwitchToContinuous) {
                    Icon(
                        Icons.Default.AllInclusive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Switch to continuous")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(rounded) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun formatSeconds(s: Int): String {
    val m = s / 60
    val r = s % 60
    return when {
        m == 0 -> "${s}s"
        r == 0 -> "${m}m"
        else -> "${m}m ${r}s"
    }
}

// ---------- Scenes tab ----------

@Composable
private fun ScenesTab(
    scenes: List<Scene>,
    sounds: List<SoundSource>,
    state: PlaybackState,
    onPlayScene: (Scene) -> Unit,
    onEditScene: (Scene) -> Unit,
    onReorderScenes: (List<Scene>) -> Unit,
) {
    val soundIds = remember(sounds) { sounds.mapTo(HashSet(sounds.size)) { it.id } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (scenes.isEmpty()) {
            EmptyState("No scenes yet.\nA scene is a layered bundle of sounds — rain, wind, distant thunder, etc. — each with its own volume. Tap + to build one.")
            return
        }

        val lazyListState = rememberLazyListState()
        val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
            val updated = scenes.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
            onReorderScenes(updated)
        }

        LazyColumn(
            state = lazyListState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(scenes, key = { it.id }) { scene ->
                ReorderableItem(reorderState, key = scene.id) {
                    val isActive = state.sceneSession?.scene?.id == scene.id
                    Surface(
                        onClick = { onPlayScene(scene) },
                        color = if (isActive) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.DragIndicator,
                                contentDescription = "Drag to reorder",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.draggableHandle(),
                            )
                            Spacer(Modifier.size(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(scene.name, color = MaterialTheme.colorScheme.onBackground)
                                Text(
                                    "${scene.layers.size} layers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val missing = scene.layers.any { it.soundId !in soundIds }
                            if (missing) {
                                MissingRefWarning("This scene references a sound that's no longer available. Edit to fix.")
                            }
                            IconButton(onClick = { onEditScene(scene) }) {
                                Icon(Icons.Default.Edit, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Playlists tab ----------

@Composable
private fun PlaylistsTab(
    playlists: List<Playlist>,
    sounds: List<SoundSource>,
    scenes: List<Scene>,
    state: PlaybackState,
    onPlayPlaylist: (Playlist) -> Unit,
    onEditPlaylist: (Playlist) -> Unit,
) {
    val soundIds = remember(sounds) { sounds.mapTo(HashSet(sounds.size)) { it.id } }
    val sceneIds = remember(scenes) { scenes.mapTo(HashSet(scenes.size)) { it.id } }
    if (playlists.isEmpty()) {
        EmptyState("No playlists yet.\nTap + to create one. Pick sounds, set how long each should play before fading into the next.")
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        items(playlists, key = { it.id }) { p ->
            val isActive = state.playlistSession?.playlist?.id == p.id
            val currentIndex = state.playlistSession?.currentIndex
            Surface(
                onClick = { onPlayPlaylist(p) },
                color = if (isActive) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = MaterialTheme.colorScheme.onBackground)
                        val subtitle = buildString {
                            append("${p.entries.size} entries · ${p.totalMinutes} min total")
                            if (isActive && currentIndex != null) {
                                append(" · playing ${currentIndex + 1} of ${p.entries.size}")
                            }
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val missing = p.entries.any { e ->
                        if (e.isScene) e.sceneId !in sceneIds
                        else e.soundId !in soundIds
                    }
                    if (missing) {
                        MissingRefWarning("This playlist references an item that's no longer available. Edit to fix.")
                    }
                    IconButton(onClick = { onEditPlaylist(p) }) {
                        Icon(Icons.Default.Edit, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------- Missing-ref warning badge on scene/playlist rows ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingRefWarning(message: String) {
    val tooltipState = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(message) } },
        state = tooltipState,
    ) {
        IconButton(onClick = { scope.launch { tooltipState.show() } }) {
            Icon(
                Icons.Default.Warning,
                contentDescription = message,
                tint = Color(0xFFE6B800),
            )
        }
    }
}

// ---------- Battery exemption tip (shown above non-Settings tabs) ----------

@Composable
private fun BatteryExemptionTip(
    onGoToSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        onClick = onGoToSettings,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.BatteryAlert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Grant battery exemption",
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    "Tap to open Settings and allow uninterrupted overnight playback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------- Settings tab ----------

@Composable
private fun SettingsTab(
    crossfadeSeconds: Int,
    fadeInSeconds: Int,
    timerFadeOutSeconds: Int,
    duckOnNotifications: Boolean,
    pauseOnAudioDisconnect: Boolean,
    resumeOnReconnect: Boolean,
    autoResumeOnLaunch: Boolean,
    hapticFeedback: Boolean,
    screenDimWhilePlaying: Boolean,
    onSetCrossfadeSeconds: (Int) -> Unit,
    onSetFadeInSeconds: (Int) -> Unit,
    onSetTimerFadeOutSeconds: (Int) -> Unit,
    onSetDuckOnNotifications: (Boolean) -> Unit,
    onSetPauseOnAudioDisconnect: (Boolean) -> Unit,
    onSetResumeOnReconnect: (Boolean) -> Unit,
    onSetAutoResumeOnLaunch: (Boolean) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onSetScreenDimWhilePlaying: (Boolean) -> Unit,
    isBatteryExempt: Boolean,
    onRequestBatteryExemption: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!isBatteryExempt) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.BatteryAlert, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Battery optimization", color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            "Grant exemption for uninterrupted overnight playback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onRequestBatteryExemption) { Text("Grant") }
                }
            }
        }

        SwitchSettingCard(
            title = "Duck during notifications",
            description = "When a notification sound plays, lower the volume instead of pausing.",
            checked = duckOnNotifications,
            onCheckedChange = onSetDuckOnNotifications,
        )
        SwitchSettingCard(
            title = "Pause when headphones disconnect",
            description = "Pause playback instead of switching to the phone speaker when earbuds or Bluetooth drop.",
            checked = pauseOnAudioDisconnect,
            onCheckedChange = onSetPauseOnAudioDisconnect,
        )
        SwitchSettingCard(
            title = "Resume when headphones reconnect",
            description = "If the same headphones come back within ${AppSettings.RECONNECT_WINDOW_MIN} minutes of dropping out, pick up where playback left off.",
            checked = resumeOnReconnect,
            onCheckedChange = onSetResumeOnReconnect,
            enabled = pauseOnAudioDisconnect,
        )
        SwitchSettingCard(
            title = "Resume last session on launch",
            description = "Automatically start playing the last sound or scene when you open the app.",
            checked = autoResumeOnLaunch,
            onCheckedChange = onSetAutoResumeOnLaunch,
        )
        SwitchSettingCard(
            title = "Haptic feedback",
            description = "Vibration tick when tapping or long-pressing the play/pause button.",
            checked = hapticFeedback,
            onCheckedChange = onSetHapticFeedback,
        )
        SwitchSettingCard(
            title = "Keep screen dim while playing",
            description = "Keep the screen on but very dim while playback runs, so the phone can sit bedside without auto-locking or lighting up the room.",
            checked = screenDimWhilePlaying,
            onCheckedChange = onSetScreenDimWhilePlaying,
        )

        SecondsSettingCard(
            title = "Fade in",
            description = "How long it takes to ramp up to full volume when playback starts or resumes.",
            seconds = fadeInSeconds,
            maxSeconds = 30,
            onChange = onSetFadeInSeconds,
        )
        SecondsSettingCard(
            title = "Crossfade",
            description = "Overlap when a playlist advances to the next track.",
            seconds = crossfadeSeconds,
            maxSeconds = 30,
            onChange = onSetCrossfadeSeconds,
        )
        SecondsSettingCard(
            title = "Sleep-timer fade-out",
            description = "Gradual ramp to silence when the sleep timer ends.",
            seconds = timerFadeOutSeconds,
            maxSeconds = 120,
            onChange = onSetTimerFadeOutSeconds,
        )

        PlaybackLogCard()

        AboutCard()
    }
}

@Composable
private fun SwitchSettingCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .alpha(if (enabled) 1f else 0.5f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

@Composable
private fun SecondsSettingCard(
    title: String,
    description: String,
    seconds: Int,
    maxSeconds: Int,
    onChange: (Int) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text("${seconds}s", color = MaterialTheme.colorScheme.primary)
            }
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            var v by remember(seconds) { mutableStateOf(seconds.toFloat()) }
            Slider(
                value = v,
                onValueChange = { v = it },
                onValueChangeFinished = { onChange(v.roundToInt()) },
                valueRange = 0f..maxSeconds.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                )
            )
        }
    }
}

// ---------- Expanded now-playing ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpandedPlayer(
    state: PlaybackState,
    appVolume: Float,
    hapticsEnabled: Boolean,
    onSetAppVolume: (Float) -> Unit,
    onSetLayerVolume: (Int, Float) -> Unit,
    onSaveSceneLevels: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onOpenTimer: () -> Unit,
    onClose: () -> Unit,
    lastSessionName: String?,
    dragModifier: Modifier,
    soundSettings: Map<String, SoundSettings>,
    onSetSoundSettings: (String, SoundSettings) -> Unit,
    focusedSound: SoundSource?,
    focusedScene: Scene?,
    onUpdateSceneDefaults: (Scene) -> Unit,
) {
    val title = when {
        state.sceneSession != null -> state.sceneSession.scene.name
        state.current != null -> state.current.displayName
        else -> lastSessionName.orEmpty()
    }
    val hasPlayback = state.current != null || state.sceneSession != null
    val subtitle = when {
        hasPlayback && !state.isPlaying && state.pausedReason != null -> "Paused · ${state.pausedReason}"
        state.sceneSession != null -> "${state.sceneSession.scene.layers.size} layers"
        state.playlistSession != null ->
            "${state.playlistSession.playlist.name} · ${state.playlistSession.currentIndex + 1} of ${state.playlistSession.playlist.entries.size}"
        focusedScene != null -> "${focusedScene.layers.size} layers"
        else -> null
    }

    // System back / edge-swipe-back: collapse the expanded view instead of minimizing app.
    BackHandler { onClose() }

    Scaffold(
        containerColor = Color.Black,
        // Drawer lives below the outer Scaffold's status-bar area, so don't
        // re-apply the window insets here — otherwise the TopAppBar is pushed
        // down by the inset height and a visible gap appears above it.
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                TopAppBar(
                    modifier = dragModifier,
                    title = { Text("Now playing", fontWeight = FontWeight.Light) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "Collapse",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    },
                    windowInsets = WindowInsets(0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    )
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(pad),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Live layer sliders for scenes; no track-position bar for single sounds
                // (it would jump around with Continuous random-seek and look broken).
                if (state.sceneSession != null) {
                    LayerSliderBank(
                        layers = state.sceneSession.scene.layers,
                        growSliders = true,
                        modifier = Modifier.weight(1f, fill = false),
                        editable = false,
                        currentVolumes = state.sceneSession.currentVolumes,
                        onVolumeChange = onSetLayerVolume,
                    )
                    TextButton(onClick = onSaveSceneLevels) { Text("Save current levels as default") }
                } else if (focusedScene != null) {
                    // Scene is focused but not playing — sliders edit the saved
                    // defaults directly. The Save button is shown for visual
                    // parity with the playing state; clicking it is a no-op
                    // since the defaults are already updated as you drag.
                    LayerSliderBank(
                        layers = focusedScene.layers,
                        growSliders = true,
                        modifier = Modifier.weight(1f, fill = false),
                        editable = false,
                        currentVolumes = focusedScene.layers.map { it.defaultVolume },
                        onVolumeChange = { idx, v ->
                            val updatedLayers = focusedScene.layers.toMutableList().also { ls ->
                                if (idx in ls.indices) ls[idx] = ls[idx].copy(defaultVolume = v)
                            }
                            onUpdateSceneDefaults(focusedScene.copy(layers = updatedLayers))
                        },
                    )
                    TextButton(onClick = onSaveSceneLevels) { Text("Save current levels as default") }
                } else if (focusedSound != null) {
                    val current = focusedSound
                    val settings = soundSettings[current.id] ?: SoundSettings()
                    val intermittent = settings.mode == SoundSettings.Mode.INTERMITTENT
                    var gapDialogOpen by remember(current.id) { mutableStateOf(false) }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (intermittent) "Intermittent" else "Continuous",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    if (intermittent)
                                        "Plays in bursts with a silent gap between"
                                    else "Plays as a continuous loop",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            ModeChip(
                                settings = settings,
                                onClick = {
                                    if (intermittent) {
                                        gapDialogOpen = true
                                    } else {
                                        onSetSoundSettings(
                                            current.id,
                                            settings.copy(mode = SoundSettings.Mode.INTERMITTENT),
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (gapDialogOpen) {
                        GapSliderDialog(
                            soundName = current.displayName,
                            initial = settings.minGapSec,
                            onConfirm = { newMin ->
                                onSetSoundSettings(current.id, settings.copy(minGapSec = newMin))
                                gapDialogOpen = false
                            },
                            onSwitchToContinuous = {
                                onSetSoundSettings(
                                    current.id,
                                    settings.copy(mode = SoundSettings.Mode.CONTINUOUS),
                                )
                                gapDialogOpen = false
                            },
                            onDismiss = { gapDialogOpen = false },
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 2.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Volume
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = appVolume,
                            onValueChange = onSetAppVolume,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            "${(appVolume * 100).roundToInt()}%",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    // Controls
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(onClick = onOpenTimer) {
                            Icon(
                                Icons.Default.Bedtime,
                                contentDescription = "Sleep timer",
                                tint = if (state.timerEndsAt != null)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        CircularPlayButton(
                            isPlaying = state.isPlaying,
                            hapticsEnabled = hapticsEnabled,
                            onClick = if (state.isPlaying) onPause else onResume,
                            onLongClick = if (state.isPlaying) onStop else onRestart,
                            size = 72.dp,
                            iconSize = 40.dp,
                        )
                        Spacer(Modifier.weight(1f))
                        // Balance the leading timer icon so the play button stays
                        // centered in the row.
                        Spacer(Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun formatMinutes(m: Int): String {
    val h = m / 60
    val mm = m % 60
    return if (h > 0) "${h}h ${mm}m" else "${mm}m"
}

private fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
