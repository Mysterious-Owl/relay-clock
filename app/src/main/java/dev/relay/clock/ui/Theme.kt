package dev.relay.clock.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.relay.clock.core.Look
import dev.relay.clock.core.State
import dev.relay.clock.core.Store
import kotlinx.coroutines.delay

private val Dark = darkColorScheme(
    primary = Color(0xFFFF9A5C), onPrimary = Color(0xFF2B1000), primaryContainer = Color(0xFF4A2712), onPrimaryContainer = Color(0xFFFFDCC7),
    secondaryContainer = Color(0xFF3A2A22), onSecondaryContainer = Color(0xFFFFDCC7),
    background = Color(0xFF0C0E13), onBackground = Color(0xFFF1F2F6), surface = Color(0xFF0C0E13), onSurface = Color(0xFFF1F2F6),
    onSurfaceVariant = Color(0xFF9CA2B0), surfaceContainerLow = Color(0xFF12151C), surfaceContainer = Color(0xFF161A23),
    surfaceContainerHigh = Color(0xFF1D222D), surfaceContainerHighest = Color(0xFF262C39), surfaceVariant = Color(0xFF262C39),
    outline = Color(0xFF5A6172), outlineVariant = Color(0xFF2B313E),
)
private val Light = lightColorScheme(
    primary = Color(0xFFC24A12), onPrimary = Color.White, primaryContainer = Color(0xFFFFDCC7), onPrimaryContainer = Color(0xFF4A1B00),
    secondaryContainer = Color(0xFFFFE3D3), onSecondaryContainer = Color(0xFF4A1B00),
    background = Color(0xFFF3F4F7), onBackground = Color(0xFF1B1D24), surface = Color(0xFFF3F4F7), onSurface = Color(0xFF1B1D24),
    onSurfaceVariant = Color(0xFF626672), surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFFAFAFC), surfaceContainerHighest = Color(0xFFE5E7EE), surfaceVariant = Color(0xFFE5E7EE),
    outline = Color(0xFF8A8F9C), outlineVariant = Color(0xFFDADDE5),
)

/** Clock digits: light weight, fixed width so they do not jitter. */
val Digits = TextStyle(fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", letterSpacing = (-0.5).sp)

@Composable
fun AppTheme(dark: Boolean = darkChosen(), wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme(
        colorScheme = when {
            wallpaper && dark -> dynamicDarkColorScheme(ctx)
            wallpaper -> dynamicLightColorScheme(ctx)
            dark -> Dark
            else -> Light
        }, content = content,
    )
}

@Composable
fun darkChosen(): Boolean = when (appState().settings.look) {
    Look.SYSTEM -> isSystemInDarkTheme()
    Look.LIGHT -> false
    Look.DARK -> true
}

@Composable
fun appState(): State = Store.flow(LocalContext.current).collectAsState().value

/** Re-reads [read] every [everyMs], and only while the screen is visible. */
@Composable
fun ticking(everyMs: Long, enabled: Boolean = true, read: () -> Long): Long {
    val life = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(read)
    var value by remember { mutableLongStateOf(read()) }
    LaunchedEffect(life, everyMs, enabled) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                value = latest()
                delay(everyMs - latest() % everyMs)
            } while (enabled)
        }
    }
    return value
}

/** Wakes on the minute: every clock in the app shows minutes, so ticking faster only burns power. */
@Composable
fun wallClock(everyMs: Long = 60_000) = ticking(everyMs) { System.currentTimeMillis() }
