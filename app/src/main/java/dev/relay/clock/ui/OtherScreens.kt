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
                Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp).alpha(if (selected.isEmpty()) 1f else 0f)) {
                    Text(Format.time(ctx, here), fontSize = 56.sp, lineHeight = 64.sp, style = Digits)
                    Text(cityName(here.zone.id), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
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
        if (selected.isEmpty()) FloatingActionButton({ adding = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp),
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
        Text(Format.stopwatch(total), Modifier.padding(top = 40.dp), fontSize = 64.sp, lineHeight = 72.sp, maxLines = 1, style = Digits)
        Text(if (sw.laps.isEmpty()) " " else "Lap ${sw.laps.size + 1}: ${Format.stopwatch(total - sw.laps.last())}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp)) {
            val laps = sw.laps.mapIndexed { i, end -> end - (sw.laps.getOrNull(i - 1) ?: 0) }
            itemsIndexed(laps.reversed()) { i, lap ->
                val n = laps.size - i
                val color = when {
                    laps.size < 3 -> MaterialTheme.colorScheme.onSurface
                    lap == laps.min() -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text("Lap $n" + if (laps.size >= 3 && lap == laps.min()) ", fastest" else if (laps.size >= 3 && lap == laps.max()) ", slowest" else "", Modifier.weight(1f), color = color)
                    Text(Format.stopwatch(lap), color = color, style = Digits.copy(fontSize = 17.sp))
                    Text(Format.stopwatch(sw.laps[n - 1]), Modifier.padding(start = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = Digits.copy(fontSize = 17.sp))
                }
            }
        }
        if (!sw.running && total > 0) TextButton({ naming = true }) { Text("Save to history", fontSize = 16.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({ if (sw.running) Clock.lap(ctx) else Clock.resetStopwatch(ctx) }, Modifier.weight(1f).height(60.dp), enabled = sw.running || total > 0) {
                Text(if (sw.running) "Lap" else "Reset", fontSize = 17.sp)
            }
            Button({ Clock.toggleStopwatch(ctx) }, Modifier.weight(1f).height(60.dp)) {
                Text(if (sw.running) "Stop" else if (total > 0) "Resume" else "Start", fontSize = 17.sp)
            }
        }
    }
    if (naming) NameDialog("Save run", "Run ${state.runs.size + 1}", { naming = false }) { Clock.saveRun(ctx, it); naming = false }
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
    var digits by remember { mutableStateOf("") } // typed right to left as hhmmss
    val seconds = digits.padStart(6, '0').chunked(2).map { it.toInt() }.let { (h, m, sec) -> h * 3600L + m * 60 + sec }
    val now = ticking(200, s.timers.any { it.running }) { SystemClock.elapsedRealtime() }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items(s.timers, key = { it.id }) { t ->
            val left = if (t.running) (t.endElapsed - now).coerceIn(0, t.totalMs) else t.remainMs
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.countdown(left), Modifier.weight(1f), fontSize = 44.sp, lineHeight = 50.sp, style = Digits)
                        Text(Format.duration(t.totalMs), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            val shown = digits.padStart(6, '0')
            Text(
                "${shown.take(2)}h ${shown.substring(2, 4)}m ${shown.takeLast(2)}s", Modifier.padding(top = 24.dp, bottom = 8.dp), fontSize = 44.sp, lineHeight = 52.sp, style = Digits,
                color = if (seconds > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
            )
        }
        item {
            Column(Modifier.widthIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("123", "456", "789", "x0<").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { k ->
                            Surface({
                                digits = when (k) { 'x' -> ""; '<' -> digits.dropLast(1); else -> (digits + k).trimStart('0').take(6) }
                            }, Modifier.weight(1f).height(60.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(when (k) { 'x' -> "Clear"; '<' -> "Delete"; else -> "$k" }, fontSize = if (k.isDigit()) 26.sp else 15.sp)
                                }
                            }
                        }
                    }
                }
                Button({ Clock.startTimer(ctx, seconds * 1000); digits = "" }, Modifier.fillMaxWidth().height(60.dp), enabled = seconds > 0) { Text("Start", fontSize = 17.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 5, 10, 25).forEach { m ->
                        FilledTonalButton({ Clock.startTimer(ctx, m * 60_000L) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("$m min", maxLines = 1) }
                    }
                }
            }
        }
    }
}
