package dev.relay.clock.ui

import android.icu.text.TimeZoneNames
import android.icu.util.ULocale
import android.os.SystemClock
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import java.time.format.DateTimeFormatter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.*
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

// --- World clock ---

/** Cities people search for that are not themselves time zone names. */
private val extraCities = mapOf(
    "Asia/Kolkata" to "India, New Delhi, Mumbai, Bengaluru, Chennai, Hyderabad, Pune",
    "America/Los_Angeles" to "San Francisco, Seattle, San Diego, Las Vegas", "America/New_York" to "Boston, Washington, Miami, Atlanta",
    "America/Chicago" to "Houston, Dallas, Austin", "Asia/Shanghai" to "China, Beijing, Shenzhen", "Asia/Dubai" to "UAE, Abu Dhabi",
    "Asia/Riyadh" to "Saudi Arabia, Jeddah", "Europe/Berlin" to "Germany, Munich, Frankfurt, Hamburg", "Europe/London" to "UK, England, Manchester",
    "Europe/Zurich" to "Switzerland, Geneva", "Europe/Rome" to "Italy, Milan", "Europe/Madrid" to "Spain, Barcelona",
    "Asia/Tokyo" to "Japan, Osaka", "Asia/Ho_Chi_Minh" to "Vietnam, Hanoi", "America/Toronto" to "Canada, Ottawa, Montreal", "Asia/Karachi" to "Pakistan, Lahore, Islamabad",
)
private val names by lazy { TimeZoneNames.getInstance(ULocale.getDefault()) }
fun cityName(zone: String): String =
    runCatching { names.getExemplarLocationName(zone) }.getOrNull() ?: zone.substringAfterLast('/').replace('_', ' ')

@Composable
fun WorldScreen() {
    val ctx = LocalContext.current
    val s = appState()
    val now = Instant.ofEpochMilli(wallClock())
    val here = now.atZone(ZoneId.systemDefault())
    var adding by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LocalClock(Modifier.fillMaxWidth().alpha(if (selected.isEmpty()) 1f else 0f))
            }
            if (s.cities.isEmpty()) item { Text("Add cities to see their time here.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(s.cities, key = { it }) { id ->
                val t = now.atZone(ZoneId.of(id))
                val diff = (t.offset.totalSeconds - here.offset.totalSeconds) / 60
                val day = when (t.toLocalDate().compareTo(here.toLocalDate())) { 0 -> "Today"; in 1..Int.MAX_VALUE -> "Tomorrow"; else -> "Yesterday" }
                val gap = if (diff == 0) "same time" else abs(diff).let { m -> (if (m >= 60) "${m / 60}h" else "") + (if (m % 60 > 0) " ${m % 60}m" else "") }.trim() + if (diff > 0) " ahead" else " behind"
                val toggle = { selected = if (id in selected) selected - id else selected + id }
                val night = t.hour !in 6..17
                SelectableCard(id in selected, { if (selected.isNotEmpty()) toggle() }, toggle, Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (night) Icons.Outlined.DarkMode else Icons.Outlined.LightMode, if (night) "Night" else "Day",
                            Modifier.padding(end = 14.dp), tint = if (night) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(cityName(id), style = MaterialTheme.typography.titleMedium)
                            Text("$day, $gap", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(Format.time(ctx, t), fontSize = 26.sp, style = Digits)
                    }
                }
            }
        }
        if (selected.isEmpty()) FloatingActionButton({ adding = true }, Modifier.align(Alignment.BottomCenter).padding(20.dp).size(64.dp), shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Default.Add, "Add cities") }
        else SelectionBar(selected.size, s.cities.size, { selected = s.cities.toSet() }, { selected = emptySet() }, {
            Clock.update(ctx) { it.copy(cities = it.cities - selected) }
            selected = emptySet()
        })
    }
    if (adding) CityDialog(s.cities.toSet(), { adding = false }) { id ->
        Clock.update(ctx) { it.copy(cities = if (id in it.cities) it.cities - id else it.cities + id) }
    }
}

