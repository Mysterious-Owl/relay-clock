package dev.relay.clock.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
    var editingEnd by remember { mutableStateOf(false) }
    var pickDates by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val zone = ZoneId.systemDefault()
    val now = wallClock()
    val armed = remember(a, now) { Schedule.arm(a, now, zone) }
    val next = remember(armed, now) { Schedule.next(armed, now, zone) }

    Scaffold(bottomBar = {
        Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (next != null) Text(
                "Rings in ${Format.until(next - now)}, ${Format.dayOf(next)}", Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
                color = c.primary, style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClose, Modifier.weight(1f).height(54.dp)) { Text("Cancel", fontSize = 16.sp) }
                Button({ Clock.save(ctx, a); onClose() }, Modifier.weight(1f).height(54.dp)) { Text("Save", fontSize = 16.sp) }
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
                editingEnd = false
            }
            Card {
                if (a.series) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeBlock("From", Format.minutes(ctx, a.start), !editingEnd, Modifier.weight(1f)) { editingEnd = false }
                    TimeBlock("Until", Format.minutes(ctx, a.end), editingEnd, Modifier.weight(1f)) { editingEnd = true }
                }
                key(editingEnd, a.series) {
                    TimeWheel(if (editingEnd) a.end else a.start) { a = if (editingEnd) a.copy(end = it) else a.copy(start = it) }
                }
                if (a.series) {
                    val run = next?.let { Schedule.runContaining(armed, it, zone) }.orEmpty()
                    Spacer(Modifier.height(8.dp))
                    RingStrip(a, run.map { ((it - run.first()) / 60_000).toInt() }, 0, true)
                    Text(
                        Format.count(run.size, "ring") + ": " + run.joinToString("  ") { Format.time(ctx, it).replace(' ', '\u00A0') },
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = c.onSurfaceVariant,
                    )
                }
            }
            if (a.series) Card { GapOptions(a) { a = it } }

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
                            Modifier.size(42.dp).clip(CircleShape).toggleable(on, role = Role.Checkbox) { a = a.copy(dates = emptySet(), days = if (on) a.days - d else a.days + d) },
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
            Card { RingOptions(a) { a = it } }
            if (exists) TextButton({ Clock.delete(ctx, setOf(a.id)); onClose() }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Delete alarm", color = c.error)
            }
        }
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
        Stepper("Shortest gap", a.gapMin, 1..59, "${a.gapMin} min") { set(a.copy(gapMin = it, gapMax = maxOf(a.gapMax, it + 1))) }
        Stepper("Longest gap", a.gapMax, a.gapMin + 1..60, "${a.gapMax} min") { set(a.copy(gapMax = it)) }
    } else Stepper("Ring every", a.gapMin, 1..60, "${a.gapMin} min") { set(a.copy(gapMin = it, gapMax = it)) }
    Stepper("Most rings", a.maxRings, 2..30, "${a.maxRings}") { set(a.copy(maxRings = it)) }
}

@Composable
fun RingOptions(a: Alarm, set: (Alarm) -> Unit) {
    Toggle("Vibrate", a.vibrate) { set(a.copy(vibrate = it)) }
    Toggle("Get louder slowly", a.fadeIn) { set(a.copy(fadeIn = it)) }
    Stepper("Snooze", a.snoozeMin, 0..30, if (a.snoozeMin == 0) "Off" else "${a.snoozeMin} min") { set(a.copy(snoozeMin = it)) }
    Stepper("Stop ringing after", a.ringMin, 1..20, "${a.ringMin} min") { set(a.copy(ringMin = it)) }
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
private fun TimeBlock(title: String, time: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(
    onClick, modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
    border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, fontSize = 24.sp, lineHeight = 32.sp, maxLines = 1, style = Digits, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Choice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    options.forEachIndexed { i, text ->
        SegmentedButton(selected == i, { onSelect(i) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(text) }
    }
}
