package dev.relay.clock.ui

import android.icu.text.TimeZoneNames
import android.icu.util.ULocale
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp)) {
                    Text(Format.time(ctx, here), fontSize = 56.sp, lineHeight = 64.sp, style = Digits)
                    Text(cityName(here.zone.id), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(s.cities, key = { it }) { id ->
                val t = now.atZone(ZoneId.of(id))
                val diff = (t.offset.totalSeconds - here.offset.totalSeconds) / 60
                val day = when (t.toLocalDate().compareTo(here.toLocalDate())) { 0 -> "Today"; in 1..Int.MAX_VALUE -> "Tomorrow"; else -> "Yesterday" }
                val gap = if (diff == 0) "same time" else abs(diff).let { m -> (if (m >= 60) "${m / 60}h" else "") + (if (m % 60 > 0) " ${m % 60}m" else "") }.trim() + if (diff > 0) " ahead" else " behind"
                Surface(Modifier.animateItem(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(start = 20.dp, end = 6.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cityName(id), style = MaterialTheme.typography.titleMedium)
                            Text("$day, $gap", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(Format.time(ctx, t), fontSize = 26.sp, style = Digits)
                        IconButton({ Clock.update(ctx) { it.copy(cities = it.cities - id) } }) {
                            Icon(Icons.Default.Close, "Remove ${cityName(id)}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        FloatingActionButton({ adding = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Default.Add, "Add city") }
    }
    if (adding) CityDialog({ adding = false }) { id ->
        Clock.update(ctx) { it.copy(cities = (it.cities + id).distinct()) }
        adding = false
    }
}

@Composable
private fun CityDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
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
    AlertDialog(onDismiss, confirmButton = { TextButton(onDismiss) { Text("Close") } }, title = { Text("Add city") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search") }, singleLine = true)
            LazyColumn(Modifier.height(320.dp).padding(top = 8.dp)) {
                if (found.isEmpty()) item { Text("No match. Try the nearest big city.", Modifier.padding(12.dp)) }
                items(found, key = { it.first }) { (id, name) ->
                    Column(Modifier.fillMaxWidth().clickable { onPick(id) }.padding(12.dp)) {
                        Text(name)
                        extraCities[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    })
}

// --- Stopwatch ---

@Composable
fun StopwatchScreen() {
    val ctx = LocalContext.current
    val sw = appState().stopwatch
    val tick = ticking(31, sw.running) { SystemClock.elapsedRealtime() }
    val total = sw.elapsed(maxOf(tick, sw.startElapsed))
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Format.stopwatch(total), Modifier.padding(top = 72.dp), fontSize = 64.sp, lineHeight = 72.sp, maxLines = 1, style = Digits)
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({ if (sw.running) Clock.lap(ctx) else Clock.resetStopwatch(ctx) }, Modifier.weight(1f).height(60.dp), enabled = sw.running || total > 0) {
                Text(if (sw.running) "Lap" else "Reset", fontSize = 17.sp)
            }
            Button({ Clock.toggleStopwatch(ctx) }, Modifier.weight(1f).height(60.dp)) {
                Text(if (sw.running) "Stop" else if (total > 0) "Resume" else "Start", fontSize = 17.sp)
            }
        }
    }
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
