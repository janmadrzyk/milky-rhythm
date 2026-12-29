package dev.milkyrhythm.journal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val hourColumnWidth = 38.dp
private val hourHeight = 42.dp
private val timelineInset = 13.dp
private val timelineSpan = hourHeight * 24
private val timelineHeight = timelineSpan + timelineInset * 2
private val columns = listOf(
    TimelineLane.Pee, TimelineLane.Poo, TimelineLane.Breastfeeding, TimelineLane.Supplement, TimelineLane.Pumping, TimelineLane.Other,
)
private val laneColors = mapOf(
    TimelineLane.Pee to Color(DailySeries.Pee.argb),
    TimelineLane.Poo to Color(DailySeries.Poo.argb),
    TimelineLane.Breastfeeding to Color(DailySeries.Breastfeeding.argb),
    TimelineLane.Supplement to Color(0xFF645762),
    TimelineLane.Pumping to Color(DailySeries.Pumping.argb),
    TimelineLane.Other to Color(0xFF9A435B),
)

private fun TimelineMilk.color(night: Boolean): Color = when (this) {
    TimelineMilk.Expressed -> Color(DailySeries.SupplementedExpressed.argb)
    TimelineMilk.Formula -> Color(DailySeries.Formula.argb)
    TimelineMilk.Unknown -> laneColors.getValue(TimelineLane.Supplement).chartInk(night)
}

private fun Color.chartLabel(night: Boolean): Color =
    if (!night && luminance() > 0.25f) lerp(this, Color.Black, 0.50f) else this

private data class TimelineSelection(val lane: TimelineLane, val ids: Set<String>)
private data class TimelineValue(val label: TextLayoutResult, val marker: Offset, val color: Color)

