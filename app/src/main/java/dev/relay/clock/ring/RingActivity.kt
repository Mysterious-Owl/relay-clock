package dev.relay.clock.ring

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.Format
import dev.relay.clock.ui.AppTheme
import dev.relay.clock.ui.Digits
import dev.relay.clock.ui.Strip
import dev.relay.clock.ui.wallClock
import kotlinx.coroutines.launch

/** Shown over the lock screen while [RingService] is ringing, and closes itself when that stops. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)) // white icons on the dark background
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val ring = RingService.ring.collectAsState().value
            LaunchedEffect(ring == null) { if (ring == null) finish() }
            if (ring != null) AppTheme(dark = true) { RingScreen(ring) { startService(RingService.command(this, it)) } }
        }
    }
}

@Composable
private fun RingScreen(r: Ring, send: (String) -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xFF121314), 0.6f to Color(0xFF17262E), 1f to Color(0xFF297AA0)))
            .systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val white = Color(0xFFF3F5F6)
        Spacer(Modifier.weight(0.6f))
        Text(Format.short(ctx, wallClock()), color = white, fontSize = 80.sp, lineHeight = 88.sp, maxLines = 1, style = Digits, autoSize = TextAutoSize.StepBased(40.sp, 80.sp))
        val title = if (r.isTimer) "Timer done, ${Format.duration(r.timerMs)}" else r.label
        if (title.isNotBlank()) Text(title, color = white, fontSize = 22.sp, modifier = Modifier.padding(top = 8.dp))
        if (r.count > 1) {
            val span = (r.rings.last() - r.rings.first()).coerceAtLeast(1).toFloat()
            Strip(
                r.rings.map { (it - r.rings.first()) / span }, r.index - 1, MaterialTheme.colorScheme.primary, white.copy(alpha = 0.4f), white.copy(alpha = 0.17f),
                Modifier.fillMaxWidth().padding(top = 32.dp).height(30.dp), r.index - 1, white,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Ring ${r.index} of ${r.count}", Modifier.weight(1f), color = white.copy(alpha = 0.8f))
                Text(r.nextAt?.let { "Next ${Format.time(ctx, it)}" } ?: "The last one", color = white.copy(alpha = 0.8f))
            }
        }
        Spacer(Modifier.weight(1f))
        val big = Modifier.fillMaxWidth().height(104.dp)
        val small = Modifier.fillMaxWidth().padding(top = 12.dp).height(64.dp)
        val light = ButtonDefaults.buttonColors(white, Color(0xFF121314))
        // The biggest button is always the one that is safe to hit half asleep: another ring follows it.
        when {
            r.isTimer -> Button({ send(RingService.STOP) }, big, shape = CORNERS, colors = light) { Text("Stop", fontSize = 23.sp) }
            r.left > 0 -> {
                Button({ send(RingService.STOP) }, big, shape = CORNERS, colors = light) { Text("Stop this one", fontSize = 23.sp) }
                if (r.snoozeMin > 0) Button({ send(RingService.SNOOZE) }, small, colors = ButtonDefaults.buttonColors(white.copy(alpha = 0.16f), white)) {
                    Text("Snooze ${r.snoozeMin} min", fontSize = 18.sp, fontWeight = FontWeight.Normal)
                }
                HoldButton("I’m up: hold to stop all ${r.left} left", white, small, 1500) { send(RingService.STOP_REST) }
            }
            else -> {
                if (r.snoozeMin > 0) Button({ send(RingService.SNOOZE) }, big, shape = CORNERS, colors = light) { Text("Snooze ${r.snoozeMin} min", fontSize = 23.sp) }
                HoldButton("I’m up: hold to stop", white, if (r.snoozeMin > 0) small else big, 800) { send(RingService.STOP) }
            }
        }
    }
}

private val CORNERS = RoundedCornerShape(36.dp)

/** Needs a deliberate hold, so a sleepy tap cannot cancel the rest of the morning. */
@Composable
private fun HoldButton(text: String, ink: Color, modifier: Modifier, holdMs: Int, onHeld: () -> Unit) {
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier.clip(CORNERS).background(ink.copy(alpha = 0.10f))
            .drawBehind { drawRect(ink.copy(alpha = 0.35f), size = Size(size.width * fill.value, size.height)) }
            .semantics(mergeDescendants = true) { onClick(text) { onHeld(); true } }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch { fill.animateTo(1f, tween(holdMs, easing = LinearEasing)); onHeld() }
                    tryAwaitRelease()
                    if (job.isActive) { job.cancel(); scope.launch { fill.animateTo(0f) } }
                })
            },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ink, fontSize = 17.sp) }
}
