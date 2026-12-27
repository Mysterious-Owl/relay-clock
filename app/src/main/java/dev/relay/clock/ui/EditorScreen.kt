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
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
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
        Row(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GreyButton(onClose, Modifier.heightIn(min = 52.dp)) { Text("Cancel", Modifier.padding(horizontal = 6.dp)) }
            Button({ Clock.save(ctx, a); onClose() }, Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(if (next == null) "Save" else "Save, rings in ${Format.until(next - now)}", textAlign = TextAlign.Center)
            }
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
                        Tile("From", Modifier.weight(1f)) { TileTime(Format.minutes(ctx, a.start)) { picking = 1 } }
                        Tile(if (a.byCount) "Rings" else "Until", Modifier.weight(1f), {
                            // Shows what a tap changes to: a number of rings, or an end time.
                            IconButton({ a = a.copy(byCount = !a.byCount) }) {
                                Icon(
                                    if (a.byCount) Icons.Outlined.Schedule else Icons.Outlined.Tag,
                                    if (a.byCount) "End at a time instead" else "End after a number of rings instead", Modifier.size(20.dp), tint = c.primary,
                                )
                            }
                        }) {
                            if (a.byCount) NumberWheel("Rings", a.maxRings, 2..60, Modifier.fillMaxWidth(), tile = true) { a = a.copy(maxRings = it) }
                            else TileTime(Format.minutes(ctx, a.end)) { picking = 2 }
                        }
                    }
                }
                if (a.series) {
                    val run = next?.let { Schedule.runContaining(armed, it, zone) }.orEmpty()
                    if (run.isNotEmpty()) RingTimes(run, next ?: run.first(), a, Modifier.padding(top = 12.dp))
                }
            }
            AnimatedVisibility(a.series) { Card { GapOptions(a) { a = it } } }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (a.dates.isEmpty() && a.days.isEmpty()) "Rings once" else Format.repeat(a), Modifier.weight(1f))
                    GreyButton({ pickDates = true }) {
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
            Card {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (more) "Hide" else "Show") { more = !more }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Label, sound, snooze", style = MaterialTheme.typography.titleMedium)
                        val snooze = if (a.snoozeMin == 0) "no snooze" else "snooze ${a.snoozeMin} min"
                        if (!more) Text(
                            listOf(a.label, soundNames(a), snooze).filter(String::isNotBlank).joinToString(", "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Default.ExpandMore, null, Modifier.rotate(animateFloatAsState(if (more) 180f else 0f, label = "more").value), tint = c.onSurfaceVariant)
                }
                if (more) {
                    OutlinedTextField(
                        a.label, { a = a.copy(label = it.take(60)) }, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), label = { Text("Label") },
                        singleLine = true, shape = RoundedCornerShape(20.dp),
                    )
                    SoundOptions(a) { a = it }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = c.outlineVariant)
                    RingOptions(a) { a = it }
                }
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

