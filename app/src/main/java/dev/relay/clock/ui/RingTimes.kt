package dev.relay.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.Format

/**
 * Every ring of a series on one line, with some of the times below it: the first, the last, the [next] one
 * and as many evenly spread ones between as fit. After the line stands what the chosen ending doesn't say: the end time after a
 * count, otherwise the number of rings. A tap lists every time.
 */
@Composable
fun RingTimes(rings: List<Long>, next: Long, a: Alarm, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val count = Format.count(rings.size, "ring")
    val result = if (a.byCount) Format.time(ctx, rings.last()) else count
    val coming = rings.indexOf(next)
    val small = MaterialTheme.typography.bodySmall.copy(color = c.onSurfaceVariant, fontSize = 13.sp, fontFeatureSettings = "tnum")
    val measure = rememberTextMeasurer(cacheSize = 64)
    val times = remember(rings, coming, small, c) {
        rings.mapIndexed { i, t -> measure.measure(Format.short(ctx, t), if (i == coming) small.copy(color = c.primary, fontWeight = FontWeight.Bold) else small, softWrap = false) }
    }
    Row(
        modifier.fillMaxWidth().clickable(onClickLabel = "Show every ring time") { open = true }.padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$count, ${Format.time(ctx, rings.first())} to ${Format.time(ctx, rings.last())}, next ${Format.time(ctx, next)}" },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val high = with(LocalDensity.current) { times[0].size.height.toDp() }
        Column(Modifier.weight(1f)) {
            val span = (rings.last() - rings.first()).coerceAtLeast(1).toFloat()
            val at = rings.map { (it - rings.first()) / span }
            Strip(at, coming, c.primary, c.outline, c.outlineVariant, Modifier.fillMaxWidth().height(26.dp), coming, c.onSurface)
            Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(high)) {
                // Centred below its mark, but never past the ends of the line.
                val left = times.mapIndexed { i, t -> (size.width * at[i] - t.size.width / 2f).coerceIn(0f, (size.width - t.size.width).coerceAtLeast(0f)) }
                val gap = 12.dp.toPx()
                fun fits(i: Int, j: Int) = left[i] + times[i].size.width + gap <= left[j] || left[j] + times[j].size.width + gap <= left[i]
                val even = (rings.size downTo 2).map { n -> List(n) { it * rings.lastIndex / (n - 1) } }
                    .firstOrNull { it.zipWithNext().all { (i, j) -> fits(i, j) } } ?: listOf(0)
                // The next ring matters most, so it takes the place of any it would touch.
                (if (coming < 0 || coming in even) even else even.filter { fits(it, coming) } + coming).forEach { drawText(times[it], topLeft = Offset(left[it], 0f)) }
            }
        }
        Box(Modifier.heightIn(min = 26.dp), Alignment.Center) { Text(result, color = c.primary, maxLines = 1, style = MaterialTheme.typography.titleMedium) }
    }
    if (open) AlertDialog(
        { open = false }, title = { Text("$count, ${Format.dayOf(rings.first())}") }, confirmButton = { TextButton({ open = false }) { Text("OK") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (a.gapMin != a.gapMax) Text("Random gaps change every day.", Modifier.padding(bottom = 12.dp))
                rings.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        repeat(3) { i -> Text(row.getOrNull(i)?.let { Format.time(ctx, it) }.orEmpty(), Modifier.weight(1f), color = c.onSurface, style = Digits) }
                    }
                }
            }
        },
    )
}

/** Rings to scale, each at 0 to 1 along the line. Those before [done] have passed, and [current] stands out: it rings now or next. */
@Composable
fun Strip(at: List<Float>, done: Int, ink: Color, faded: Color, line: Color, modifier: Modifier, current: Int = -1, mark: Color = ink) =
    Canvas(modifier.semantics { contentDescription = Format.count(at.size, "ring") }) {
        val pad = 3.dp.toPx()
        val w = size.width - pad * 2
        val thick = minOf(4.dp.toPx(), w / at.size.coerceAtLeast(1) * 0.5f) // stays apart when there is little room
        drawLine(line, Offset(pad, center.y), Offset(size.width - pad, center.y), 2.dp.toPx())
        at.forEachIndexed { i, part ->
            val x = pad + w * part
            val h = size.height * if (i == current) 0.48f else if (i < done) 0.18f else if (current >= 0) 0.3f else 0.41f
            drawLine(if (i == current) mark else if (i < done) faded else ink, Offset(x, center.y - h), Offset(x, center.y + h), if (i == current) thick * 1.5f else thick, StrokeCap.Round)
        }
    }
