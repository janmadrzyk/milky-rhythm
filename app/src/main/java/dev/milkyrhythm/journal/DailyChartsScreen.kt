package dev.milkyrhythm.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val plotHeight = 134.dp
private val plotTop = 24.dp
private val plotBottom = 8.dp

@Composable
internal fun DailyChartsScreen(
    state: JournalState,
    back: (() -> Unit)?,
    changePeriod: (StatisticsPeriod) -> Unit,
    openEntry: (String) -> Unit,
) {
    val period = state.statisticsPeriod
    val zone = requireNotNull(state.zone)
    val today = journalDay(zone)
    val range = remember(period, today, state.entries) { period.dates(today, state.entries) }
    val context = LocalContext.current
    val layoutStore = remember(context) { ChartLayoutStore(context) }
    var layout by remember(layoutStore) { mutableStateOf(layoutStore.read()) }
    var customizing by rememberSaveable { mutableStateOf(false) }
    var grouping by rememberSaveable { mutableStateOf(ChartGrouping.Days) }
    var milkReference by rememberSaveable { mutableStateOf(MilkReference.Off) }
    val visible = layout.order.filterNot { it in layout.hidden }
    val buckets = remember(range, grouping) { grouping.buckets(range) }
    val references = remember(state.birthDate, state.entries, buckets, milkReference) {
        milkReferenceBuckets(milkReference, state.birthDate, state.entries, buckets)
    }
    val feedingReferences = remember(state.birthDate, state.entries, buckets, visible, milkReference, references) {
        when {
            JournalChart.BreastfeedingMeasurements !in visible -> emptyMap()
            milkReference == MilkReference.BreastMilk -> references
            else -> milkReferenceBuckets(MilkReference.BreastMilk, state.birthDate, state.entries, buckets)
        }
    }
    val entriesByBucket = remember(state.entries, range, grouping) { grouping.entriesByBucket(state.entries, range) }
    val gaps = remember(state.entries) { nursingGaps(state.entries) }
    val valuesByDate = remember(entriesByBucket, gaps, range, grouping) {
        val gapsByBucket = gaps.filter { it.day in range }.groupBy { grouping.bucketStart(it.day, range) }
        entriesByBucket.mapValues { (bucket, entries) ->
            DayStatistics.from(entries).copy(nursingGapStats = NursingGapStats.from(gapsByBucket[bucket].orEmpty()))
        }
    }
    val weightGains = remember(state.entries, range) {
        dailyWeightGains(state.entries).filter { it.start <= range.to && it.end >= range.from }
    }
    var selectedDate by rememberSaveable(range.from, range.to, grouping) { mutableStateOf<LocalDate?>(null) }
    val selected = selectedDate?.let { date -> buckets.find { it.from == date } }
    Screen {
        ScreenTitle(JournalMessage.Charts.text(), back, state) {
            TextButton(onClick = { customizing = true }) { Text(JournalMessage.Customize.text()) }
        }
        StatisticsPeriodFilter(period, range, grouping, changePeriod, changeGrouping = { grouping = it })
        if (state.historyLoaded || state.entries.isNotEmpty()) {
            if (visible.isEmpty()) Text(JournalMessage.ChooseChartsHint.text())
            else ChartPages(
                buckets, grouping, visible, valuesByDate, entriesByBucket, weightGains, milkReference, references,
                feedingReferences, today, { milkReference = it }, select = { selectedDate = it.from },
            )
        } else {
            Text(JournalMessage.HistoryNotLoaded.text())
        }
    }
    if (customizing) ChartLayoutSheet(layout, dismiss = { customizing = false }) {
        layoutStore.write(it)
        layout = it
        customizing = false
    }
    if (selected != null) {
        DayDetails(selected, grouping, valuesByDate[selected.from] ?: DayStatistics.Empty, entriesByBucket[selected.from].orEmpty(),
            zone, { selectedDate = null }, openEntry)
    }
}

