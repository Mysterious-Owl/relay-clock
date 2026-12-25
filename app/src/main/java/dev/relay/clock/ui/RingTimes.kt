package dev.relay.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.Format

/**
 * Every ring of a series on one line, drawn to scale, with its time written upwards below it.
 * When the times would overlap only some are written; the first and last always are. After the last ring
 * stands what the chosen ending doesn't say: the end time when [byCount], otherwise the number of rings.
 */
@Composable
fun RingTimes(rings: List<Long>, byCount: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val measure = rememberTextMeasurer(cacheSize = 64)
    val small = MaterialTheme.typography.bodySmall.copy(color = c.onSurfaceVariant, fontSize = 12.sp, fontFeatureSettings = "tnum")
    val times = remember(rings, small) { rings.map { measure.measure(Format.time(ctx, it), small, softWrap = false) } }
    val end = if (byCount) Format.time(ctx, rings.last()) else "${rings.size}"
    val result = remember(end, small, c) { measure.measure(end, small.copy(color = c.primary, fontSize = 15.sp), softWrap = false) }
    val textLength = with(LocalDensity.current) { times.maxOf { it.size.width }.toDp() }
    val tick = 18.dp
    Canvas(modifier.fillMaxWidth().height(tick + 6.dp + textLength).semantics {
        contentDescription = "${Format.count(rings.size, "ring")}, ${Format.time(ctx, rings.first())} to ${Format.time(ctx, rings.last())}"
    }) {
        val thick = times[0].size.height.toFloat()
        val left = thick / 2
        val right = size.width - result.size.width - 10.dp.toPx()
        val span = (rings.last() - rings.first()).coerceAtLeast(1).toFloat()
        val x = rings.map { if (rings.size == 1) left else left + (right - left) * ((it - rings.first()) / span) }
        val middle = tick.toPx() / 2
        val mark = minOf(4.dp.toPx(), (right - left) / rings.size * 0.5f)
        drawLine(c.outlineVariant, Offset(left, middle), Offset(x.last(), middle), 2.dp.toPx())
        var free = 0f // where the next label may start
        x.forEachIndexed { i, at ->
            drawLine(c.primary, Offset(at, mark / 2), Offset(at, tick.toPx() - mark / 2), mark, StrokeCap.Round)
            val last = i == x.lastIndex
            if (last || at - thick / 2 >= free && x.last() - at >= thick) {
                free = at + thick / 2
                val pivot = Offset(at, tick.toPx() + 6.dp.toPx())
                rotate(-90f, pivot) { drawText(times[i], topLeft = pivot - Offset(times[i].size.width.toFloat(), thick / 2)) }
            }
        }
        drawText(result, topLeft = Offset(x.last() + 10.dp.toPx(), middle - result.size.height / 2f))
    }
}
