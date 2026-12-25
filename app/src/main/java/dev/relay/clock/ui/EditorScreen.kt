package dev.relay.clock.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.*
import dev.relay.clock.ring.Sounds
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@Composable
fun EditorScreen(initial: Alarm, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exists = appState().alarms.any { it.id == initial.id }
    var a by remember { mutableStateOf(initial) }
    var picking by remember { mutableIntStateOf(0) } // 1 = start, 2 = end
    var more by remember { mutableStateOf(false) }
    var pickDates by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val zone = ZoneId.systemDefault()
    val now = wallClock()
    val armed = remember(a, now) { Schedule.arm(a, now, zone) }
    val next = remember(armed, now) { Schedule.next(armed, now, zone) }

    Scaffold(bottomBar = {
        Row(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClose, Modifier.size(width = 72.dp, height = 42.dp)) { Icon(Icons.Default.Close, "Cancel") }
            Text(
                if (next == null) "" else "Rings in ${Format.until(next - now)}, ${Format.dayOf(next)}", Modifier.weight(1f).padding(horizontal = 8.dp),
                color = c.primary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
            FilledIconButton({ Clock.save(ctx, a); onClose() }, Modifier.size(width = 72.dp, height = 42.dp)) { Icon(Icons.Default.Check, "Save") }
        }
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Choice(listOf("One alarm", "Series"), if (a.series) 1 else 0) {
                a = a.copy(series = it == 1)
                if (it == 1 && a.start == 420 && a.end == 480) a = a.copy(start = 300) // untouched defaults: suggest 5 to 8
            }
            Card {
                if (!a.series) Text(
                    Format.minutes(ctx, a.start), fontSize = 60.sp, lineHeight = 72.sp, style = Digits,
                    modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Change time") { picking = 1 }.padding(horizontal = 16.dp),
                ) else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Block(Modifier.weight(1f)) { TimePart("From", Format.minutes(ctx, a.start), Modifier.weight(1f)) { picking = 1 } }
                        Block(Modifier.weight(1.3f)) {
                            if (a.byCount) CountPart(a, Modifier.weight(1f)) { a = it }
                            else TimePart("Until", Format.minutes(ctx, a.end), Modifier.weight(1f)) { picking = 2 }
                            VerticalDivider(color = c.outlineVariant)
                            // Shows what a tap changes to: a number of rings, or an end time.
                            Box(Modifier.width(40.dp).fillMaxHeight().clickable(role = Role.Button) { a = a.copy(byCount = !a.byCount) }, Alignment.Center) {
                                Icon(
                                    if (a.byCount) Icons.Outlined.Schedule else Icons.Outlined.Tag,
                                    if (a.byCount) "End at a time instead" else "End after a number of rings instead", Modifier.size(22.dp), tint = c.primary,
                                )
                            }
                        }
                    }
                }
                if (a.series) {
                    val run = next?.let { Schedule.runContaining(armed, it, zone) }.orEmpty()
                    if (run.isNotEmpty()) RingTimes(run, a.byCount, Modifier.padding(top = 14.dp))
                }
            }
            AnimatedVisibility(a.series) { Card { GapOptions(a) { a = it } } }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (a.dates.isEmpty() && a.days.isEmpty()) "Rings once" else Format.repeat(a), Modifier.weight(1f))
                    FilledTonalButton({ pickDates = true }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
                        Text("Dates", Modifier.padding(start = 8.dp))
                    }
                }
                val locale = LocalConfiguration.current.locales[0]
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    // Same first day of the week as the calendar.
                    List(7) { WeekFields.of(locale).firstDayOfWeek.plus(it.toLong()) }.forEach { d ->
                        val on = d in a.days
                        Surface(
                            Modifier.size(38.dp).clip(CircleShape).toggleable(on, role = Role.Checkbox) { a = a.copy(dates = emptySet(), days = if (on) a.days - d else a.days + d) },
                            shape = CircleShape, color = if (on) c.primary else c.surfaceContainerHighest, contentColor = if (on) c.onPrimary else c.onSurface,
                        ) { Box(contentAlignment = Alignment.Center) { Text(d.getDisplayName(TextStyle.NARROW, locale)) } }
                    }
                }
            }
            OutlinedTextField(
                a.label, { a = a.copy(label = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text("Label") },
                singleLine = true, shape = RoundedCornerShape(20.dp),
            )
            Card("Sound") { SoundOptions(a) { a = it } }
            Card {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (more) "Hide" else "Show") { more = !more }.heightIn(min = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("More settings", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ExpandMore, null, Modifier.rotate(animateFloatAsState(if (more) 180f else 0f, label = "more").value), tint = c.onSurfaceVariant)
                }
                if (more) RingOptions(a) { a = it }
            }
            AnimatedVisibility(a.dates.isEmpty() && a.days.isEmpty()) { Card { Toggle("Delete after it rings", a.temporary) { a = a.copy(temporary = it) } } }
            if (exists) TextButton({ Clock.delete(ctx, setOf(a.id)); onClose() }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Delete alarm", color = c.error)
            }
        }
    }
    if (picking > 0) TimeDialog(if (picking == 1) a.start else a.end, { picking = 0 }) {
        a = if (picking == 1) a.copy(start = it) else a.copy(end = it)
        picking = 0
    }
    if (pickDates) DatesDialog(a.dates, { pickDates = false }) {
        a = a.copy(dates = it, days = if (it.isEmpty()) a.days else emptySet())
        pickDates = false
    }
}

