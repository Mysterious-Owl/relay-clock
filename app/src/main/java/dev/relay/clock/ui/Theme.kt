package dev.relay.clock.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.relay.clock.R
import dev.relay.clock.core.Look
import dev.relay.clock.core.State
import dev.relay.clock.core.Store
import kotlinx.coroutines.delay

/** The colours of VS Code's "Dark 2026" theme. */
private val Dark = darkColorScheme(
    primary = Color(0xFF48A0C7), onPrimary = Color(0xFF07161D), primaryContainer = Color(0xFF1F4556), onPrimaryContainer = Color(0xFFD3ECF7),
    secondaryContainer = Color(0xFF213A46), onSecondaryContainer = Color(0xFFD3ECF7), tertiaryContainer = Color(0xFF213A46), onTertiaryContainer = Color(0xFFD3ECF7),
    background = Color(0xFF121314), onBackground = Color(0xFFEDEDED), surface = Color(0xFF121314), onSurface = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF9A9B9C), surfaceContainerLow = Color(0xFF191A1B), surfaceContainer = Color(0xFF191A1B),
    surfaceContainerHigh = Color(0xFF202122), surfaceContainerHighest = Color(0xFF2C2D2E), surfaceVariant = Color(0xFF2C2D2E),
    outline = Color(0xFF6A6B6C), outlineVariant = Color(0xFF333536), error = Color(0xFFF48771), onError = Color(0xFF2B0B04),
)
private val Light = lightColorScheme(
    primary = Color(0xFFC24A12), onPrimary = Color.White, primaryContainer = Color(0xFFFFDCC7), onPrimaryContainer = Color(0xFF4A1B00),
    secondaryContainer = Color(0xFFFFE3D3), onSecondaryContainer = Color(0xFF4A1B00), tertiaryContainer = Color(0xFFFFE3D3), onTertiaryContainer = Color(0xFF4A1B00),
    background = Color(0xFFF3F4F7), onBackground = Color(0xFF1B1D24), surface = Color(0xFFF3F4F7), onSurface = Color(0xFF1B1D24),
    onSurfaceVariant = Color(0xFF626672), surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFFAFAFC), surfaceContainerHighest = Color(0xFFE5E7EE), surfaceVariant = Color(0xFFE5E7EE),
    outline = Color(0xFF8A8F9C), outlineVariant = Color(0xFFDADDE5),
)

/** One file holds every weight. */
@OptIn(ExperimentalTextApi::class)
val Figtree = FontFamily(listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
    Font(R.font.figtree, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
})

private val Type = Typography().run {
    fun TextStyle.fig(weight: FontWeight? = fontWeight) = copy(fontFamily = Figtree, letterSpacing = 0.sp, fontWeight = weight)
    copy(
        displayLarge = displayLarge.fig(), displayMedium = displayMedium.fig(), displaySmall = displaySmall.fig(),
        headlineLarge = headlineLarge.fig(), headlineMedium = headlineMedium.fig(), headlineSmall = headlineSmall.fig(),
        titleLarge = titleLarge.fig(), titleMedium = titleMedium.fig(FontWeight.SemiBold), titleSmall = titleSmall.fig(FontWeight.SemiBold),
        bodyLarge = bodyLarge.fig(), bodyMedium = bodyMedium.fig(), bodySmall = bodySmall.fig(),
        labelLarge = labelLarge.fig(FontWeight.SemiBold), labelMedium = labelMedium.fig(FontWeight.SemiBold), labelSmall = labelSmall.fig(FontWeight.SemiBold),
    )
}

/** Clock digits: light weight. */
val Digits = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Light, letterSpacing = (-0.5).sp)

/** For digits that run or slide: fixed width, so they do not jitter. */
val Ticking = Digits.copy(fontFeatureSettings = "tnum")

@Composable
fun AppTheme(dark: Boolean = darkChosen(), wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme(
        colorScheme = when {
            wallpaper && dark -> dynamicDarkColorScheme(ctx)
            wallpaper -> dynamicLightColorScheme(ctx)
            dark -> Dark
            else -> Light
        }, typography = Type, content = content,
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
