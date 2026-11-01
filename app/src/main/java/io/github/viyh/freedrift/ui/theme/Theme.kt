package io.github.viyh.freedrift.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Every role is set so no component falls back to Material's purple baseline palette
// (slider tracks, dialogs, menus and switches read the container and outline roles).
private val BlackDark = darkColorScheme(
    primary = Color(0xFF7FB3D5),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1F3445),
    onPrimaryContainer = Color(0xFFCFE3F2),
    inversePrimary = Color(0xFF3A6F92),
    secondary = Color(0xFF566573),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF26323D),
    onSecondaryContainer = Color(0xFFD3E2EE),
    tertiary = Color(0xFFA3B8CC),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF2A3644),
    onTertiaryContainer = Color(0xFFD6E3F0),
    background = Color.Black,
    onBackground = Color(0xFFE8E8E8),
    surface = Color(0xFF181818),
    onSurface = Color(0xFFE8E8E8),
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFB0B0B0),
    inverseSurface = Color(0xFFE8E8E8),
    inverseOnSurface = Color(0xFF1A1A1A),
    outline = Color(0xFF8B9096),
    outlineVariant = Color(0xFF383C40),
    surfaceDim = Color(0xFF121212),
    surfaceBright = Color(0xFF333333),
    surfaceContainerLowest = Color(0xFF0C0C0C),
    surfaceContainerLow = Color(0xFF141414),
    surfaceContainer = Color(0xFF1C1C1C),
    surfaceContainerHigh = Color(0xFF232323),
    surfaceContainerHighest = Color(0xFF2C2C2C),
)

@Composable
fun FreeDriftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = BlackDark,
        content = content,
    )
}
