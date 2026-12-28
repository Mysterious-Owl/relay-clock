package dev.relay.clock.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
fun AlarmsScreen(onEdit: (Alarm) -> Unit, onNew: () -> Unit, onSettings: () -> Unit, askOff: Boolean, setAskOff: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val s = appState()
    val now = wallClock()
    val zone = ZoneId.systemDefault()
    val next = Clock.nextRing(s, now, zone)
    val first = if (next == null) null else s.alarms.firstOrNull { s.isOn(it) && s.nextRing(it, now, zone) == next }?.id
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val selected = picked.intersect(s.alarms.map { it.id }.toSet())
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = tabBarSpace()),
        ) {
            item {
                Row(Modifier.alpha(if (selected.isEmpty()) 1f else 0f), verticalAlignment = Alignment.CenterVertically) {
                    Title(s, next, now, zone, Modifier.weight(1f))
                    IconButton(onNew) { Icon(Icons.Default.Add, "Add alarm") }
                    IconButton(onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                }
            }
            item { SetupCard() }
            if (s.waiting.isNotEmpty()) item(key = "off") { OffCard(s, Modifier.animateItem()) }
            items(s.alarms, key = { it.id }) { a ->
                val toggle = { picked = if (a.id in picked) picked - a.id else picked + a.id }
                AlarmCard(a, s, now, zone, a.id == first, a.id in selected, selected.isNotEmpty(), { if (selected.isEmpty()) onEdit(a) else toggle() }, toggle, Modifier.animateItem())
            }
        }
        if (askOff) if (s.anyOn) OffDialog(zone) { setAskOff(false) } else LaunchedEffect(Unit) { setAskOff(false) }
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
    var all by remember { mutableStateOf(false) } // what the confirming tap does: all off, or only for the day
    var toast by remember { mutableStateOf<Toast?>(null) }
    fun say(text: String) {
        toast?.cancel()
        toast = Toast.makeText(ctx, text, Toast.LENGTH_LONG).also { it.show() }
        confirmBy = 0
    }
    fun ask(text: String, forAll: Boolean) {
        say(text)
        all = forAll
        confirmBy = SystemClock.elapsedRealtime() + 5000
    }
    Text(
        if (next != null) "Rings in ${Format.until(next - now)}" else if (s.waiting.isNotEmpty()) "Alarms are off" else "No alarms on",
        modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Turn off all alarms") {
            val until = Schedule.dayOffEnd(System.currentTimeMillis(), zone)
            val span = if (Format.dayOf(until) == "today") "today" else "today and tomorrow"
            val sure = SystemClock.elapsedRealtime() < confirmBy
            when {
                next == null -> say(if (s.waiting.isEmpty()) "No alarms are on" else "All alarms are off already")
                sure && all -> { Clock.allOff(ctx, 0); say("All alarms are off until you turn them on") }
                sure -> { Clock.allOff(ctx, until); ask("Alarms are off for $span. Tap again to turn them all off.", true) }
                // Nothing rings that soon, so only the second step is left.
                next > until -> ask("Tap again to turn off all alarms until you turn them on yourself", true)
                else -> ask("Tap again to turn off all alarms for $span", false)
            }
        }.padding(8.dp), fontSize = 28.sp, lineHeight = 36.sp, style = Digits,
    )
}

/** Shown while alarms wait. One tap brings back exactly those that were on. */
@Composable
private fun OffCard(s: State, modifier: Modifier) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val n = s.waiting.size
    val until = if (s.pausedUntil > 0) " until ${Format.dayOf(s.pausedUntil + 1)}" else ""
    Surface(modifier.fillMaxWidth(), shape = CARD, color = c.secondaryContainer, contentColor = c.onSecondaryContainer) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            // An alarm added since then rings, so "all" would be wrong.
            Text(if (s.anyOn) "${Format.count(n, "alarm")} ${if (n == 1) "is" else "are"} off$until" else "All alarms are off$until", fontSize = 18.sp, style = MaterialTheme.typography.titleMedium)
            Text(if (s.anyOn) "Alarms you switched on since then still ring" else "${Format.count(n, "alarm")} ${if (n == 1) "is" else "are"} waiting", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
            Button({ Clock.allOn(ctx) }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) { Text("Turn back on") }
        }
    }
}

@Composable
private fun OffDialog(zone: ZoneId, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val until = Schedule.dayOffEnd(System.currentTimeMillis(), zone)
    AlertDialog(
        onClose, title = { Text("Turn off all alarms") }, confirmButton = {}, dismissButton = { TextButton(onClose) { Text("Cancel") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You can bring them all back with one tap.", Modifier.padding(bottom = 8.dp))
                val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                FilledTonalButton({ onClose(); Clock.allOff(ctx, until) }, wide) { Text("Until the end of ${Format.dayOf(until)}") }
                FilledTonalButton({ onClose(); Clock.allOff(ctx, 0) }, wide) { Text("Until I turn them back on") }
            }
        },
    )
}

