package dev.relay.clock.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

val CARD = RoundedCornerShape(24.dp)

@Composable
fun Card(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.fillMaxWidth(), shape = CARD, color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Column(Modifier.animateContentSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        if (title != null) Text(title, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/** A card that can be ticked by long press. */
@Composable
fun SelectableCard(selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = CARD
    val c = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth().semantics { this.selected = selected }, shape = shape, color = animateColorAsState(if (selected || highlight) c.secondaryContainer else c.surfaceContainer, label = "card").value,
        border = if (selected) BorderStroke(2.dp, c.primary) else null,
    ) {
        Column(
            Modifier.clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select").animateContentSize().padding(horizontal = 18.dp, vertical = 14.dp),
            content = content,
        )
    }
}

/** Screen with a back arrow and a large title. */
@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title, Modifier.padding(start = 4.dp), fontSize = 24.sp, style = Digits)
        }
        content()
    }
}

/** Covers the header while things are selected by long press, and stays put when the list scrolls. */
@Composable
fun BoxScope.SelectionBar(count: Int, total: Int, onAll: () -> Unit, onClose: () -> Unit, onDelete: () -> Unit, extra: @Composable RowScope.() -> Unit = {}) {
    var confirm by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(100.dp).background(Brush.verticalGradient(0.8f to MaterialTheme.colorScheme.background, 1f to Color.Transparent)).pointerInput(Unit) { detectTapGestures { } })
    Surface(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 12.dp), shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Default.Close, "Stop selecting") }
            Text("$count", Modifier.weight(1f).semantics { contentDescription = "$count selected" }, style = MaterialTheme.typography.titleLarge)
            if (count < total) Plain("All", onAll)
            extra()
            IconButton({ confirm = true }) { Icon(Icons.Default.Delete, "Delete selected") }
        }
    }
    if (confirm) AlertDialog(
        { confirm = false }, title = { Text(if (count == 1) "Delete this item?" else "Delete $count items?") },
        confirmButton = { TextButton({ confirm = false; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

/** The secondary button: grey, so only the main one has colour. */
@Composable
fun GreyButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Button(
    onClick, modifier, contentPadding = PaddingValues(horizontal = 16.dp), content = content,
    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
)

@Composable
fun Plain(text: String, onClick: () -> Unit) =
    TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text(text) }

@Composable
fun Toggle(text: String, on: Boolean, detail: String? = null, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).heightIn(min = 52.dp).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(text)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null, colors = switchColors())
}

@Composable
fun switchColors() = SwitchDefaults.colors(uncheckedBorderColor = Color.Transparent)

@Composable
fun LinkRow(text: String, detail: String? = null, icon: ImageVector? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).heightIn(min = 52.dp).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
        Text(text)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Options(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { (value, text) -> FilterChip(selected == value, { onSelect(value) }, { Text(text) }, shape = CircleShape) }
}

/** Keeps a wheel's leftover movement from scrolling the page around it. */
private object KeepScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/** Height of the value in a [Tile], the same for a time and for a number that slides. */
val TILE_VALUE = 58.sp

/** A number chosen by sliding up and down. [large] is for a time, where the digits themselves are the display.
 * The edges of the numbers above and below show that it slides, and a tap opens [NumberDialog], unless it is [tall].
 * [tile] is as high and wide as [TILE_VALUE], to take the place of a time. */
@Composable
fun NumberWheel(
    label: String, value: Int, range: IntRange, modifier: Modifier = Modifier, large: Boolean = false, tall: Boolean = false, tile: Boolean = false, shown: (Int) -> String = { "$it" }, set: (Int) -> Unit,
) {
    val rowHeight = with(LocalDensity.current) { (if (tall) 36.sp else if (large) 50.sp else if (tile) 34.sp else 26.sp).toDp() }
    val height = if (tall) rowHeight * 3 else rowHeight * 1.72f // a fifth of each neighbour
    var open by remember { mutableStateOf(false) }
    val list = rememberLazyListState((value - range.first).coerceIn(0, range.last - range.first))
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    val send by rememberUpdatedState(set)
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx() }
    val centre by remember(range) {
        derivedStateOf { (range.first + list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0).coerceIn(range) }
    }
    // Changed from outside, such as the longest gap being pushed up by the shortest.
    LaunchedEffect(value) { if (value != centre && value in range) list.scrollToItem(value - range.first) }
    LaunchedEffect(range) {
        snapshotFlow { centre }.collect {
            if (it != current) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                send(it)
            }
        }
    }
    Box(
        modifier.width(104.dp).height(height).clipToBounds().clearAndSetSemantics {
            contentDescription = label
            stateDescription = shown(value)
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), (range.last - range.first - 1).coerceAtLeast(0))
            setProgress { v -> send(v.roundToInt().coerceIn(range)); true }
            if (!tall) onClick("Enter a value") { open = true; true }
        }.then(if (tall) Modifier else Modifier.clickable(null, null) { open = true }),
        contentAlignment = Alignment.Center,
    ) {
        if (!large && !tile) Box(Modifier.fillMaxWidth().height(if (tall) rowHeight else rowHeight * 1.2f).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer))
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(KeepScroll), list, contentPadding = PaddingValues(vertical = (height - rowHeight) / 2),
            flingBehavior = rememberSnapFlingBehavior(list),
        ) {
            items(range.last - range.first + 1) { i ->
                val on = range.first + i == centre
                Box(Modifier.fillMaxWidth().height(rowHeight)
                    .then(if (tall) Modifier.clickable(null, null) { scope.launch { list.animateScrollToItem(i) } } else Modifier), contentAlignment = Alignment.Center) {
                    Text(
                        shown(range.first + i), style = Ticking, fontSize = if (large) (if (on) 48.sp else 36.sp) else if (tile) (if (on) 32.sp else 24.sp) else if (on) 20.sp else 16.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                        color = if (on) (if (large || tile) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
    if (open) NumberDialog(label, value, range, shown, { open = false }) { open = false; send(it) }
}

/** The same number with more room: typed in, or chosen on a taller wheel. */
@Composable
fun NumberDialog(label: String, initial: Int, range: IntRange, shown: (Int) -> String, onDismiss: () -> Unit, onDone: (Int) -> Unit) {
    var value by remember { mutableIntStateOf(initial) }
    var typed by remember { mutableStateOf("") } // only while the field is in use; empty means [value]
    var typing by remember { mutableStateOf(false) }
    val valid = typed.isEmpty() || typed.toIntOrNull() in range
    AlertDialog(
        onDismiss, title = { Text(label) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                val centred = LocalTextStyle.current.copy(fontSize = 22.sp, textAlign = TextAlign.Center)
                OutlinedTextField(
                    if (typing) typed else "$value",
                    { text ->
                        typed = text.filter(Char::isDigit).take(2)
                        typed.toIntOrNull()?.takeIf { it in range }?.let { value = it }
                    },
                    Modifier.width(140.dp).onFocusChanged { typing = it.isFocused; typed = "" }.semantics { contentDescription = label },
                    textStyle = centred, singleLine = true, isError = !valid, shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("$value", Modifier.fillMaxWidth(), style = centred) },
                    supportingText = { Text("${range.first} to ${shown(range.last)}", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { if (valid) onDone(value) },
                )
                Spacer(Modifier.height(12.dp))
                NumberWheel(label, value, range, tall = true, shown = shown) { value = it; typed = "" }
            }
        },
        confirmButton = { TextButton({ onDone(value) }, enabled = valid) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NumberRow(label: String, value: Int, range: IntRange, shown: (Int) -> String = { "$it" }, set: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        NumberWheel(label, value, range, shown = shown, set = set)
    }

/** Calendar for picking any number of dates, from today on. */
@Composable
fun DatesDialog(initial: Set<Long>, onDismiss: () -> Unit, onDone: (Set<Long>) -> Unit) {
    val today = LocalDate.now()
    val locale = LocalConfiguration.current.locales[0]
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    var picked by remember { mutableStateOf(initial.filter { it >= today.toEpochDay() }.toSet()) }
    var month by remember { mutableStateOf(YearMonth.from(picked.minOrNull()?.let(LocalDate::ofEpochDay) ?: today)) }
    val c = MaterialTheme.colorScheme
    AlertDialog(
        onDismiss, title = { Text(if (picked.isEmpty()) "Pick dates" else "${picked.size} picked") },
        confirmButton = { TextButton({ onDone(picked) }) { Text("Done") } },
        dismissButton = { Row { if (picked.isNotEmpty()) TextButton({ picked = emptySet() }) { Text("Clear") }; TextButton(onDismiss) { Text("Cancel") } } },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ month = month.minusMonths(1) }, enabled = month > YearMonth.from(today)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    IconButton({ month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
                }
                Row { repeat(7) { Text(firstDay.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, color = c.onSurfaceVariant) } }
                val blanks = Math.floorMod(month.atDay(1).dayOfWeek.value - firstDay.value, 7)
                repeat(6) { week ->
                    Row {
                        repeat(7) { day ->
                            val n = week * 7 + day - blanks + 1
                            if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(44.dp)) else {
                                val date = month.atDay(n)
                                val id = date.toEpochDay()
                                val on = id in picked
                                val past = date < today
                                Box(
                                    Modifier.weight(1f).height(44.dp).padding(2.dp).clip(CircleShape).background(if (on) c.primary else c.surfaceContainerHigh.copy(alpha = 0f))
                                        .toggleable(on, enabled = !past, role = Role.Checkbox) { picked = if (on) picked - id else picked + id },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("$n", color = when { on -> c.onPrimary; past -> c.outline.copy(alpha = 0.6f); date == today -> c.primary; else -> c.onSurface })
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Name") }, shape = RoundedCornerShape(16.dp)) },
        confirmButton = { TextButton({ onSave(name.trim().ifEmpty { initial }) }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
