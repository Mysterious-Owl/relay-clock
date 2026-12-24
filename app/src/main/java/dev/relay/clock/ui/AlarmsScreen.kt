package dev.relay.clock.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = tabBarSpace()),
        ) {
            item {
                Row(Modifier.padding(bottom = 12.dp).alpha(if (selected.isEmpty()) 1f else 0f), verticalAlignment = Alignment.CenterVertically) {
                    Title(s, next, now, zone, Modifier.weight(1f))
                    IconButton(onNew) { Icon(Icons.Default.Add, "Add alarm") }
                    IconButton(onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                }
            }
            item { SetupCard() }
            items(s.alarms, key = { it.id }) { a ->
                val toggle = { picked = if (a.id in picked) picked - a.id else picked + a.id }
                AlarmCard(a, s, now, zone, a.id in selected, selected.isNotEmpty(), { if (selected.isEmpty()) onEdit(a) else toggle() }, toggle, Modifier.animateItem())
            }
        }
        if (selected.isNotEmpty()) SelectionBar(
            selected.size, s.alarms.size, { picked = s.alarms.map { it.id }.toSet() }, { picked = emptySet() },
            { Clock.delete(ctx, selected); picked = emptySet() },
        ) {
            Plain("On") { Clock.setEnabled(ctx, selected, true); picked = emptySet() }
            Plain("Off") { Clock.setEnabled(ctx, selected, false); picked = emptySet() }
        }
    }
}

/**
 * Time to the next ring. Tapping it switches alarms off in two steps, each confirmed by another tap:
 * first for the day, then altogether.
 */
@Composable
private fun Title(s: State, next: Long?, now: Long, zone: ZoneId, modifier: Modifier) {
    val ctx = LocalContext.current
    var confirmBy by remember { mutableLongStateOf(0) }
    var toast by remember { mutableStateOf<Toast?>(null) }
    fun say(text: String, confirm: Boolean) {
        toast?.cancel()
        toast = Toast.makeText(ctx, text, Toast.LENGTH_LONG).also { it.show() }
        confirmBy = if (confirm) SystemClock.elapsedRealtime() + 5000 else 0
    }
    Text(
        if (next == null) "No alarms on" else "Rings in ${Format.until(next - now)}",
        modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Turn off all alarms") {
            val time = System.currentTimeMillis()
            val until = Schedule.dayOffEnd(time, zone)
            val span = if (Format.dayOf(until) == "today") "today" else "today and tomorrow"
            val quiet = next == null || next > until // nothing rings that soon, so only the second step is left
            val sure = SystemClock.elapsedRealtime() < confirmBy
            when {
                !s.anyOn -> say("No alarms are on", false)
                !sure && quiet -> say("Tap again to turn off all alarms until you turn them on yourself", true)
                !sure -> say("Tap again to turn off all alarms for $span", true)
                quiet -> { Clock.allOff(ctx); say("All alarms are off until you turn them on", false) }
                else -> {
                    Clock.restAll(ctx, until)
                    val more = Store.get(ctx).anyOn
                    say("Alarms are off for $span" + if (more) ". Tap again to turn them all off." else "", more)
                }
            }
        }.padding(8.dp), fontSize = 28.sp, lineHeight = 36.sp, style = Digits,
    )
}