@Composable
private fun AlarmCard(
    a: Alarm, s: State, now: Long, zone: ZoneId, first: Boolean, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val next = remember(a, s, now) { s.nextPlanned(a, now, zone) }
    val on = s.isOn(a)
    val dim = if (first) c.onSecondaryContainer.copy(alpha = 0.8f) else c.onSurfaceVariant
    val run = remember(a, next) { next?.let { Schedule.runContaining(a, it, zone) } }
    val offsets = run?.map { ((it - run.first()) / 60_000).toInt() } ?: Schedule.offsets(a, a.onceDay)
    val left = if (run != null && next != null) run.count { it >= next } else offsets.size
    val snooze = s.snoozes[a.id]
    // Says when it rings again if a skip or "all off" holds it back until then.
    val skipped = on && a.skipUntil > now
    val whole = next != null && next == run?.first() // nothing of the coming run is skipped
    val back = if (whole && (!on || skipped)) (if (skipped) "skipped, back " else "back ") + Format.onDay(next)
        else if (a.dates.isNotEmpty() && !first && next != null) "next " + Format.onDay(next) else ""
    SelectableCard(selected, onClick, onLongClick, modifier, first) {
        if (first && next != null) Text(Format.dayOf(next).replaceFirstChar(Char::uppercase), color = c.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val size = if (first) 38.sp else 34.sp
            Text(
                Format.times(ctx, a), Modifier.weight(1f).alpha(animateFloatAsState(if (on) 1f else 0.6f, label = "on").value), lineHeight = 46.sp, maxLines = 1, style = Digits,
                autoSize = TextAutoSize.StepBased(18.sp, size),
            )
            if (selecting) Checkbox(selected, null) else Switch(
                on, { Clock.toggle(ctx, a.id) }, Modifier.semantics { contentDescription = "Alarm ${Format.times(ctx, a)}" }, colors = switchColors(),
            )
        }
        val rings = if (!a.series) "" else if (left < offsets.size) "$left of ${offsets.size} rings left" else Format.count(offsets.size, "ring")
        val gap = if (first && a.series) Format.gap(a).removePrefix("every ") + " apart" else ""
        Text(
            listOf(a.label, Format.repeat(a), back, rings, gap, if (a.temporary) "then deleted" else "").filter(String::isNotBlank).joinToString(", "),
            color = dim, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
        )
        if (a.series && on) RingStrip(a, offsets, offsets.size - left, first, Modifier.fillMaxWidth().padding(top = 10.dp).height(24.dp))
        // Only what leaves a ring to come: for the very last one there is the switch.
        fun leaves(end: Long?) = end != null && Schedule.next(a, end, zone) != null
        val (one, day) = remember(a, next, on, skipped) { if (!on || skipped && whole) false to false else (a.series && left > 1 && leaves(next)) to leaves(run?.last()) }
        if (!selecting && (one || day || skipped || snooze != null)) FlowRow(
            Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (snooze != null) Pill("Snoozed to ${Format.time(ctx, snooze)}. Cancel", first) { Clock.cancelSnooze(ctx, a.id) }
            if (one) Pill("Skip ${Format.short(ctx, next!!)}", first) { Clock.skipNext(ctx, a.id) }
            if (day) Pill("Skip ${Format.dayOf(next!!)}", first) { Clock.stopRest(ctx, a.id, next) }
            if (skipped) Pill("Undo", first) { Clock.undoSkip(ctx, a.id) }
        }
    }
}

/** A small button. Material's own are 48 dp high with their margins, too tall for a card row. */
@Composable
private fun Pill(text: String, onTint: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (onTint) c.background.copy(alpha = 0.7f) else c.surfaceContainerHighest)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, maxLines = 1, color = c.onSurface, style = MaterialTheme.typography.labelLarge) }
}

/** The series drawn to scale: one mark per ring between the start and end times. The coming ring stands out on the [first] alarm. */
@Composable
private fun RingStrip(a: Alarm, offsets: List<Int>, passed: Int, first: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val span = (if (a.byCount) offsets.lastOrNull() ?: 0 else Math.floorMod(a.end - a.start, 1440)).coerceAtLeast(1)
    Strip(offsets.map { it.toFloat() / span }, passed, c.primary, c.outline, c.onSurface.copy(alpha = 0.17f), modifier, if (first) passed else -1, c.onSurface)
}