/** Numbers that slide up and down: one for a fixed gap, two for a random one. A tap on a number lets you type it. */
@Composable
fun GapOptions(a: Alarm, set: (Alarm) -> Unit) {
    val random = a.gapMin != a.gapMax
    Choice(listOf("Fixed gap", "Random gap"), if (random) 1 else 0) {
        if (it == 0) set(a.copy(gapMin = a.gapMax)) else if (!random) set(a.copy(gapMin = 10, gapMax = 15))
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (random) "Between rings" else "Ring every", Modifier.weight(1f).padding(end = 8.dp))
        val wheel = Modifier.width(64.dp)
        if (random) {
            // Each one pushes the other, so the longest always stays above the shortest.
            NumberWheel("Shortest gap", a.gapMin, Schedule.MIN_GAP..59, wheel) { set(a.copy(gapMin = it, gapMax = maxOf(a.gapMax, it + 1))) }
            Text("–", Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            NumberWheel("Longest gap", a.gapMax, Schedule.MIN_GAP + 1..60, wheel) { set(a.copy(gapMax = it, gapMin = minOf(a.gapMin, it - 1))) }
        } else NumberWheel("Gap", a.gapMin, Schedule.MIN_GAP..60, wheel) { set(a.copy(gapMin = it, gapMax = it)) }
        Text("min", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A series ends one way or the other, never both. */
@Composable
fun EndChoice(a: Alarm, set: (Alarm) -> Unit) =
    Choice(listOf("Until a time", "Number of rings"), if (a.byCount) 1 else 0) { set(a.copy(byCount = it == 1)) }

@Composable
fun CountRow(a: Alarm, set: (Alarm) -> Unit) = NumberRow("Rings", a.maxRings, 2..60) { set(a.copy(maxRings = it)) }

@Composable
fun RingOptions(a: Alarm, set: (Alarm) -> Unit) {
    Toggle("Vibrate", a.vibrate) { set(a.copy(vibrate = it)) }
    Toggle("Get louder slowly", a.fadeIn) { set(a.copy(fadeIn = it)) }
    NumberRow("Snooze", a.snoozeMin, 0..30, { if (it == 0) "Off" else "$it min" }) { set(a.copy(snoozeMin = it)) }
    NumberRow("Stop ringing after", a.ringMin, 1..20, { "$it min" }) { set(a.copy(ringMin = it)) }
}

@Composable
private fun soundName(a: Alarm, mode: SoundMode): String {
    val ctx = LocalContext.current
    return when (mode) {
        SoundMode.CHOSEN -> remember(a.soundUri) { Sounds.name(ctx, a.soundUri) }
        SoundMode.PHONE_RINGTONE -> "My call ringtone"
        SoundMode.RANDOM_ALARM -> "Random alarm tone"
        SoundMode.RANDOM_RINGTONE -> "Random call ringtone"
        SoundMode.RANDOM_SONG -> "Random song of mine"
    }
}

@Composable
fun SoundOptions(a: Alarm, set: (Alarm) -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            set(a.copy(sounds = a.sounds + SoundMode.CHOSEN, soundUri = uri?.toString()))
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            set(a.copy(sounds = a.sounds + SoundMode.CHOSEN, soundUri = uri.toString()))
        }
    }
    Text("Tick more than one to mix them at random.", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SoundMode.entries.forEach { mode ->
        val on = mode in a.sounds
        Row(
            // The last one stays ticked: an alarm always needs a sound.
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(on, enabled = !on || a.sounds.size > 1, role = Role.Checkbox) { set(a.copy(sounds = if (on) a.sounds - mode else a.sounds + mode)) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(on, null)
            Column(Modifier.padding(start = 12.dp)) {
                Text(soundName(a, mode), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (mode == SoundMode.RANDOM_SONG && on && appState().settings.songs.isEmpty()) Text(
                    "Add songs under Settings, Sound library", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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

/** One end of the series: a small heading, and below it a time or a number in a space that never changes size. */
@Composable
private fun Tile(title: String, modifier: Modifier, corner: @Composable () -> Unit = {}, value: @Composable BoxScope.() -> Unit) = Surface(
    modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Column {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            corner()
        }
        Box(Modifier.fillMaxWidth().height(with(LocalDensity.current) { TILE_VALUE.toDp() }), Alignment.Center, content = value)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TileTime(value: String, onClick: () -> Unit) = Box(Modifier.fillMaxSize().clickable(onClickLabel = "Change", onClick = onClick).padding(horizontal = 10.dp), Alignment.Center) {
    Text(value, maxLines = 1, style = Digits, autoSize = TextAutoSize.StepBased(18.sp, 32.sp))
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

/** Two or more options in one rounded bar, with the chosen one filled. */
@Composable
fun Choice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceContainerHighest.copy(alpha = 0.55f)).selectableGroup()) {
        options.forEachIndexed { i, text ->
            val on = selected == i
            Box(
                Modifier.weight(1f).clip(CircleShape).background(animateColorAsState(if (on) c.secondaryContainer else c.secondaryContainer.copy(alpha = 0f), label = "choice").value)
                    .selectable(on, role = Role.RadioButton) { onSelect(i) }.heightIn(min = 46.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(text, color = if (on) c.onSecondaryContainer else c.onSurface, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** Such as "My call ringtone or random alarm tone". */
@Composable
private fun soundNames(a: Alarm) = a.sounds.sorted()
    .mapIndexed { i, it -> soundName(a, it).let { name -> if (i > 0 && it != SoundMode.CHOSEN) name.replaceFirstChar(Char::lowercase) else name } }
    .joinToString(" or ")
