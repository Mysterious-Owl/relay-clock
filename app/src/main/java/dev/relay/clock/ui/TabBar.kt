package dev.relay.clock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.HourglassFull
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val tabs = listOf(
    Triple("Alarm", Icons.Outlined.Alarm, Icons.Filled.Alarm), Triple("World clock", Icons.Outlined.Language, Icons.Outlined.Language),
    Triple("Stopwatch", Icons.Outlined.Timer, Icons.Filled.Timer), Triple("Timer", Icons.Outlined.HourglassEmpty, Icons.Filled.HourglassFull),
)

/** Space a screen leaves at its end, so nothing stays hidden behind the floating [TabBar]. */
@Composable
fun tabBarSpace(): Dp = 76.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** A floating pill of icons, like the one in Samsung's clock. Content scrolls behind it, and the highlight follows [position] while swiping. */
@Composable
fun TabBar(selected: Int, position: () -> Float, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val width = 62.dp
    Surface(
        modifier.navigationBarsPadding().padding(bottom = 8.dp), shape = CircleShape, color = c.surfaceContainerHigh,
        shadowElevation = 6.dp, border = BorderStroke(1.dp, c.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Box(Modifier.padding(4.dp)) {
            Box(Modifier.offset { IntOffset((width.toPx() * position()).roundToInt(), 0) }.size(width, 48.dp).background(c.secondaryContainer, CircleShape))
            Row(Modifier.selectableGroup()) {
                tabs.forEachIndexed { i, (name, icon, filled) ->
                    val on = i == selected
                    Box(Modifier.size(width, 48.dp).clip(CircleShape).selectable(on, role = Role.Tab) { onSelect(i) }, Alignment.Center) {
                        Icon(if (on) filled else icon, name, tint = if (on) c.onSecondaryContainer else c.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