@Composable
private fun ChartPages(
    buckets: List<JournalDateRange>,
    grouping: ChartGrouping,
    charts: List<JournalChart>,
    values: Map<LocalDate, DayStatistics>,
    entries: Map<LocalDate, List<JournalEntry>>,
    weightGains: List<WeightGain>,
    milkReference: MilkReference,
    references: Map<LocalDate, MilkReferenceBucket>,
    feedingReferences: Map<LocalDate, MilkReferenceBucket>,
    today: LocalDate,
    changeMilkReference: (MilkReference) -> Unit,
    select: (JournalDateRange) -> Unit,
) {
    val axes = remember(values) { DailyChart.entries.associateWith { it.axis(values.values) } }
    val feeding = remember(entries) { entries.mapValues { FeedingChartPeriod.from(it.value) } }
    val sessionReferences = remember(feedingReferences, entries, today, grouping) {
        feedingSessionReferences(feedingReferences, entries.values, today, grouping)
    }
    val weeklyGains = remember(grouping, buckets, weightGains) {
        if (grouping == ChartGrouping.Weeks) buckets.mapNotNull { bucket ->
            weeklyWeightGain(bucket, weightGains)?.let { bucket to it }
        }.toMap() else emptyMap()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pageSize = if (grouping == ChartGrouping.Days) 7
            else ((maxWidth.value - 66f) / 72f).toInt().coerceIn(1, 7)
        val pages = 1 + (buckets.size - 1) / pageSize
        key(buckets, grouping, pageSize) {
            val pager = rememberPagerState(initialPage = pages - 1) { pages }
            val scope = rememberCoroutineScope()
            Column {
                if (pages > 1) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = pager.currentPage > 0, onClick = {
                            scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                        }) { Text(if (grouping == ChartGrouping.Weeks) JournalMessage.PreviousWeeks.text() else JournalMessage.PreviousDays.text()) }
                        TextButton(enabled = pager.currentPage < pages - 1, onClick = {
                            scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                        }) { Text(if (grouping == ChartGrouping.Weeks) JournalMessage.NextWeeks.text() else JournalMessage.NextDays.text()) }
                    }
                }
                HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 12.dp) { index ->
                    val end = buckets.size - (pages - 1 - index) * pageSize
                    val page = buckets.subList((end - pageSize).coerceAtLeast(0), end)
                    val activity = page.map { it to (values[it.from] ?: DayStatistics.Empty) }
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        val pageRange = JournalDateRange(page.first().from, page.last().to).displayRange()
                        Text(pageRange, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        if (page.any(grouping::isPartial)) {
                            Text(JournalMessage.PartialWeekFootnote.text(), style = MaterialTheme.typography.bodySmall)
                        }
                        for (chart in charts) {
                            when (chart) {
                                JournalChart.WeightGain -> WeightGainChart(page, grouping, weightGains, weeklyGains)
                                JournalChart.BreastfeedingMeasurements ->
                                    FeedingMeasurementChart(chart, page, grouping, feeding, sessionLines = sessionReferences)
                                JournalChart.MilkIntake ->
                                    FeedingMeasurementChart(chart, page, grouping, feeding, milkReference, references, changeMilkReference)
                                else -> requireNotNull(chart.activity).let { DailyChartCard(it, activity, grouping, axes.getValue(it), select) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyChartCard(
    chart: DailyChart,
    buckets: List<Pair<JournalDateRange, DayStatistics>>,
    grouping: ChartGrouping,
    axis: ChartAxis,
    select: (JournalDateRange) -> Unit,
) {
    val night = LocalJournalNight.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(chart.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(chart.unit, style = MaterialTheme.typography.labelMedium)
                if (chart.series.size > 1) for (series in chart.series) {
                    if (series.fixedColor) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("■", color = Color(series.argb), style = MaterialTheme.typography.labelMedium)
                            Text(series.label, style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Text("■ ${series.label}", color = Color(series.argb).chartInk(night), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                ChartScale(axis)
                for ((bucket, day) in buckets) {
                    ChartBucket(chart, bucket, grouping, day, axis, Modifier.weight(1f)) { select(bucket) }
                }
            }
            if (chart.unit == "ml") {
                Text(JournalMessage.PartialAmountChartLegend.text(), style = MaterialTheme.typography.bodySmall)
            }
            if (chart == DailyChart.BreastfeedingDuration && buckets.any { it.second.breastfeeding.sessionsWithoutDuration > 0 }) {
                Text(JournalMessage.PartialDurationLegend.text(), style = MaterialTheme.typography.bodySmall)
            }
            if (chart == DailyChart.NursingGaps) {
                Text(JournalMessage.NursingGapChartLegend.text(),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (chart == DailyChart.Supplement && buckets.any { it.second.supplementWithoutKind.sessions > 0 }) {
                Text(JournalMessage.UnknownMilkDetailsHint.text(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ChartScale(axis: ChartAxis) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.width(36.dp).height(plotHeight)) {
        val top = plotTop.toPx()
        val bottom = size.height - plotBottom.toPx()
        for (tick in axis.ticks) {
            val label = measurer.measure(tick.formatVolume(), style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = size.width.roundToInt()))
            val y = bottom - axis.fraction(tick) * (bottom - top)
            drawText(label, topLeft = Offset(0f, y - label.size.height / 2f))
        }
    }
}

@Composable
private fun ChartBucket(
    chart: DailyChart,
    bucket: JournalDateRange,
    grouping: ChartGrouping,
    day: DayStatistics,
    axis: ChartAxis,
    modifier: Modifier,
    select: () -> Unit,
) {
    val night = LocalJournalNight.current
    val summary = chart.series.joinToString(" · ") { series ->
        val value = series.value(day)
        val partial = if (value != null && series.isPartial(day)) JournalMessage.PartialTotalDescription.text() else ""
        val missing = when (chart) {
            DailyChart.NursingGaps -> JournalMessage.NoData.text()
            DailyChart.BreastfeedingDuration -> JournalMessage.NoDurationRecorded.text()
            else -> JournalMessage.AmountMissing.text()
        }
        "${series.label} · ${value?.let { "${it.formatVolume()} ${chart.unit}$partial" } ?: missing}"
    }
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val numberStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
    val partial = if (grouping.isPartial(bucket)) JournalMessage.PartialWeekSuffix.text() else ""
    val details = if (grouping == ChartGrouping.Weeks) JournalMessage.WeekDetails.text() else JournalMessage.DayDetails.text()
    Column(
        modifier.clickable(role = Role.Button, onClickLabel = details, onClick = select)
            .semantics { contentDescription = "${bucket.displayRange()}$partial · $summary" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().height(plotHeight)) {
            val top = plotTop.toPx()
            val bottom = size.height - plotBottom.toPx()
            for (tick in axis.ticks) {
                val position = bottom - axis.fraction(tick) * (bottom - top)
                drawLine(grid, Offset(0f, position), Offset(size.width, position), 1.dp.toPx())
            }
            val groupWidth = size.width
            val step = groupWidth / chart.series.size
            val barWidth = minOf(step * 0.66f, 28.dp.toPx())
            for ((index, series) in chart.series.withIndex()) {
                val color = Color(series.argb).chartInk(night && !series.fixedColor)
                val labelColor = if (series.fixedColor) ink else color
                val x = center.x - groupWidth / 2 + step * (index + 0.5f)
                val amount = series.value(day)
                if (amount == null) {
                    val radius = minOf(barWidth / 2, 4.dp.toPx())
                    val y = bottom - radius - 1.dp.toPx()
                    val diamond = Path().apply {
                        moveTo(x, y - radius)
                        lineTo(x + radius, y)
                        lineTo(x, y + radius)
                        lineTo(x - radius, y)
                        close()
                    }
                    drawPath(diamond, labelColor, style = Stroke(1.5.dp.toPx()))
                } else {
                    val height = maxOf(2.dp.toPx(), (bottom - top) * axis.fraction(amount))
                    val y = bottom - height
                    val barOffset = Offset(x - barWidth / 2, y)
                    val barSize = Size(barWidth, height)
                    drawRect(color, barOffset, barSize)
                    if (series.fixedColor) drawRect(ink, barOffset, barSize, style = Stroke(0.7.dp.toPx()))
                    val partial = series.isPartial(day)
                    if (partial) {
                        drawLine(labelColor, Offset(x - barWidth / 3, y - 2.dp.toPx()), Offset(x + barWidth / 3, y - 6.dp.toPx()), 1.5.dp.toPx())
                    }
                    val style = numberStyle.copy(color = labelColor,
                        fontSize = if (step < 23.dp.toPx()) 8.sp else numberStyle.fontSize)
                    val label = measurer.measure(amount.formatVolume(), style, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = step.toInt().coerceAtLeast(1)))
                    val gap = if (partial) 7.dp else 2.dp
                    drawText(label, topLeft = Offset(x - label.size.width / 2f, (y - label.size.height - gap.toPx()).coerceAtLeast(0f)))
                }
            }
        }
        Text(grouping.axisLabel(bucket), Modifier.clearAndSetSemantics {}, maxLines = 1, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun DayDetails(
    bucket: JournalDateRange,
    grouping: ChartGrouping,
    day: DayStatistics,
    entries: List<JournalEntry>,
    zone: ZoneId,
    dismiss: () -> Unit,
    openEntry: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(bucket.displayRange()) },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (grouping.isPartial(bucket)) item { Text(JournalMessage.PartialWeek.text()) }
                item { DayDetailGroup(JournalMessage.Diapers.text(), JournalMessage.PeeWithCount.text(day.wetDiapers), JournalMessage.PoopWithCount.text(day.dirtyDiapers)) }
                item {
                    val feeding = day.breastfeeding
                    val partial = if (feeding.totalMinutes != null && feeding.sessionsWithoutDuration > 0)
                        JournalMessage.PartialTotalSuffix.text() else ""
                    DayDetailGroup(
                        JournalMessage.BreastfeedingWithCount.text(sessionsLabel(feeding.sessions)),
                        JournalMessage.Total.text(minutesLabel(feeding.totalMinutes)) + partial,
                        JournalMessage.LeftBreastWithDuration.text(minutesLabel(feeding.leftMinutes)),
                        JournalMessage.RightBreastWithDuration.text(minutesLabel(feeding.rightMinutes)),
                    )
                }
                if (day.nursingGapStats.averageMinutes != null || day.nursingGapStats.longestMinutes != null) item {
                    DayDetailGroup(DailyChart.NursingGaps.label,
                        JournalMessage.AverageGapWithDuration.text(day.nursingGapStats.averageMinutes?.let { "${it.formatVolume()} min" } ?: JournalMessage.NoData.text()),
                        JournalMessage.LongestGapWithDuration.text(day.nursingGapStats.longestMinutes?.let { "${it.formatVolume()} min" } ?: JournalMessage.NoData.text()))
                }
                item { VolumeDetail(JournalMessage.Pumping.text(), day.pumping) }
                item { VolumeDetail(JournalMessage.SupplementalFeeding.text(), day.supplement) }
                item { VolumeDetail(JournalMessage.Formula.text(), day.formula) }
                item { VolumeDetail(JournalMessage.ExpressedMilkSupplementalFeeding.text(), day.supplementedExpressed) }
                if (day.supplementWithoutKind.sessions > 0) item {
                    VolumeDetail(JournalMessage.MilkTypeNotRecorded.text(), day.supplementWithoutKind)
                }
                if (entries.isNotEmpty()) item {
                    val title = if (grouping == ChartGrouping.Weeks) JournalMessage.EntriesThisWeek.text() else JournalMessage.EntriesThisDay.text()
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                }
                items(entries, key = JournalEntry::id) { entry ->
                    EntryCard(entry, zone) { openEntry(entry.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(JournalMessage.Close.text()) } },
    )
}

private fun minutesLabel(minutes: BigInteger?): String = minutes?.let { "$it min" } ?: JournalMessage.NotRecorded.text()

@Composable
private fun VolumeDetail(title: String, volume: VolumeDay) {
    val partial = if (volume.missing > 0 && volume.totalMl != null) JournalMessage.PartialTotalSuffix.text() else ""
    val amount = volume.totalMl?.let { "${it.formatVolume()} ml$partial" } ?: JournalMessage.NoAmountRecorded.text()
    DayDetailGroup("$title · ${sessionsLabel(volume.sessions)}", amount, JournalMessage.SessionsWithoutAnAmount.text(volume.missing))
}

private fun sessionsLabel(count: Int): String {
    val noun = when {
        count == 1 -> JournalMessage.SingleSession.text()
        !JournalLanguage.isPolish || (count % 10 in 2..4 && count % 100 !in 12..14) -> JournalMessage.FewSessions.text()
        else -> JournalMessage.ManySessions.text()
    }
    return "$count $noun"
}

@Composable
private fun DayDetailGroup(title: String, vararg lines: String) {
    Column {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
