package dev.relay.clock.ui

import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.relay.clock.core.Format
import dev.relay.clock.core.*
import dev.relay.clock.ring.Sounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(onLibrary: () -> Unit, onClockStyle: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = appState().settings
    // Sliding a number changes it many times a second, so save once it settles, or on leaving.
    var defaults by remember { mutableStateOf(s.defaults) }
    val setDefaults = { a: Alarm -> defaults = a }
    fun save() { if (Store.get(ctx).settings.defaults != defaults) Clock.settings(ctx) { it.copy(defaults = defaults) } }
    LaunchedEffect(defaults) { delay(400); save() }
    DisposableEffect(Unit) { onDispose { save() } }
    Page("Settings", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SetupCard() }
            item {
                Card("Upcoming alarm notification") {
                    Text("One for each alarm, with buttons to skip a ring or turn that alarm off.", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Options(listOf(0 to "Off", 15 to "15 min before", 60 to "1 hour before", 120 to "2 hours before", Settings.ALWAYS to "Always"), s.upcomingMin) { v ->
                        Clock.update(ctx) { it.copy(upcomingDismissed = emptyMap(), settings = it.settings.copy(upcomingMin = v)) }
                    }
                }
            }
            item { Card("Clock widget") { LinkRow("Background", "Your own colour or picture", onClick = onClockStyle) } }
            item { Card("Sound library") { LinkRow("Choose tones and songs", "Used by random sounds. ${Format.count(s.songs.size, "song")} added, ${Format.count(s.blockedTones.size, "tone")} turned off.", onClick = onLibrary) } }
            item {
                Text("New alarms start with", Modifier.padding(start = 20.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium)
                Text("Alarms you already have don't change. Timers use this sound and vibration too.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            item { Card("Sound") { SoundOptions(defaults, setDefaults) } }
            item { Card("Ringing") { RingOptions(defaults, setDefaults) } }
            item { Card("Series") {
                    EndChoice(defaults, setDefaults)
                    if (defaults.byCount) CountRow(defaults, setDefaults)
                    Spacer(Modifier.height(12.dp))
                    GapOptions(defaults, setDefaults)
                } }
            item {
                Card("App look") {
                    Options(listOf(Look.SYSTEM to "Same as phone", Look.LIGHT to "Light", Look.DARK to "Dark"), s.look) { v -> Clock.settings(ctx) { it.copy(look = v) } }
                    Toggle("Use wallpaper colours", s.wallpaperColors) { v -> Clock.settings(ctx) { it.copy(wallpaperColors = v) } }
                }
            }
            item { AddWidgetCard() }
            item {
                val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
                Card { LinkRow("Check for updates", "You have $version. Opens the download page in your browser.") {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Mysterious-Owl/relay-clock/releases/latest"))) }
                        .onFailure { Toast.makeText(ctx, "No browser found", Toast.LENGTH_LONG).show() }
                } }
            }
        }
    }
}

/** Which phone tones and songs random sounds may use. Everything is allowed until switched off. */
@Composable
fun LibraryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = appState().settings
    var tones by remember { mutableStateOf<Pair<List<Song>, List<Song>>?>(null) }
    LaunchedEffect(Unit) {
        tones = withContext(Dispatchers.IO) { Sounds.installed(ctx, RingtoneManager.TYPE_ALARM) to Sounds.installed(ctx, RingtoneManager.TYPE_RINGTONE) }
    }
    var playing by remember { mutableStateOf<Pair<String, Ringtone>?>(null) }
    fun stop() { playing?.second?.stop(); playing = null }
    fun play(uri: String) {
        val same = playing?.first == uri
        stop()
        if (!same) RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.let {
            it.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            it.play()
            playing = uri to it
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop() }
    DisposableEffect(Unit) { onDispose { stop() } }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val songs = uris.map { uri ->
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            Song(uri.toString(), Sounds.fileName(ctx, uri))
        }
        if (songs.isNotEmpty()) Clock.settings(ctx) { it.copy(songs = (it.songs + songs).distinctBy(Song::uri)) }
    }
    fun allow(uris: List<String>, on: Boolean) = Clock.settings(ctx) { it.copy(blockedTones = if (on) it.blockedTones - uris.toSet() else it.blockedTones + uris) }

    Page("Sound library", { stop(); onBack() }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text("Random sounds pick only from what is switched on here. Your songs are used by “Random song of mine”.", Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("My songs", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton({ add.launch(arrayOf("audio/*")) }) { Text("Add songs") }
                }
                if (s.songs.isEmpty()) Text("No songs yet.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(s.songs, key = { "s" + it.uri }) { song ->
                ToneRow(song.name, playing?.first == song.uri, { play(song.uri) }) {
                    IconButton({
                        if (playing?.first == song.uri) stop()
                        Clock.settings(ctx) { it.copy(songs = it.songs - song) }
                        Sounds.releaseUnused(ctx)
                    }) { Icon(Icons.Default.Close, "Remove ${song.name}") }
                }
            }
            val (alarms, ringtones) = tones ?: return@LazyColumn
            tones("Alarm tones", "a", alarms, s.blockedTones, playing?.first, ::play, ::allow)
            tones("Call ringtones", "r", ringtones, s.blockedTones, playing?.first, ::play, ::allow)
        }
    }
}

private fun LazyListScope.tones(
    title: String, prefix: String, all: List<Song>, blocked: Set<String>, playing: String?, play: (String) -> Unit, allow: (List<String>, Boolean) -> Unit,
) {
    item(prefix) {
        val on = all.count { it.uri !in blocked }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$title, $on of ${all.size} on", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ allow(all.map { it.uri }, on < all.size) }) { Text(if (on < all.size) "All on" else "All off") }
        }
    }
    items(all, key = { prefix + it.uri }) { tone ->
        val on = tone.uri !in blocked
        ToneRow(tone.name, playing == tone.uri, { play(tone.uri) }, Modifier.toggleable(on, role = Role.Checkbox) { allow(listOf(tone.uri), it) }) { Checkbox(on, null, Modifier.padding(12.dp)) }
    }
}

@Composable
private fun ToneRow(name: String, playing: Boolean, onPlay: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit) =
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onPlay) {
            Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, if (playing) "Stop $name" else "Play $name", tint = MaterialTheme.colorScheme.primary)
        }
        Text(name, Modifier.weight(1f).padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        end()
    }
