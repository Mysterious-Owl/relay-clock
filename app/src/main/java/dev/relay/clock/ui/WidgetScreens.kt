package dev.relay.clock.ui

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.relay.clock.core.*
import dev.relay.clock.widget.ClockPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val swatches = listOf(
    "Black" to 0xFF000000, "Night blue" to 0xFF161A23, "Navy" to 0xFF1E3A5F, "Teal" to 0xFF0F5257, "Green" to 0xFF2F5D3A, "Plum" to 0xFF4A2545,
    "Red" to 0xFF8C2F2B, "Orange" to 0xFFFF8A4C, "Yellow" to 0xFFF4C95D, "Mint" to 0xFFBFE3D0, "Sky" to 0xFFBBD7F2, "Pink" to 0xFFF3C6D3,
    "Sand" to 0xFFEADFCB, "White" to 0xFFFFFFFF, "See-through" to 0x66000000,
).map { (name, argb) -> name to argb.toInt() }

/** The same font as in widget_clock.xml: Samsung's clock digits, or the default font on other phones. */
private val WidgetDigits = FontFamily(Font(DeviceFontFamilyName("sec-num-fixed"), FontWeight.SemiBold))

/** Background of the clock widget, with a preview. Changes apply at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClockStyleScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val state = appState()
    val s = state.settings
    val scope = rememberCoroutineScope()
    var saved by remember { mutableIntStateOf(0) }
    val picture = remember(saved, s.clockPicture) { if (s.clockPicture) ClockPicture.load(ctx) else null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (withContext(Dispatchers.IO) { ClockPicture.save(ctx, uri) }) {
                Clock.settings(ctx) { it.copy(clockPicture = true) }
                saved++
            } else Toast.makeText(ctx, "That picture can't be opened.", Toast.LENGTH_LONG).show()
        }
    }
    fun plain(colour: Int?) {
        Clock.settings(ctx) { it.copy(clockColor = colour, clockPicture = false) }
        ClockPicture.clear(ctx)
    }
    val c = MaterialTheme.colorScheme
    Page("Clock widget", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val colour = s.clockColor.takeIf { picture == null }
            val ink = if (picture != null) Color.White else if (colour != null) Color(ClockPicture.inkOn(colour)) else null
            val now = wallClock(1000)
            Box(Modifier.align(Alignment.CenterHorizontally).size(270.dp, 160.dp).clip(RoundedCornerShape(26.dp)).background(colour?.let { Color(it) } ?: c.surfaceContainer)) {
                if (picture != null) Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val time = remember(now) { LocalDateTime.now() }
                    Text(time.format(DateTimeFormatter.ofPattern("EEE, d MMM")).uppercase(), color = ink ?: c.onSurfaceVariant, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Text(time.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm:ss" else "h:mm:ss")), color = ink ?: c.onSurface, fontSize = 42.sp, lineHeight = 48.sp, style = Ticking, fontFamily = WidgetDigits, fontWeight = FontWeight.SemiBold)
                    if (state.armedAt != 0L) Text("${Format.time(ctx, state.armedAt)} ${Format.dayOf(state.armedAt)}", color = ink ?: c.primary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            Card("Colour") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { (name, argb) ->
                        val on = !s.clockPicture && s.clockColor == argb
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(Color(argb)).border(if (on) 3.dp else 1.dp, if (on) c.primary else c.outlineVariant, CircleShape)
                                .selectable(on, role = Role.RadioButton) { plain(argb) }
                                .semantics { contentDescription = name },
                        )
                    }
                }
            }
            Card("Picture") {
                Text("Darkened a little so the time stays readable.", Modifier.padding(bottom = 8.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (s.clockPicture) "Change picture" else "Choose picture") }
                    if (s.clockPicture) TextButton({ plain(s.clockColor) }) { Text("Remove") }
                }
            }
            if (s.clockPicture || s.clockColor != null) TextButton({ plain(null) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Back to theme colours") }
        }
    }
}

/** The quick alarm widget's values, set exactly. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickDialog(initial: Quick, onDismiss: () -> Unit, onSet: (Quick) -> Unit) {
    var q by remember { mutableStateOf(initial) }
    val time = rememberTimePickerState(initial.start / 60, initial.start % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismiss, confirmButton = { TextButton({ onSet(q.copy(start = time.hour * 60 + time.minute)) }) { Text(if (q.rings > 1) "Set ${q.rings} alarms" else "Set alarm") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(time)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Gap", Modifier.padding(bottom = 4.dp))
                        NumberWheel("Gap", q.gap, Schedule.MIN_GAP..60, tall = true, shown = { "$it min" }) { q = q.copy(gap = it) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Alarms", Modifier.padding(bottom = 4.dp))
                        NumberWheel("Alarms", q.rings, 1..30, tall = true) { q = q.copy(rings = it) }
                    }
                }
            }
        },
    )
}