@Composable
private fun AlarmCard(
    a: Alarm, s: State, now: Long, zone: ZoneId, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val ctx = LocalContext.current
    val next = remember(a, now) { Schedule.next(a, now, zone) }
    val on = a.enabled && !s.paused
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val run = remember(a, next) { next?.let { Schedule.runContaining(a, it, zone) } }
    val offsets = run?.map { ((it - run.first()) / 60_000).toInt() } ?: Schedule.offsets(a, a.onceDay)
    val left = if (run != null && next != null) run.count { it >= next } else offsets.size
    val snooze = s.snoozes[a.id]
    val repeats = a.days.isNotEmpty() || a.dates.isNotEmpty()
    // A one-time alarm has its switch, so it needs no skipping. For the rest it only matters for the next day or so.
    val skips = @Composable {
        if (on && repeats && !selecting && next != null) {
            if (a.skipUntil > now) RoundAction(Icons.AutoMirrored.Filled.Undo, "Undo skip") { Clock.undoSkip(ctx, a.id) }
            if (next - now < 24 * 3_600_000L) {
                RoundAction(Icons.Default.SkipNext, "Skip ${Format.time(ctx, next)}") { Clock.skipNext(ctx, a.id) }
                if (a.series) RoundAction(Icons.Outlined.EventBusy, "Skip all rings ${Format.dayOf(next)}") { Clock.stopRest(ctx, a.id, next) }
            }
        }
    }
    SelectableCard(selected, onClick, onLongClick, modifier, padding = if (a.series) 10.dp else 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).alpha(animateFloatAsState(if (on) 1f else 0.5f, label = "on").value)) {
                Text(Format.times(ctx, a), fontSize = if (a.series) 25.sp else 36.sp, lineHeight = if (a.series) 30.sp else 40.sp, maxLines = 1, style = Digits)
                val rings = if (!a.series) "" else (if (left < offsets.size) "$left of ${offsets.size} left" else Format.count(offsets.size, "ring")) + ", " + Format.gap(a).removePrefix("every ")
                Text(
                    listOf(a.label, Format.repeat(a), rings, if (a.temporary) "then deleted" else "").filter(String::isNotBlank).joinToString(", "),
                    color = dim, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!a.series) skips()
            if (selecting) Checkbox(selected, null) else Switch(
                on, { Clock.toggle(ctx, a.id) }, Modifier.semantics { contentDescription = "Alarm ${Format.times(ctx, a)}" },
            )
        }
        if (a.series) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RingStrip(a, offsets, if (on) offsets.size - left else 0, on, Modifier.weight(1f).padding(end = 6.dp).height(16.dp))
            skips()
        }
        if (snooze != null && !selecting) Row(Modifier.padding(top = 6.dp)) {
            Pill("Snoozed to ${Format.time(ctx, snooze)}. Cancel", "Cancel snooze") { Clock.cancelSnooze(ctx, a.id) }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, meaning: String, onClick: () -> Unit) = Box(
    Modifier.size(width = 42.dp, height = 34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(icon, meaning, Modifier.size(20.dp)) }

/** A small button. Material's own are 48 dp high with their margins, too tall for a card row. */
@Composable
private fun Pill(text: String, meaning: String, onClick: () -> Unit) = Box(
    Modifier.height(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp).semantics { contentDescription = meaning },
    contentAlignment = Alignment.Center,
) { Text(text, maxLines = 1, style = MaterialTheme.typography.labelMedium) }

/** The series drawn to scale: one mark per ring between the start and end times. */
@Composable
fun RingStrip(a: Alarm, offsets: List<Int>, passed: Int, active: Boolean, modifier: Modifier = Modifier.fillMaxWidth().height(22.dp)) {
    val c = MaterialTheme.colorScheme
    val span = (if (a.byCount) offsets.lastOrNull() ?: 0 else Math.floorMod(a.end - a.start, 1440)).coerceAtLeast(1)
    Canvas(modifier.semantics { contentDescription = Format.count(offsets.size, "ring") }) {
        val pad = 3.dp.toPx()
        val w = size.width - pad * 2
        val mark = minOf(4.dp.toPx(), w / offsets.size.coerceAtLeast(1) * 0.5f) // stays apart when there is little room
        drawLine(c.outlineVariant, Offset(pad, center.y), Offset(size.width - pad, center.y), 2.dp.toPx())
        offsets.forEachIndexed { i, m ->
            val x = pad + w * m / span
            val done = i < passed
            val h = size.height * if (done) 0.18f else 0.41f
            drawLine(
                if (active && !done) c.primary else c.outline, Offset(x, center.y - h), Offset(x, center.y + h),
                mark, androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}
