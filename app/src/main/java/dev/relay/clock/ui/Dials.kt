package dev.relay.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin

/** Point on a circle; [turn] is 0 at twelve o'clock and 1 after a full turn clockwise. */
private fun DrawScope.at(turn: Float, radius: Float): Offset {
    val a = (turn * 2 * Math.PI - Math.PI / 2).toFloat()
    return Offset(center.x + radius * cos(a), center.y + radius * sin(a))
}

@Composable
private fun Dial(size: Dp, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.size(size).shadow(16.dp, CircleShape, ambientColor = c.primary, spotColor = c.primary).background(c.surfaceContainer, CircleShape),
        contentAlignment = Alignment.Center, content = content,
    )
}

/** An analogue clock. The time is also written below it, so screen readers skip this. */
@Composable
fun ClockFace(time: LocalTime, size: Dp, modifier: Modifier = Modifier) = Dial(size, modifier.clearAndSetSemantics { }) {
    val c = MaterialTheme.colorScheme
    val measure = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val r = this.size.minDimension / 2
        for (h in 0 until 12) if (h % 3 != 0) drawLine(c.outline, at(h / 12f, r * 0.84f), at(h / 12f, r * 0.9f), 2.dp.toPx(), StrokeCap.Round)
        listOf("12", "3", "6", "9").forEachIndexed { i, n ->
            val text = measure.measure(n, TextStyle(color = c.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Medium))
            drawText(text, topLeft = at(i / 4f, r * 0.83f) - Offset(text.size.width / 2f, text.size.height / 2f))
        }
        val minutes = time.minute + time.second / 60f
        drawLine(c.onSurface, center, at((time.hour % 12 + minutes / 60) / 12, r * 0.44f), 5.dp.toPx(), StrokeCap.Round)
        drawLine(c.onSurface, center, at(minutes / 60, r * 0.64f), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(c.primary, 5.dp.toPx())
        drawCircle(c.primary, 4.dp.toPx(), at(time.second / 60f, r * 0.7f))
    }
}

/** Ring of dots with one that goes round once a minute, around the stopwatch's digits. */
@Composable
fun StopwatchFace(ms: Long, size: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Dial(size, modifier) {
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        val r = this.size.minDimension / 2 * 0.9f
        for (i in 0 until 60) drawCircle(if (i % 5 == 0) c.outline else c.outlineVariant, (if (i % 5 == 0) 1.8f else 1.2f).dp.toPx(), at(i / 60f, r))
        if (ms > 0) drawCircle(c.primary, 5.dp.toPx(), at(ms % 60_000 / 60_000f, r))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
}
