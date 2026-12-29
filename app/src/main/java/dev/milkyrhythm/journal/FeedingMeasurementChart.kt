package dev.milkyrhythm.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

private val formulaColor = Color(DailySeries.Formula.argb)
private val expressedColor = Color(DailySeries.SupplementedExpressed.argb)
private val unknownColor = Color(0xFF918B90)
private val height = 145.dp
private val top = 23.dp
private val bottom = 22.dp
private val emptyPeriod = FeedingChartPeriod(0, emptyList(), null, null)

private fun BigDecimal.amountLabel(): String = setScale(1, RoundingMode.HALF_UP).formatVolume()

@Composable
internal fun FeedingMeasurementChart(
    chart: JournalChart,
    buckets: List<JournalDateRange>,
    grouping: ChartGrouping,
    periods: Map<LocalDate, FeedingChartPeriod>,
    milkReference: MilkReference = MilkReference.Off,
    references: Map<LocalDate, MilkReferenceBucket> = emptyMap(),
    changeMilkReference: (MilkReference) -> Unit = {},
    sessionLines: Map<LocalDate, List<FeedingSessionReference>> = emptyMap(),
) {
    val showMilk = chart == JournalChart.MilkIntake
    val axis = remember(periods, showMilk, references, sessionLines) {
        val values = if (showMilk) periods.values.mapNotNull { it.intake?.plottedMl }
            else periods.values.flatMap { it.samples.map(Long::toBigDecimal) }
        val referenceMax = if (showMilk) references.values.maxOfOrNull { it.highMl }
            else sessionLines.values.asSequence().flatten().maxOfOrNull { it.grams }
        val maximum = maxOf(values.maxOrNull() ?: BigDecimal.ZERO, referenceMax ?: BigDecimal.ZERO)
        ChartAxis.covering(values.minOrNull() ?: BigDecimal.ZERO, maximum)
    }
    val scheme = MaterialTheme.colorScheme
    val night = LocalJournalNight.current
    val referenceColors = listOf(Color(0xFF245F78), Color(0xFF6D538F), Color(0xFF83512B)).map { it.chartInk(night) }
    val visibleReferences = buckets.mapNotNull { sessionLines[it.from] }.flatten()
    val ink = scheme.onSurfaceVariant
    val breastColor = scheme.primary
    val style = MaterialTheme.typography.labelSmall.copy(color = ink)
    val measurer = rememberTextMeasurer()
    var selected by remember(buckets, chart) { mutableStateOf<JournalDateRange?>(null) }
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(chart.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (showMilk) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    MilkReference.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = milkReference == option,
                            onClick = { changeMilkReference(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, MilkReference.entries.size),
                            icon = {},
                        ) { Text(option.label, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (showMilk) "ml" else "g", style = style)
                if (showMilk) {
                    ChartLegendItem(JournalMessage.MilkFromBreast.text(), breastColor)
                    ChartLegendItem(JournalMessage.FormulaMilk.text(), formulaColor)
                    ChartLegendItem(JournalMessage.ExpressedMilk.text(), expressedColor)
                    if (buckets.any { (periods[it.from]?.intake?.uncategorizedMl?.signum() ?: 0) > 0 }) {
                        ChartLegendItem(JournalMessage.MilkKindUnknown.text(), unknownColor)
                    }
                } else {
                    ChartLegendItem(JournalMessage.MeasurementAverage.text(), breastColor)
                    ChartLegendItem(JournalMessage.FeedingMeasurement.text(), scheme.tertiary, "●")
                }
            }
            if (visibleReferences.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (visibleReferences.any { !it.scenario }) ChartLegendItem(JournalMessage.RecordedFeeds.text(), ink, "━")
                    if (visibleReferences.any { it.scenario }) {
                        for ((index, count) in currentDayFeedingScenarios.withIndex()) {
                            ChartLegendItem(JournalMessage.TodayFeedScenario.text(count), referenceColors[index], "━")
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                Canvas(Modifier.width(38.dp).height(height)) {
                    for (tick in axis.ticks) {
                        val y = size.height - bottom.toPx() - axis.fraction(tick) * (size.height - top.toPx() - bottom.toPx())
                        val label = measurer.measure(tick.formatVolume(), style, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = size.width.toInt().coerceAtLeast(1)))
                        drawText(label, topLeft = Offset(0f, y - label.size.height / 2f))
                    }
                }
                for (bucket in buckets) {
                    val period = periods[bucket.from] ?: emptyPeriod
                    val reference = references[bucket.from].takeIf { showMilk }
                    val sessionValues = sessionLines[bucket.from]
                    val result = if (showMilk) period.intake?.plottedMl else period.average
                    val label = result?.let {
                        val incomplete = period.partial || (showMilk && period.intake?.hasUnknownAmount == true)
                        (if (incomplete) "~" else "") + it.amountLabel()
                    }
                    Column(
                        Modifier.weight(1f).clickable(role = Role.Button) { selected = bucket }.semantics {
                            val metric = if (showMilk) chart.label else JournalMessage.AverageWeightDifference.text()
                            contentDescription = "${bucket.displayRange()} · $metric · ${label ?: JournalMessage.NoData.text()}" +
                                JournalMessage.FeedMeasurementCountSuffix.text(period.samples.size, period.sessions) +
                                (reference?.let { " · ${it.volumeLabel(milkReference)}" } ?: "") +
                                (sessionValues?.let { " · ${sessionReferenceLabel(it)}" } ?: "")
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
                            fun y(value: BigDecimal) = size.height - bottom.toPx() -
                                axis.fraction(value) * (size.height - top.toPx() - bottom.toPx())
                            val zero = y(BigDecimal.ZERO)
                            for (tick in axis.ticks) {
                                val line = y(tick)
                                drawLine(scheme.outlineVariant, Offset(0f, line), Offset(size.width, line), 1.dp.toPx())
                            }
                            val x = center.x
                            val width = minOf(size.width * 0.63f, 27.dp.toPx())
                            sessionValues?.forEachIndexed { index, value ->
                                val line = y(value.grams)
                                val color = if (value.scenario) referenceColors[index] else ink
                                drawLine(color, Offset(size.width * 0.06f, line),
                                    Offset(size.width * 0.94f, line), 1.4.dp.toPx())
                            }
                            if (showMilk) {
                                period.intake?.let { milk ->
                                    var sum = BigDecimal.ZERO
                                    for ((index, segment) in listOf(
                                        milk.weighedMl to breastColor, milk.estimatedMl to breastColor,
                                        milk.expressedMl to expressedColor, milk.uncategorizedMl to unknownColor,
                                        milk.formulaMl to formulaColor,
                                    ).withIndex()) {
                                        val (amount, color) = segment
                                        if (amount.signum() <= 0) continue
                                        val low = y(sum)
                                        sum += amount
                                        val high = y(sum)
                                        val left = x - width / 2
                                        drawRect(color, Offset(left, high), Size(width, low - high))
                                        if (index == 1) clipRect(left, high, left + width, low) {
                                            val stripeGap = 4.dp.toPx()
                                            var stripe = high
                                            while (stripe <= low + width) {
                                                drawLine(scheme.surface, Offset(left, stripe), Offset(left + width, stripe - width), 1.dp.toPx())
                                                stripe += stripeGap
                                            }
                                        }
                                    }
                                }
                            } else {
                                period.average?.let { value ->
                                    val endpoint = y(value)
                                    drawRect(breastColor.copy(alpha = 0.45f), Offset(x - width / 2f, minOf(zero, endpoint)),
                                        Size(width, maxOf(1.dp.toPx(), kotlin.math.abs(zero - endpoint))))
                                }
                                for ((index, sample) in period.samples.withIndex()) {
                                    val dot = Offset(x + ((index % 5) - 2) * width / 9f, y(sample.toBigDecimal()))
                                    drawCircle(scheme.surface, 2.8.dp.toPx(), dot)
                                    drawCircle(scheme.tertiary, 2.dp.toPx(), dot)
                                }
                            }
                            if (reference != null) {
                                fun marker(amount: BigDecimal) {
                                    val line = y(amount)
                                    val start = Offset(size.width * 0.07f, line)
                                    val end = Offset(size.width * 0.93f, line)
                                    drawLine(scheme.surface, start, end, 3.dp.toPx())
                                    drawLine(ink, start, end, 1.4.dp.toPx())
                                }
                                marker(reference.lowMl)
                                if (milkReference == MilkReference.Formula) marker(reference.highMl)
                            }
                            if (label != null) {
                                val text = measurer.measure(label, style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(maxWidth = size.width.toInt().coerceAtLeast(1)))
                                val edge = y(result)
                                val position = if (result.signum() < 0) edge + 2.dp.toPx() else edge - text.size.height - 2.dp.toPx()
                                drawText(text, topLeft = Offset(x - text.size.width / 2f, position.coerceAtLeast(0f)))
                            }
                        }
                        Text(grouping.axisLabel(bucket), Modifier.clearAndSetSemantics {}, maxLines = 1, style = style)
                    }
                }
            }
            Text(if (showMilk) JournalMessage.MilkIntakeLegend.text()
                else JournalMessage.WeightDifferenceLegend.text(), style = style)
            if (!showMilk) {
                Text(JournalMessage.PerSessionReferenceLegend.text(),
                    style = style)
                if (grouping == ChartGrouping.Weeks) Text(JournalMessage.WeeklyPerSessionReferenceHint.text(), style = style)
                if (buckets.any { it.from !in sessionLines }) {
                    Text(JournalMessage.CompletedDayPerSessionReferenceHint.text(), style = style)
                }
            }
            if (!showMilk || milkReference != MilkReference.Off) {
                Text(JournalMessage.MilkReferenceContext.text(), style = style)
            }
            if (milkReference != MilkReference.Off) {
                Text(milkReference.caption, style = style)
                if (grouping == ChartGrouping.Weeks) Text(JournalMessage.WeeklyMilkReferenceHint.text(), style = style)
                if (buckets.any { it.from !in references }) {
                    Text(JournalMessage.MissingMilkReferenceHint.text(), style = style)
                }
            }
        }
    }
    selected?.let { bucket ->
        val period = periods[bucket.from] ?: emptyPeriod
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(bucket.displayRange()) },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (showMilk) Text(JournalMessage.BreastfeedsMeasured.text(period.samples.size, period.sessions))
                    else Text(JournalMessage.BreastfeedsTotal.text(period.sessions))
                    if (showMilk) {
                        val milk = period.intake
                        if (milk == null) Text(JournalMessage.NoMilkEstimate.text())
                        else {
                            Text(JournalMessage.ApproximateMilkFromBreast.text((milk.weighedMl + milk.estimatedMl).amountLabel()))
                            if (milk.estimatedMl.signum() != 0) Text(JournalMessage.MilkEstimatedPortion.text(milk.estimatedMl.amountLabel()))
                            Text(JournalMessage.FormulaAmount.text(milk.formulaMl.amountLabel()))
                            Text(JournalMessage.ExpressedMilkAmount.text(milk.expressedMl.amountLabel()))
                            if (milk.uncategorizedMl.signum() > 0) Text(JournalMessage.UnknownMilkAmount.text(milk.uncategorizedMl.amountLabel()))
                            val totalLabel = if (milk.hasUnknownAmount) JournalMessage.PartialMilkTotal.text() else JournalMessage.EstimatedMilkTotal.text()
                            Text("$totalLabel · ${milk.plottedMl.amountLabel()} ml")
                        }
                        references[bucket.from]?.let { reference ->
                            Text(reference.volumeLabel(milkReference))
                            for ((date, day) in reference.days) {
                                val prefix = if (reference.days.size > 1) "${date.displayDate()} · " else ""
                                Text(JournalMessage.MilkReferenceInputs.text(prefix, day.ageDays, day.weightGrams, day.weightDate.displayDate()),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else {
                        Text(period.average?.let {
                            val count = period.averageSampleCount
                            JournalMessage.AverageFromMeasurements.text(count, (if (period.partial) "~" else "") + it.amountLabel())
                        } ?: JournalMessage.NoMeasurementAverage.text())
                        if (period.samples.isNotEmpty()) Text(JournalMessage.RecordedMeasurements.text(period.samples.size) + period.samples.take(16).joinToString(", ") { "$it g" } +
                            if (period.samples.size > 16) "…" else "")
                        sessionLines[bucket.from]?.let { Text(sessionReferenceLabel(it)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(JournalMessage.Close.text()) } },
        )
    }
}

private fun sessionReferenceLabel(values: List<FeedingSessionReference>): String =
    values.singleOrNull()?.let {
        JournalMessage.RecordedFeedsReference.text(it.feedings, it.grams.amountLabel())
    }
    ?: values.joinToString(" · ", prefix = JournalMessage.TodaySessionScenarios.text()) {
        JournalMessage.SessionScenarioAmount.text(it.feedings, it.grams.amountLabel())
    }

private fun MilkReferenceBucket.volumeLabel(reference: MilkReference): String = when (reference) {
    MilkReference.BreastMilk -> JournalMessage.StudyAverageAmount.text(lowMl.amountLabel())
    MilkReference.Formula -> JournalMessage.NhsReferenceRange.text(lowMl.amountLabel(), highMl.amountLabel())
    MilkReference.Off -> ""
}

@Composable
private fun ChartLegendItem(label: String, color: Color, glyph: String = "■") {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(glyph, color = color, style = MaterialTheme.typography.labelSmall)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
