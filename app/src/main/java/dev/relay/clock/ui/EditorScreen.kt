package dev.relay.clock.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.*
import dev.relay.clock.ring.Sounds
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle

import kotlin.math.roundToInt

@Composable
fun EditorScreen(initial: Alarm, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exists = appState().alarms.any { it.id == initial.id }
    var a by remember { mutableStateOf(initial) }
    var picking by remember { mutableIntStateOf(0) } // 1 = start, 2 = end
    val c = MaterialTheme.colorScheme

    Scaffold(bottomBar = {
        Row(Modifier.navigationBarsPadding().imePadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClose, Modifier.weight(1f).height(52.dp)) { Text("Cancel") }
            Button({ Clock.save(ctx, a); onClose() }, Modifier.weight(1f).height(52.dp)) { Text("Save") }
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

            if (!a.series) Card {
                Text(
                    Format.minutes(ctx, a.start), fontSize = 60.sp, lineHeight = 72.sp, style = Digits,
                    modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(16.dp)).clickable { picking = 1 }.padding(horizontal = 16.dp),
                )
            } else Card {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeBlock("From", Format.minutes(ctx, a.start), Modifier.weight(1f)) { picking = 1 }
                    TimeBlock("Until", Format.minutes(ctx, a.end), Modifier.weight(1f)) { picking = 2 }
                }
                val zone = ZoneId.systemDefault()
                val now = wallClock(60_000)
                val run = remember(a, now) {
                    val armed = Schedule.arm(a, now, zone)
                    Schedule.next(armed, now, zone)?.let { Schedule.runContaining(armed, it, zone) }.orEmpty()
                }
                Spacer(Modifier.height(16.dp))
                RingStrip(a, run.map { ((it - run.first()) / 60_000).toInt() }, 0, true)
                Text(
                    "${run.size} rings: " + run.joinToString("  ") { Format.time(ctx, it) },
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = c.onSurfaceVariant,
                )
            }

            if (a.series) Card {
                val random = a.gapMin != a.gapMax
                Choice(listOf("Fixed gap", "Random gap"), if (random) 1 else 0) {
                    a = if (it == 1) { if (random) a else a.copy(gapMin = 10, gapMax = 15) } else a.copy(gapMin = a.gapMax)
                }
                Spacer(Modifier.height(12.dp))
                if (random) {
                    Text("Between ${a.gapMin} and ${a.gapMax} minutes, different every day")
                    RangeSlider(a.gapMin.toFloat()..a.gapMax.toFloat(), { r ->
                        val lo = r.start.roundToInt().coerceIn(1, 59)
                        a = a.copy(gapMin = lo, gapMax = r.endInclusive.roundToInt().coerceAtLeast(lo + 1))
                    }, valueRange = 1f..60f)
                } else {
                    Text("Every ${a.gapMin} minutes")
                    Slider(a.gapMin.toFloat(), { v -> v.roundToInt().let { a = a.copy(gapMin = it, gapMax = it) } }, valueRange = 1f..60f)
                }
                Text("At most ${a.maxRings} rings")
                Slider(a.maxRings.toFloat(), { a = a.copy(maxRings = it.roundToInt()) }, valueRange = 2f..30f)
            }

            Card {
                Text(if (a.days.isEmpty()) "Rings once" else Format.days(a.days))
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    DayOfWeek.entries.forEach { d ->
                        val on = d in a.days
                        Surface(
                            Modifier.size(42.dp).clip(CircleShape).toggleable(on, role = Role.Checkbox) { a = a.copy(days = if (on) a.days - d else a.days + d) },
                            shape = CircleShape, color = if (on) c.primary else c.surfaceContainerHighest, contentColor = if (on) c.onPrimary else c.onSurface,
                        ) { Box(contentAlignment = Alignment.Center) { Text(d.getDisplayName(TextStyle.NARROW, LocalConfiguration.current.locales[0])) } }
                    }
                }
            }

            OutlinedTextField(
                a.label, { a = a.copy(label = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text("Label") },
                singleLine = true, shape = RoundedCornerShape(20.dp),
            )

            SoundCard(a) { a = it }

            Card {
                Toggle("Vibrate", a.vibrate) { a = a.copy(vibrate = it) }
                Toggle("Get louder slowly", a.fadeIn) { a = a.copy(fadeIn = it) }
                Spacer(Modifier.height(8.dp))
                Text(if (a.snoozeMin == 0) "No snooze" else "Snooze for ${a.snoozeMin} min")
                Slider(a.snoozeMin.toFloat(), { a = a.copy(snoozeMin = it.roundToInt()) }, valueRange = 0f..30f)
                Text("Give up after ${a.ringMin} min of ringing")
                Slider(a.ringMin.toFloat(), { a = a.copy(ringMin = it.roundToInt()) }, valueRange = 1f..20f)
            }

            if (exists) TextButton({ Clock.delete(ctx, a.id); onClose() }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Delete alarm", color = c.error)
            }
        }
    }

    if (picking != 0) TimeDialog(if (picking == 1) a.start else a.end, { picking = 0 }) {
        a = if (picking == 1) a.copy(start = it) else a.copy(end = it)
        picking = 0
    }
}

@Composable
private fun SoundCard(a: Alarm, set: (Alarm) -> Unit) {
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
    Card {
        Text("Sound", style = MaterialTheme.typography.titleMedium)
        val name = remember(a.soundUri) { Sounds.name(ctx, a.soundUri) }
        listOf(
            SoundMode.CHOSEN to name, SoundMode.PHONE_RINGTONE to "My call ringtone",
            SoundMode.RANDOM_ALARM to "Random alarm tone", SoundMode.RANDOM_RINGTONE to "Random call ringtone",
            SoundMode.RANDOM_ANY to "Random, any tone",
        ).forEach { (mode, text) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(a.sound == mode, role = Role.RadioButton) { set(a.copy(sound = mode)) }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(a.sound == mode, null, Modifier.padding(horizontal = 8.dp))
                Text(text, Modifier.padding(start = 4.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            FilledTonalButton({
                picker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.soundUri?.let(Uri::parse)))
            }) { Text("Choose tone") }
            FilledTonalButton({ file.launch(arrayOf("audio/*")) }) { Text("Choose a song") }
        }
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
) { Column(Modifier.padding(20.dp), content = content) }

@Composable
private fun TimeBlock(title: String, time: String, modifier: Modifier, onClick: () -> Unit) = Surface(
    onClick, modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    Column(Modifier.padding(14.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, fontSize = 28.sp, lineHeight = 36.sp, maxLines = 1, style = Digits, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Choice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    options.forEachIndexed { i, text ->
        SegmentedButton(selected == i, { onSelect(i) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(text) }
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f))
    Switch(on, null)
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