/** Apart from the list, so only this redraws each second. */
@Composable
private fun LocalClock(modifier: Modifier) = Column(modifier.padding(top = 8.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val ctx = LocalContext.current
    val now = Instant.ofEpochMilli(wallClock(1000)).atZone(ZoneId.systemDefault())
    ClockFace(now.toLocalTime(), 230.dp)
    Text(Format.time(ctx, now), Modifier.padding(top = 20.dp), fontSize = 34.sp, lineHeight = 40.sp, style = Digits)
    Text("${cityName(now.zone.id)}, ${now.format(DateTimeFormatter.ofPattern("EEE d MMM"))}", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Tick as many cities as you like; each tick applies at once. */
@Composable
private fun CityDialog(chosen: Set<String>, onDismiss: () -> Unit, onToggle: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember {
        android.icu.util.TimeZone.getAvailableIDs(android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null)
            .map { if (android.os.Build.VERSION.SDK_INT >= 36) android.icu.util.TimeZone.getIanaID(it) else it }.filter { it in ZoneId.getAvailableZoneIds() }.distinct()
            .map { it to cityName(it) }.sortedBy { it.second }
    }
    val found = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { (id, name) -> listOf(name, id.replace('_', ' '), extraCities[id].orEmpty()).any { it.contains(q, true) } }
    }
    AlertDialog(onDismiss, confirmButton = { TextButton(onDismiss) { Text("Done") } }, title = { Text("Add cities") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search city or country") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            LazyColumn(Modifier.height(340.dp).padding(top = 8.dp)) {
                if (found.isEmpty()) item { Text("No match. Try the nearest big city.", Modifier.padding(12.dp)) }
                items(found, key = { it.first }) { (id, name) ->
                    Row(Modifier.fillMaxWidth().toggleable(id in chosen, role = Role.Checkbox) { onToggle(id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(id in chosen, null, Modifier.padding(end = 12.dp))
                        Column {
                            Text(name)
                            extraCities[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    })
}

// --- Stopwatch ---

@Composable
fun StopwatchScreen(onHistory: () -> Unit) {
    val ctx = LocalContext.current
    val state = appState()
    val sw = state.stopwatch
    var naming by remember { mutableStateOf(false) }
    val tick = ticking(31, sw.running) { SystemClock.elapsedRealtime() }
    val total = sw.elapsed(maxOf(tick, sw.startElapsed))
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(onHistory, Modifier.align(Alignment.End)) {
            Icon(Icons.Outlined.History, null, Modifier.size(18.dp))
            Text(if (state.runs.isEmpty()) "History" else "History, ${state.runs.size}", Modifier.padding(start = 8.dp))
        }
        StopwatchFace(total, 280.dp, Modifier.padding(top = 12.dp)) {
            Text(Format.stopwatch(total), fontSize = if (total < 3_600_000) 50.sp else 42.sp, lineHeight = 58.sp, maxLines = 1, style = Digits)
            Text(if (sw.laps.isEmpty()) " " else Format.stopwatch(total - sw.laps.last()), color = MaterialTheme.colorScheme.onSurfaceVariant, style = Digits.copy(fontSize = 17.sp))
        }
        Laps(sw.laps, Modifier.weight(1f).padding(top = 20.dp, bottom = 8.dp))
        if (!sw.running && total > 0) TextButton({ naming = true }) { Text("Save to history", fontSize = 16.sp) }
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({ Clock.resetStopwatch(ctx) }, Modifier.size(56.dp), enabled = !sw.running && total > 0) { Icon(Icons.Default.Refresh, "Reset") }
            FilledIconButton({ Clock.toggleStopwatch(ctx) }, Modifier.size(76.dp)) {
                Icon(if (sw.running) Icons.Default.Pause else Icons.Default.PlayArrow, if (sw.running) "Pause" else if (total > 0) "Resume" else "Start", Modifier.size(36.dp))
            }
            FilledTonalIconButton({ Clock.lap(ctx) }, Modifier.size(56.dp), enabled = sw.running) { Icon(Icons.Outlined.Flag, "Lap") }
        }
    }
    if (naming) NameDialog("Save run", "Run ${state.runs.size + 1}", { naming = false }) { Clock.saveRun(ctx, it); naming = false }
}

/** Newest lap first. With three or more, the fastest and slowest stand out. */
@Composable
private fun Laps(ends: List<Long>, modifier: Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
    val c = MaterialTheme.colorScheme
    val laps = remember(ends) { ends.mapIndexed { i, end -> end - (ends.getOrNull(i - 1) ?: 0) } }
    if (laps.isEmpty()) return@Column
    Row(Modifier.padding(bottom = 4.dp)) {
        Text("Lap", Modifier.weight(1f), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        Text("Lap time", Modifier.weight(1f), color = c.onSurfaceVariant, textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
        Text("Total", Modifier.weight(1f), color = c.onSurfaceVariant, textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
    }
    LazyColumn {
        itemsIndexed(laps.reversed()) { i, lap ->
            val n = laps.size - i
            val mark = if (laps.size < 3) "" else if (lap == laps.min()) "fastest" else if (lap == laps.max()) "slowest" else ""
            val color = when (mark) { "fastest" -> c.primary; "slowest" -> c.error; else -> c.onSurface }
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (mark.isEmpty()) "$n" else "$n $mark", Modifier.weight(1f), color = color)
                Text(Format.stopwatch(lap), Modifier.weight(1f), color = color, textAlign = TextAlign.End, style = Digits.copy(fontSize = 17.sp))
                Text(Format.stopwatch(ends[n - 1]), Modifier.weight(1f), color = c.onSurfaceVariant, textAlign = TextAlign.End, style = Digits.copy(fontSize = 17.sp))
            }
        }
    }
}

/** Saved runs. Tap one to see its laps, long press to select. */
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val runs = appState().runs
    var open by remember { mutableLongStateOf(0) }
    var renaming by remember { mutableStateOf<Run?>(null) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    Box(Modifier.fillMaxSize()) {
        Page("Stopwatch history", onBack) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (runs.isEmpty()) item {
                    Text("Nothing saved yet. Stop the stopwatch, then tap Save to history.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(runs, key = { it.id }) { run ->
                    val toggle = { selected = if (run.id in selected) selected - run.id else selected + run.id }
                    SelectableCard(run.id in selected, { if (selected.isNotEmpty()) toggle() else open = if (open == run.id) 0 else run.id }, toggle, Modifier.animateItem()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(run.name, style = MaterialTheme.typography.titleMedium)
                                Text(Format.dateTime(ctx, run.began) + if (run.laps.isEmpty()) "" else ", " + Format.count(run.laps.size, "lap"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(Format.stopwatch(run.totalMs), fontSize = 22.sp, style = Digits)
                        }
                        if (open == run.id) {
                            run.laps.forEachIndexed { i, end ->
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                    Text("Lap ${i + 1}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(Format.stopwatch(end - (run.laps.getOrNull(i - 1) ?: 0)), style = Digits.copy(fontSize = 16.sp))
                                }
                            }
                            TextButton({ renaming = run }, Modifier.align(Alignment.End)) { Text("Rename") }
                        }
                    }
                }
            }
        }
        if (selected.isNotEmpty()) Box(Modifier.fillMaxSize().statusBarsPadding()) {
            SelectionBar(selected.size, runs.size, { selected = runs.map { it.id }.toSet() }, { selected = emptySet() }, {
                Clock.deleteRuns(ctx, selected)
                selected = emptySet()
            })
        }
    }
    renaming?.let { run -> NameDialog("Rename", run.name, { renaming = null }) { Clock.renameRun(ctx, run.id, it); renaming = null } }
}

// --- Timer ---

@Composable
fun TimerScreen() {
    val ctx = LocalContext.current
    val s = appState()
    var seconds by rememberSaveable { mutableIntStateOf(300) }
    var naming by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val selected = picked.intersect(s.presets.map { it.id }.toSet())
    val now = ticking(200, s.timers.any { it.running }) { SystemClock.elapsedRealtime() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            items(s.timers, key = { it.id }) { t ->
                val left = if (t.running) (t.endElapsed - now).coerceIn(0, t.totalMs) else t.remainMs
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Format.countdown(left), Modifier.weight(1f), fontSize = 44.sp, lineHeight = 50.sp, style = Digits)
                            Text(listOf(t.name, Format.duration(t.totalMs)).filter(String::isNotBlank).joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator({ left.toFloat() / t.totalMs }, Modifier.fillMaxWidth().padding(vertical = 12.dp), drawStopIndicator = {})
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ Clock.toggleTimer(ctx, t.id) }, Modifier.weight(1f)) { Text(if (t.running) "Pause" else "Resume", maxLines = 1) }
                            FilledTonalButton({ Clock.extendTimer(ctx, t.id) }, Modifier.weight(1f)) { Text("+1 min", maxLines = 1) }
                            FilledTonalButton({ Clock.removeTimer(ctx, t.id) }, Modifier.weight(1f)) { Text("Cancel", maxLines = 1) }
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val two = { n: Int -> "%02d".format(n) }
                    NumberWheel("Hours", seconds / 3600, 0..23, large = true, shown = two) { seconds = it * 3600 + seconds % 3600 }
                    Text(":", fontSize = 40.sp, style = Digits)
                    NumberWheel("Minutes", seconds / 60 % 60, 0..59, large = true, shown = two) { seconds = seconds / 3600 * 3600 + it * 60 + seconds % 60 }
                    Text(":", fontSize = 40.sp, style = Digits)
                    NumberWheel("Seconds", seconds % 60, 0..59, large = true, shown = two) { seconds = seconds / 60 * 60 + it }
                }
            }
            item { Text("hours, minutes, seconds", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            item {
                FilledIconButton({ Clock.startTimer(ctx, seconds * 1000L) }, Modifier.padding(vertical = 8.dp).size(76.dp), enabled = seconds > 0) {
                    Icon(Icons.Default.PlayArrow, "Start", Modifier.size(36.dp))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved timers", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton({ naming = true }, enabled = seconds > 0) { Text("Save ${Format.duration(seconds * 1000L)}") }
                }
            }
            if (s.presets.isEmpty()) item { Text("Set a time above, then save it here.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(s.presets, key = { -it.id }) { t -> // negative, so it never matches a running timer's key
                val toggle = { picked = if (t.id in picked) picked - t.id else picked + t.id }
                SelectableCard(t.id in selected, { if (selected.isEmpty()) Clock.startTimer(ctx, t.ms, t.name) else toggle() }, toggle, Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(Format.countdown(t.ms), Modifier.padding(end = 12.dp), style = Digits.copy(fontSize = 20.sp))
                        Icon(Icons.Default.PlayArrow, "Start", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (selected.isNotEmpty()) SelectionBar(selected.size, s.presets.size, { picked = s.presets.map { it.id }.toSet() }, { picked = emptySet() }, {
            Clock.update(ctx) { st -> st.copy(presets = st.presets.filter { it.id !in selected }) }
            picked = emptySet()
        })
    }
    if (naming) NameDialog("Save timer", "Timer ${s.presets.size + 1}", { naming = false }) { name ->
        Clock.update(ctx) { it.copy(presets = it.presets + Preset(System.currentTimeMillis(), name, seconds * 1000L)) }
        naming = false
    }
}
