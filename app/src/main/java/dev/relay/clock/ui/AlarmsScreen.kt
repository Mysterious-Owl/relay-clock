package dev.relay.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.*
import dev.relay.clock.core.State
import java.time.ZoneId

@Composable
fun AlarmsScreen(onEdit: (Alarm) -> Unit, onNew: () -> Unit) {
    val ctx = LocalContext.current
    val s = appState()
    val now = wallClock()
    val zone = ZoneId.systemDefault()
    val next = Clock.nextRing(s, now, zone)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 104.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp)) {
                    Text(
                        when {
                            s.paused -> "Alarms are off"
                            next == null -> "No alarms on"
                            else -> "Rings in ${Format.until(next - now)}"
                        }, fontSize = 34.sp, lineHeight = 40.sp, style = Digits,
                    )
                    Text(
                        when {
                            s.paused -> "Nothing will ring until you turn them back on."
                            next == null -> "Turn one on, or add a new one."
                            else -> "${Format.time(ctx, next)} ${Format.dayOf(next)}"
                        }, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { SetupCard() }
            if (s.alarms.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("All alarms", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(!s.paused, { Clock.setPaused(ctx, !it) }, Modifier.semantics { contentDescription = "All alarms" })
                }
            }
            items(s.alarms, key = { it.id }) { AlarmCard(it, s, now, zone) { onEdit(it) } }
            item { AddWidgetButton() }
        }
        FloatingActionButton(
            onNew, Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        ) { Icon(Icons.Default.Add, "Add alarm") }
    }
}

@Composable
private fun AlarmCard(a: Alarm, s: State, now: Long, zone: ZoneId, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val next = remember(a, now / 1000) { Schedule.next(a, now, zone) }
    val on = a.enabled && !s.paused
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).alpha(if (on) 1f else 0.5f)) {
                    if (a.label.isNotBlank()) Text(a.label, style = MaterialTheme.typography.labelLarge)
                    Text(Format.times(ctx, a), fontSize = if (a.series) 26.sp else 38.sp, lineHeight = 44.sp, maxLines = 1, style = Digits)
                    Text(Format.days(a.days), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    a.enabled, { Clock.toggle(ctx, a.id) }, enabled = !s.paused,
                    modifier = Modifier.semantics { contentDescription = "Alarm ${Format.times(ctx, a)}" },
                )
            }
            if (a.series) {
                val run = remember(a, next) { next?.let { Schedule.runContaining(a, it, zone) } }
                Spacer(Modifier.height(14.dp))
                val offsets = run?.map { ((it - run.first()) / 60_000).toInt() } ?: Schedule.offsets(a, a.onceDay)
                RingStrip(a, offsets, if (on && run != null && next != null) run.count { it < next } else 0, on)
                Spacer(Modifier.height(8.dp))
                val left = if (run != null && next != null) run.count { it >= next } else offsets.size
                Text(
                    if (left < offsets.size) "$left of ${offsets.size} rings left, ${Format.gap(a)}" else "${offsets.size} rings, ${Format.gap(a)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val snooze = s.snoozes[a.id]
            if (!s.paused && (snooze != null || next != null)) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (snooze != null) AssistChip({ Clock.cancelSnooze(ctx, a.id) }, { Text("Snoozed to ${Format.time(ctx, snooze)}. Cancel") })
                if (next != null) {
                    if (a.skipUntil > now) AssistChip({ Clock.undoSkip(ctx, a.id) }, { Text("Undo skip") })
                    AssistChip({ Clock.skipNext(ctx, a.id) }, { Text("Skip ${Format.time(ctx, next)}") })
                    // Offered on the day of the run, or once it has started.
                    if (a.series && next - now < 12 * 3_600_000L) AssistChip({ Clock.stopRest(ctx, a.id, next) }, { Text("Skip all") })
                }
            }
        }
    }
}

/** The series drawn to scale: one mark per ring between the start and end times. */
@Composable
fun RingStrip(a: Alarm, offsets: List<Int>, passed: Int, active: Boolean) {
    val c = MaterialTheme.colorScheme
    val span = Math.floorMod(a.end - a.start, 1440).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(22.dp).semantics { contentDescription = "${offsets.size} rings" }) {
        val pad = 3.dp.toPx()
        val w = size.width - pad * 2
        drawLine(c.outlineVariant, Offset(pad, center.y), Offset(size.width - pad, center.y), 2.dp.toPx())
        offsets.forEachIndexed { i, m ->
            val x = pad + w * m / span
            val done = i < passed
            val h = if (done) 4.dp.toPx() else 9.dp.toPx()
            drawLine(
                if (active && !done) c.primary else c.outline, Offset(x, center.y - h), Offset(x, center.y + h),
                4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}