@Composable
internal fun TimelineScreen(
    state: JournalState,
    back: (() -> Unit)?,
    toggleLayer: (TimelineLayer) -> Unit,
    openEntry: (String) -> Unit,
    editEntry: (String) -> Unit,
    deleteEntry: (String) -> Unit,
    newEntry: (EntryType, LocalDate) -> Unit,
    clearFocus: (String) -> Unit,
) {
    val zone = requireNotNull(state.zone)
    val now by produceState(Instant.now()) {
        while (true) {
            value = Instant.now()
            delay(60_000L - Math.floorMod(value.toEpochMilli(), 60_000L))
        }
    }
    val today = now.atZone(zone).toLocalDate()
    val latestDate = remember(state.entries, today, zone) {
        state.entries.asSequence().filter { it.type != EntryType.Weight }
            .map { it.endInstant?.atZone(zone)?.toLocalDate() ?: it.date }.maxOrNull()?.coerceAtLeast(today) ?: today
    }
    val lanes = columns.filter { it.layer !in state.hiddenTimelineLayers }

    key(zone, state.timelineSession) {
        val focus = state.timelineFocus
        var index by rememberSaveable { mutableLongStateOf((focus?.date ?: today).toEpochDay()) }
        var initiallyPositioned by rememberSaveable { mutableStateOf(false) }
        val date = focus?.date ?: LocalDate.ofEpochDay(index)
        val day = remember(date, zone) { TimelineDay(date, zone) }
        val byLane = remember(state.entries, lanes, day) { lanes.associateWith { day.events(state.entries, it) } }
        var selection by remember(date) { mutableStateOf<TimelineSelection?>(null) }
        val selected = selection?.let { chosen ->
            byLane[chosen.lane].orEmpty().filter { it.entry.id in chosen.ids }
        }.orEmpty()
        val withoutTime = byLane.mapValues { (_, events) -> events.filter { it.time == null } }.filterValues { it.isNotEmpty() }
        val list = rememberLazyListState()
        val density = LocalDensity.current
        val emphasis = remember { Animatable(0f) }
        val targetEvent = focus?.let { target ->
            byLane.values.asSequence().flatten().firstOrNull {
                it.entry.id == target.entryId && it.entry.date == target.date && it.entry.instant == target.instant
            }
        }
        val nowFraction = day.currentTimeFraction(now)
        val hasTimedEvents = byLane.values.any { events -> events.any { it.time != null } }
        val showPlot = lanes.isNotEmpty() && (nowFraction != null || hasTimedEvents)
        val latestToday = remember(byLane, today) {
            byLane.values.asSequence().flatten().filter { it.entry.date == today }.mapNotNull { it.dayFraction }.maxOrNull()
        }
        suspend fun scrollToTime(fraction: Float) {
            val viewport = snapshotFlow { list.layoutInfo.viewportSize.height }.first { it > 0 }
            val target = with(density) { (timelineInset + timelineSpan * fraction).toPx() }
            list.scrollToItem(3, (target - viewport * 0.47f).roundToInt())
        }
        val historyAvailable = state.historyLoaded || state.entries.isNotEmpty()
        LaunchedEffect(initiallyPositioned, focus, historyAvailable, latestToday) {
            if (initiallyPositioned || focus != null || !historyAvailable) return@LaunchedEffect
            latestToday?.let { scrollToTime(it) }
            initiallyPositioned = true
        }
        LaunchedEffect(list) {
            list.interactionSource.interactions.collect { if (it is DragInteraction.Start) initiallyPositioned = true }
        }
        LaunchedEffect(focus?.entryId) {
            if (focus != null) {
                index = focus.date.toEpochDay()
                initiallyPositioned = true
            }
        }
        LaunchedEffect(focus, targetEvent?.entry?.id, targetEvent?.dayFraction) {
            emphasis.snapTo(0f)
            if (focus == null || targetEvent == null) return@LaunchedEffect
            val fraction = targetEvent.dayFraction
            if (fraction == null) list.scrollToItem(0) else scrollToTime(fraction)
            emphasis.snapTo(1f)
            delay(1500)
            emphasis.animateTo(0f, tween(durationMillis = 500))
            clearFocus(focus.entryId)
        }
        val select = { lane: TimelineLane, events: List<TimelineEvent> ->
            selection = TimelineSelection(lane, events.mapTo(mutableSetOf()) { it.entry.id })
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (back != null) {
                    TextButton(onClick = back, modifier = Modifier.padding(start = 16.dp)) { Text(JournalMessage.Back.text()) }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                ) {
                    item { Box(Modifier.padding(horizontal = 8.dp)) { ScreenTitle(JournalMessage.Timeline.text(), syncState = state) } }
                    stickyHeader {
                        TimelineHeader(date, latestDate, lanes, { layer ->
                            initiallyPositioned = true
                            toggleLayer(layer)
                        }) {
                            initiallyPositioned = true
                            index = it.toEpochDay()
                            focus?.let { clearFocus(it.entryId) }
                        }
                    }
                    item {
                        when {
                            !historyAvailable -> Text(JournalMessage.HistoryNotLoaded.text(), Modifier.padding(12.dp))
                            lanes.isEmpty() -> Text(JournalMessage.SelectAnIconToShowIts.text(), Modifier.padding(12.dp))
                            byLane.values.all { it.isEmpty() } -> Text(JournalMessage.NoEventsInTheVisibleColumns.text(), Modifier.padding(12.dp))
                            withoutTime.isNotEmpty() -> {
                                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                    Text(JournalMessage.TimeUnknown.text(), style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for ((lane, events) in withoutTime) {
                                            val highlighted = targetEvent?.time == null && events.any { it.entry.id == focus?.entryId }
                                            val tint = MaterialTheme.colorScheme.primary.copy(alpha = if (highlighted) emphasis.value * 0.22f else 0f)
                                            OutlinedButton(onClick = { select(lane, events) },
                                                modifier = Modifier.background(tint, MaterialTheme.shapes.extraLarge)) { Text(lane.label) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showPlot) {
                        item { TimelinePlot(day, nowFraction, byLane, targetEvent?.entry?.id, { emphasis.value }, select) }
                        item { TimelineLegend() }
                    }
                }
            }
            TimelineAddEntry(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { newEntry(it, date) }
        }
        if (selected.isNotEmpty()) {
            TimelineDetails(
                selected, zone, dismiss = { selection = null },
                open = { entry ->
                    selection = null
                    openEntry(entry)
                },
                edit = { entry ->
                    selection = null
                    editEntry(entry)
                },
                delete = { entry ->
                    selection = null
                    deleteEntry(entry)
                },
            )
        }
    }
}

@Composable
private fun TimelineAddEntry(modifier: Modifier, newEntry: (EntryType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        AddEntryButton(JournalMessage.AddEntry.text()) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (type in EntryType.entries) {
                DropdownMenuItem(
                    text = { FeatureLabel(type.featureArt, type.label, size = 26.dp) },
                    onClick = {
                        expanded = false
                        newEntry(type)
                    },
                )
            }
        }
    }
}

@Composable
internal fun AddEntryButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick, modifier = modifier.semantics { contentDescription = label }) {
        Text("+", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun TimelineHeader(
    date: LocalDate,
    latestDate: LocalDate,
    lanes: List<TimelineLane>,
    toggleLayer: (TimelineLayer) -> Unit,
    selectDate: (LocalDate) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(top = 4.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DayArrow("‹", JournalMessage.PreviousDay.text(), enabled = true) { selectDate(date.minusDays(1)) }
            TextButton(
                onClick = journalDatePicker(date, latestDate.coerceAtLeast(date), selectDate),
                modifier = Modifier.weight(1f).semantics { heading() },
            ) {
                Text(date.displayDate(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            DayArrow("›", JournalMessage.NextDay.text(), date < latestDate) { selectDate(date.plusDays(1)) }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(hourColumnWidth))
            for (lane in columns) {
                val enabled = lane in lanes
                val color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 2.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(color)
                        .toggleable(value = enabled, role = Role.Checkbox, onValueChange = { toggleLayer(lane.layer) })
                        .semantics { contentDescription = lane.label },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(lane.featureArt), null, Modifier.size(36.dp).alpha(if (enabled) 1f else 0.4f))
                }
            }
        }
    }
}

@Composable
private fun DayArrow(symbol: String, description: String, enabled: Boolean, change: () -> Unit) {
    IconButton(onClick = change, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        Text(symbol, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun TimelineLegend() {
    val night = LocalJournalNight.current
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.labelSmall
    Column(
        Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(JournalMessage.EventMarkerLegend.text(), style = style)
            Text(JournalMessage.DurationMarkerLegend.text(), style = style)
            FeatureLabel(R.drawable.ic_feature_calendar, JournalMessage.Calendar.text(), size = 15.dp, style = style)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.size(9.dp, 11.dp)) { drawNoteIcon(ink, Offset(1.dp.toPx(), 1.dp.toPx())) }
                Text(JournalMessage.Note.text(), style = style)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (part in listOf(JournalMessage.Diapers.text(), JournalMessage.SmallDiaperMarker.text(), JournalMessage.MediumDiaperMarker.text(), JournalMessage.LargeDiaperMarker.text(), JournalMessage.UnspecifiedDiaperMarker.text(), JournalMessage.EmptyDiaperMarker.text())) {
                Text(part, style = style)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(JournalMessage.SupplementalFeeding.text(), style = style)
            for (milk in TimelineMilk.entries) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(7.dp).background(milk.color(night), MaterialTheme.shapes.extraSmall))
                    Text(milk.label, style = style)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(JournalMessage.Pumping.text(), style = style)
            for (device in PumpDevice.entries) Text("${device.marker} ${device.label}", style = style)
        }
    }
}

private fun DrawScope.drawNoteIcon(color: Color, topLeft: Offset) {
    val width = 7.dp.toPx()
    val stroke = 0.9.dp.toPx()
    drawRect(color, topLeft, Size(width, 9.dp.toPx()), style = Stroke(stroke))
    for (line in listOf(3.dp, 5.5.dp)) {
        val y = topLeft.y + line.toPx()
        drawLine(color, Offset(topLeft.x + 1.5.dp.toPx(), y), Offset(topLeft.x + width - 1.5.dp.toPx(), y), stroke)
    }
}

@Composable
private fun TimelinePlot(
    day: TimelineDay,
    nowFraction: Float?,
    events: Map<TimelineLane, List<TimelineEvent>>,
    focusId: String?,
    emphasis: () -> Float,
    select: (TimelineLane, List<TimelineEvent>) -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().height(timelineHeight).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        TimelineGrid(day, nowFraction)
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.width(hourColumnWidth))
            for (lane in columns) {
                TimelineLaneColumn(lane, events[lane].orEmpty(), Modifier.weight(1f), focusId, emphasis) { select(lane, it) }
            }
        }
    }
}

@Composable
private fun TimelineGrid(day: TimelineDay, nowFraction: Float?) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val grid = scheme.outlineVariant.copy(alpha = 0.8f)
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val x0 = hourColumnWidth.toPx()
        val width = (size.width - x0) / columns.size
        val top = timelineInset.toPx()
        for (index in 0..columns.size) {
            val x = x0 + index * width
            drawLine(grid, Offset(x, top), Offset(x, top + timelineSpan.toPx()), 1.dp.toPx())
        }
        for ((fraction, time) in day.ticks) {
            val y = top + fraction * timelineSpan.toPx()
            val label = measurer.measure(time, style)
            drawText(label, topLeft = Offset(x0 - label.size.width - 4.dp.toPx(), y - label.size.height / 2f))
            val line = if (time.take(2).toInt() % 2 == 0) grid else grid.copy(alpha = 0.45f)
            drawLine(line, Offset(x0, y), Offset(size.width, y), 1.dp.toPx())
        }
        if (nowFraction != null) {
            val y = top + nowFraction * timelineSpan.toPx()
            drawLine(scheme.primary.copy(alpha = 0.7f), Offset(x0, y), Offset(size.width, y), 1.dp.toPx())
        }
    }
}