@Composable
fun GapOptions(a: Alarm, set: (Alarm) -> Unit) {
    val random = a.gapMin != a.gapMax
    Choice(listOf("Fixed gap", "Random gap"), if (random) 1 else 0) {
        if (it == 0) set(a.copy(gapMin = a.gapMax)) else if (!random) set(a.copy(gapMin = 10, gapMax = 15))
    }
    Spacer(Modifier.height(8.dp))
    if (random) {
        // Each one pushes the other, so the longest always stays above the shortest.
        NumberRow("Shortest gap", a.gapMin, Schedule.MIN_GAP..59, { "$it min" }) { set(a.copy(gapMin = it, gapMax = maxOf(a.gapMax, it + 1))) }
        NumberRow("Longest gap", a.gapMax, Schedule.MIN_GAP + 1..60, { "$it min" }) { set(a.copy(gapMax = it, gapMin = minOf(a.gapMin, it - 1))) }
    } else NumberRow("Ring every", a.gapMin, Schedule.MIN_GAP..60, { "$it min" }) { set(a.copy(gapMin = it, gapMax = it)) }
}

/** A series ends one way or the other, never both. */
@Composable
fun EndChoice(a: Alarm, set: (Alarm) -> Unit) =
    Choice(listOf("Until a time", "Number of rings"), if (a.byCount) 1 else 0) { set(a.copy(byCount = it == 1)) }

@Composable
fun CountRow(a: Alarm, set: (Alarm) -> Unit) = NumberRow("Rings", a.maxRings, 2..60) { set(a.copy(maxRings = it)) }

@Composable
private fun CountPart(a: Alarm, modifier: Modifier, set: (Alarm) -> Unit) = Row(modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("Rings", Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    NumberWheel("Rings", a.maxRings, 2..60, Modifier.width(60.dp)) { set(a.copy(maxRings = it)) }
}

@Composable
fun RingOptions(a: Alarm, set: (Alarm) -> Unit) {
    Toggle("Vibrate", a.vibrate) { set(a.copy(vibrate = it)) }
    Toggle("Get louder slowly", a.fadeIn) { set(a.copy(fadeIn = it)) }
    NumberRow("Snooze", a.snoozeMin, 0..30, { if (it == 0) "Off" else "$it min" }) { set(a.copy(snoozeMin = it)) }
    NumberRow("Stop ringing after", a.ringMin, 1..20, { "$it min" }) { set(a.copy(ringMin = it)) }
}

@Composable
fun SoundOptions(a: Alarm, set: (Alarm) -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            set(a.copy(sound = SoundMode.CHOSEN, soundUri = uri?.toString()))
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            set(a.copy(sound = SoundMode.CHOSEN, soundUri = uri.toString()))
        }
    }
    val name = remember(a.soundUri) { Sounds.name(ctx, a.soundUri) }
    listOf(
        SoundMode.CHOSEN to name, SoundMode.PHONE_RINGTONE to "My call ringtone",
        SoundMode.RANDOM_ALARM to "Random alarm tone", SoundMode.RANDOM_RINGTONE to "Random call ringtone",
        SoundMode.RANDOM_ANY to "Random from my library",
    ).forEach { (mode, text) ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(a.sound == mode, role = Role.RadioButton) { set(a.copy(sound = mode)) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(a.sound == mode, null)
            Text(text, Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        FilledTonalButton({
            picker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.soundUri?.let(Uri::parse)))
        }) { Text("Choose tone") }
        FilledTonalButton({ file.launch(arrayOf("audio/*")) }) { Text("Choose song") }
    }
}

@Composable
private fun Block(modifier: Modifier, content: @Composable RowScope.() -> Unit) = Surface(
    modifier.height(72.dp), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
) { Row(verticalAlignment = Alignment.CenterVertically, content = content) }

@Composable
private fun TimePart(title: String, time: String, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.fillMaxHeight().clickable(onClickLabel = "Change time", onClick = onClick).padding(start = 12.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, fontSize = 22.sp, lineHeight = 28.sp, maxLines = 1, style = Digits)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismiss, confirmButton = { TextButton({ onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }, text = { TimePicker(state) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Choice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    options.forEachIndexed { i, text ->
        SegmentedButton(selected == i, { onSelect(i) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(text) }
    }
}
