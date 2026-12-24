package dev.relay.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
fun AlarmsScreen(onEdit: (Alarm) -> Unit, onNew: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val s = appState()
    val now = wallClock()
    val zone = ZoneId.systemDefault()
    val next = Clock.nextRing(s, now, zone)
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val selected = picked.intersect(s.alarms.map { it.id }.toSet())
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        ) {
            item {
                Row(Modifier.padding(start = 8.dp, bottom = 12.dp).alpha(if (selected.isEmpty()) 1f else 0f)) {
                    Column(Modifier.weight(1f).padding(top = 8.dp)) {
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
                    IconButton(onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                }
            }
            item { SetupCard() }
            if (s.alarms.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("All alarms", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(!s.paused, { Clock.setPaused(ctx, !it) }, Modifier.semantics { contentDescription = "All alarms" })
                }
            }
            items(s.alarms, key = { it.id }) { a ->
                val toggle = { picked = if (a.id in picked) picked - a.id else picked + a.id }
                AlarmCard(a, s, now, zone, a.id in selected, selected.isNotEmpty(), { if (selected.isEmpty()) onEdit(a) else toggle() }, toggle, Modifier.animateItem())
            }
        }
        if (selected.isEmpty()) FloatingActionButton(
            onNew, Modifier.align(Alignment.BottomCenter).padding(20.dp).size(64.dp), shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        ) { Icon(Icons.Default.Add, "Add alarm") }
        else SelectionBar(
            selected.size, s.alarms.size, { picked = s.alarms.map { it.id }.toSet() }, { picked = emptySet() },
            { Clock.delete(ctx, selected); picked = emptySet() },
        ) {
            Plain("On") { Clock.setEnabled(ctx, selected, true); picked = emptySet() }
            Plain("Off") { Clock.setEnabled(ctx, selected, false); picked = emptySet() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmCard(
    a: Alarm, s: State, now: Long, zone: ZoneId, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val ctx = LocalContext.current
    val next = remember(a, now) { Schedule.next(a, now, zone) }
    val on = a.enabled && !s.paused
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    SelectableCard(selected, onClick, onLongClick, modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(if (on) 1f else 0.5f)) {
                Text(Format.times(ctx, a), fontSize = if (a.series) 27.sp else 40.sp, lineHeight = 46.sp, maxLines = 1, style = Digits)
                Text(listOf(a.label, Format.repeat(a), if (a.temporary) "then deleted" else "").filter(String::isNotBlank).joinToString(", "), color = dim, maxLines = 2)
            }
            if (selecting) Checkbox(selected, null) else Switch(
                a.enabled, { Clock.toggle(ctx, a.id) }, enabled = !s.paused,
                modifier = Modifier.semantics { contentDescription = "Alarm ${Format.times(ctx, a)}" },
            )
        }
        if (a.series) {
            val run = remember(a, next) { next?.let { Schedule.runContaining(a, it, zone) } }
            val offsets = run?.map { ((it - run.first()) / 60_000).toInt() } ?: Schedule.offsets(a, a.onceDay)
            val left = if (run != null && next != null) run.count { it >= next } else offsets.size
            Spacer(Modifier.height(10.dp))
            RingStrip(a, offsets, if (on) offsets.size - left else 0, on)
            Spacer(Modifier.height(6.dp))
            Text(
                if (left < offsets.size) "$left of ${offsets.size} rings left, ${Format.gap(a)}" else "${Format.count(offsets.size, "ring")}, ${Format.gap(a)}",
                style = MaterialTheme.typography.bodyMedium, color = dim,
            )
        }
        val snooze = s.snoozes[a.id]
        // Skipping only matters for the next day or so; hiding it otherwise keeps the list calm.
        val soon = next != null && next - now < 24 * 3_600_000L
        if (!s.paused && !selecting && (snooze != null || soon || a.skipUntil > now)) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (snooze != null) AssistChip({ Clock.cancelSnooze(ctx, a.id) }, { Text("Snoozed to ${Format.time(ctx, snooze)}. Cancel") }, shape = CircleShape)
            if (a.skipUntil > now && next != null) AssistChip({ Clock.undoSkip(ctx, a.id) }, { Text("Undo skip") }, shape = CircleShape)
            if (soon) {
                AssistChip({ Clock.skipNext(ctx, a.id) }, { Text("Skip ${Format.time(ctx, next)}") }, shape = CircleShape)
                if (a.series) AssistChip({ Clock.stopRest(ctx, a.id, next) }, { Text(if (Format.dayOf(next) == "today") "Skip today" else "Skip all") }, shape = CircleShape)
            }
        }
    }
}

/** The series drawn to scale: one mark per ring between the start and end times. */
@Composable
fun RingStrip(a: Alarm, offsets: List<Int>, passed: Int, active: Boolean) {
    val c = MaterialTheme.colorScheme
    val span = (if (a.byCount) offsets.lastOrNull() ?: 0 else Math.floorMod(a.end - a.start, 1440)).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(22.dp).semantics { contentDescription = Format.count(offsets.size, "ring") }) {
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