@Composable
private fun TimelineLaneColumn(
    lane: TimelineLane,
    events: List<TimelineEvent>,
    modifier: Modifier,
    focusId: String?,
    emphasis: () -> Float,
    select: (List<TimelineEvent>) -> Unit,
) {
    val night = LocalJournalNight.current
    val diaper = lane.diaperField != null
    val color = laneColors.getValue(lane).chartInk(night && !diaper)
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val onMarker = MaterialTheme.colorScheme.surfaceContainerLow
    val glow = MaterialTheme.colorScheme.primary
    val calendarIcon = painterResource(R.drawable.ic_feature_calendar)
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(color = if (diaper) outline else color)
    val valueStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
    val groups = remember(events) {
        timelineMarkerGroups(events, timelineInset.value, timelineSpan.value, 26f)
    }
    val visible = remember(events, focusId) {
        val timed = events.filter { it.position != null }
        if (lane.diaperField == null) timed else timed.distinctBy {
            Triple(it.position, it.glyph, it.entry.id.takeIf { id -> id == focusId || it.notes.isNotEmpty() })
        }
    }
    Box(modifier.fillMaxHeight()) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val shift = minOf(13.dp.toPx(), size.width / 3.5f)
            val labelX = minOf((if (lane == TimelineLane.Pumping) 18 else 14).dp.toPx(), size.width * 0.40f)
            val tracks = if (lane == TimelineLane.Other) floatArrayOf(center.x, center.x - shift, center.x + shift)
                else if (lane == TimelineLane.Pumping) floatArrayOf(7.dp.toPx(), labelX * 0.75f)
                else if (lane.diaperField == null) floatArrayOf(labelX * 0.42f, labelX * 0.77f, labelX * 0.3f)
                else floatArrayOf(center.x, center.x - shift, center.x + shift)
            val lastMarker = FloatArray(tracks.size) { Float.NEGATIVE_INFINITY }
            val values = mutableListOf<TimelineValue>()
            val availableWidth = (size.width - labelX - 1.dp.toPx()).toInt().coerceAtLeast(1)
            for (event in visible) {
                val position = requireNotNull(event.position)
                val y = timelineInset.toPx() + position.start * timelineSpan.toPx()
                val endY = timelineInset.toPx() + position.endInclusive * timelineSpan.toPx()
                val track = lastMarker.indexOfFirst { y - it >= 12.dp.toPx() }.takeIf { it >= 0 }
                    ?: tracks.indices.minBy { lastMarker[it] }
                lastMarker[track] = maxOf(lastMarker[track], endY)
                val x = tracks[track]
                val markerColor = event.milk?.color(night) ?: color
                if (event.entry.id == focusId) {
                    val opacity = emphasis()
                    val origin = Offset(x, y)
                    for ((width, alpha) in listOf(22.dp to 0.13f, 15.dp to 0.24f)) {
                        val tint = glow.copy(alpha = opacity * alpha)
                        if (endY > y) drawLine(tint, origin, Offset(x, endY), width.toPx(), cap = StrokeCap.Round)
                        else drawCircle(tint, width.toPx() / 2f, origin)
                    }
                }
                val split = event.splitAmounts
                val plotLabel = if (split.isEmpty()) event.plotLabel?.let { AnnotatedString(it) } else buildAnnotatedString {
                    split.forEachIndexed { index, (kind, amount) ->
                        if (index > 0) append('\n')
                        withStyle(SpanStyle(color = kind.color(night).chartLabel(night))) { append(amount) }
                    }
                }
                plotLabel?.let { value ->
                    val style = valueStyle.copy(color = markerColor.chartLabel(night))
                    val regular = measurer.measure(value, style)
                    val label = if (regular.size.width <= availableWidth) regular else measurer.measure(
                        value, style.copy(fontSize = 9.sp), constraints = Constraints(maxWidth = availableWidth),
                    )
                    values.add(TimelineValue(label, Offset(x, (y + endY) / 2f), markerColor))
                }
                when {
                    event.end != null -> {
                        drawLine(markerColor, Offset(x, y), Offset(x, endY), 4.dp.toPx())
                        val cap = 3.5.dp.toPx()
                        drawLine(markerColor, Offset(x - cap, y), Offset(x + cap, y), 1.5.dp.toPx())
                        drawLine(markerColor, Offset(x - cap, endY), Offset(x + cap, endY), 1.5.dp.toPx())
                    }
                    lane == TimelineLane.Pumping || event.entry.type == EntryType.Calendar -> Unit
                    lane.diaperField == null -> {
                        if (split.size == 2 || (event.milk != null && event.milk != TimelineMilk.Unknown)) {
                            drawCircle(outline, 3.6.dp.toPx(), Offset(x, y))
                        }
                        if (split.size == 2) {
                            val radius = 3.dp.toPx()
                            split.forEachIndexed { index, (kind, _) ->
                                drawArc(kind.color(night), 90f + index * 180f, 180f, true,
                                    topLeft = Offset(x - radius, y - radius), size = Size(radius * 2, radius * 2))
                            }
                        } else {
                            drawCircle(markerColor, 3.dp.toPx(), Offset(x, y))
                        }
                    }
                    event.glyph == "?" || event.entry.isEmptyDiaper -> {
                        val label = measurer.measure(event.glyph, style)
                        drawText(label, topLeft = Offset(x - label.size.width / 2f, y - label.size.height / 2f))
                    }
                    else -> repeat(event.glyph.length) { index ->
                        val dot = x + (index - (event.glyph.length - 1) / 2f) * 5.5.dp.toPx()
                        drawCircle(outline, 2.6.dp.toPx(), Offset(dot, y))
                        drawCircle(color, 2.05.dp.toPx(), Offset(dot, y))
                    }
                }
                if (event.entry.type == EntryType.Calendar) {
                    val side = 15.dp.toPx()
                    translate(x - side / 2f, y - side / 2f) {
                        with(calendarIcon) { draw(Size(side, side)) }
                    }
                }
                if (lane == TimelineLane.Pumping) {
                    val device = event.pumpDevice
                    val radius = 6.dp.toPx()
                    when (device) {
                        PumpDevice.Medela -> drawCircle(markerColor, radius, Offset(x, y))
                        PumpDevice.Canpol -> drawRoundRect(markerColor, Offset(x - radius, y - radius),
                            Size(2 * radius, 2 * radius), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                        PumpDevice.Unspecified -> drawCircle(markerColor, 3.dp.toPx(), Offset(x, y))
                    }
                    if (device != PumpDevice.Unspecified) {
                        val letter = measurer.measure(device.marker, valueStyle.copy(color = onMarker, fontSize = 8.sp))
                        drawText(letter, topLeft = Offset(x - letter.size.width / 2f, y - letter.size.height / 2f))
                    }
                }
                if (event.notes.isNotEmpty()) {
                    val right = if (diaper || lane == TimelineLane.Other) size.width else labelX
                    val badgeX = (x + 4.dp.toPx()).coerceIn(1.dp.toPx(), maxOf(1.dp.toPx(), right - 8.dp.toPx()))
                    drawNoteIcon(outline, Offset(badgeX, y - 11.dp.toPx()))
                }
            }
            values.sortBy { it.marker.y }
            val tops = timelineLabelTops(values.map { it.marker.y to it.label.size.height.toFloat() }, size.height, 1.dp.toPx())
            for ((index, top) in tops.withIndex()) {
                val (label, marker, markerColor) = values[index]
                val labelCenter = top + label.size.height / 2f
                if (kotlin.math.abs(labelCenter - marker.y) > 2.dp.toPx()) {
                    drawLine(markerColor.copy(alpha = 0.65f), marker, Offset(labelX - 1.dp.toPx(), labelCenter), 1.dp.toPx())
                }
                drawText(label, topLeft = Offset(labelX, top))
            }
        }
        for (group in groups) {
            val first = group.events.first()
            val last = group.events.last()
            val hours = if (group.events.size == 1) first.intervalLabel()
                else listOfNotNull(first.time, last.time).map { it.format(timeFormat) }.distinct().joinToString("–")
            val details = if (group.events.size == 1) first.quantities().joinToString() else buildString {
                append(JournalMessage.EventCountDescription.text(group.events.size))
                if (lane == TimelineLane.Supplement || lane == TimelineLane.Pumping || group.events.any { it.entry.isEmptyDiaper }) {
                    for (event in group.events) {
                        append(" · ${event.quantities().joinToString()}")
                    }
                }
            }
            Box(
                Modifier.offset(y = group.start.dp)
                    .height((group.end - group.start).dp).fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = JournalMessage.EventDetails.text()) { select(group.events) }
                    .semantics {
                            val label = if (group.events.singleOrNull()?.entry?.isEmptyDiaper == true) JournalMessage.Diaper.text() else lane.label
                            contentDescription = listOf(label, hours, details,
                            JournalMessage.IncludesANote.text().takeIf { group.events.any { it.notes.isNotEmpty() } }.orEmpty())
                            .filter(String::isNotBlank).joinToString(" · ")
                    },
            )
        }
    }
}

private fun TimelineEvent.intervalLabel(): String {
    val start = time?.format(timeFormat).orEmpty()
    val end = end ?: return start
    val endTime = end.format(timeFormat)
    return if (entry.date == end.toLocalDate()) "$start–$endTime"
        else "${entry.date.displayDate()} $start – ${end.toLocalDate().displayDate()} $endTime"
}

@Composable
private fun TimelineDetails(
    events: List<TimelineEvent>, zone: ZoneId, dismiss: () -> Unit, open: (String) -> Unit, edit: (String) -> Unit,
    delete: (String) -> Unit,
) {
    var confirmId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(events.first().lane.label) },
        text = {
            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (events.size > 1) item {
                    Text(JournalMessage.EventCount.text(events.size), style = MaterialTheme.typography.labelLarge)
                }
                items(events, key = { it.entry.id }) { event ->
                    Card(onClick = { open(event.entry.id) }, colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    )) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(event.entry.dateAndTime(zone), style = MaterialTheme.typography.titleSmall)
                            if (event.end != null && event.entry.endInstant == null) {
                                Text(JournalMessage.TimeRangeWithValue.text(event.intervalLabel()), style = MaterialTheme.typography.bodyMedium)
                            }
                            event.quantities().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            for ((label, note) in event.notes) {
                                Text(label, style = MaterialTheme.typography.labelLarge)
                                Text(note, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(JournalMessage.EntryDetails.text(), style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { edit(event.entry.id) }) { Text(JournalMessage.Edit.text()) }
                                TextButton(onClick = { confirmId = event.entry.id }) {
                                    Text(JournalMessage.DeleteEntry.text(), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(JournalMessage.Close.text()) } },
    )
    confirmId?.let { id -> ConfirmDeleteEntry({ confirmId = null }) { delete(id) } }
}
