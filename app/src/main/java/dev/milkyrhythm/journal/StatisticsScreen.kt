package dev.milkyrhythm.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

@Composable
internal fun StatisticsScreen(
    state: JournalState,
    back: (() -> Unit)?,
    showWeight: () -> Unit,
    showHistory: () -> Unit,
    showTimeline: () -> Unit,
    showDailyCharts: () -> Unit,
    showReport: () -> Unit,
    showEntry: (String) -> Unit,
) {
    val zone = requireNotNull(state.zone)
    val today = journalDay(zone)
    val summary = remember(state.entries, today) { DailySummary.from(state.entries, today) }
    val hasData = state.historyLoaded || state.entries.isNotEmpty()

    Screen {
        ScreenTitle(JournalMessage.Statistics.text(), back, state)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = showWeight, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(JournalMessage.Weight.text())
            }
            FilledTonalButton(onClick = showHistory, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(JournalMessage.History.text())
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = showTimeline, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(JournalMessage.Timeline.text())
            }
            FilledTonalButton(
                onClick = showDailyCharts,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(JournalMessage.Charts.text())
            }
        }
        FilledTonalButton(onClick = showReport, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(JournalMessage.ExportPDF.text())
        }
        val feeding = summary.latestFeeding
        SummaryCard(JournalMessage.LastFeed.text(), feeding?.let { { showEntry(it.id) } }) {
            if (feeding != null) {
                Text(feeding.type.label, style = MaterialTheme.typography.titleLarge)
                Text(feeding.dateAndTime(zone))
            } else {
                Text(if (hasData) JournalMessage.NoFeedsRecorded.text() else JournalMessage.HistoryNotLoaded.text())
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(JournalMessage.Today.text(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(today.displayDate(), style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CountCard(TimelineLane.Pee.featureArt, JournalMessage.Pee.text(), summary.wetDiapers.takeIf { hasData }, Modifier.weight(1f).fillMaxHeight())
            CountCard(TimelineLane.Poo.featureArt, JournalMessage.Poop.text(), summary.dirtyDiapers.takeIf { hasData }, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CountCard(EntryType.Breastfeeding.featureArt, JournalMessage.Breastfeeds.text(), summary.breastfeedings.takeIf { hasData }, Modifier.weight(1f).fillMaxHeight())
            CountCard(EntryType.Supplement.featureArt, JournalMessage.SupplementalFeeds.text(), summary.supplements.takeIf { hasData }, Modifier.weight(1f).fillMaxHeight())
        }
        SummaryCard(JournalMessage.MilkExpressed.text(), art = EntryType.Pumping.featureArt) {
            val volume = summary.expressedMl
            val label = when {
                !hasData -> JournalMessage.HistoryNotLoaded.text()
                volume == null -> JournalMessage.NoAmountRecordedMessage.text()
                else -> "${volume.formatVolume()} ml"
            }
            Text(label, style = MaterialTheme.typography.titleLarge)
            if (hasData && volume != null && summary.pumpingWithoutVolume > 0) {
                Text(JournalMessage.TheTotalIncludesRecordedAmountsOnly.text(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        val measurement = summary.latestWeight
        SummaryCard(JournalMessage.LatestWeight.text(), measurement?.let { { showEntry(it.id) } }, art = EntryType.Weight.featureArt) {
            if (measurement != null) {
                Text("${measurement.weightGrams} g", style = MaterialTheme.typography.titleLarge)
                Text(measurement.date.displayDate())
            } else {
                Text(if (hasData) JournalMessage.NoWeightMeasurements.text() else JournalMessage.HistoryNotLoaded.text())
            }
        }
    }
}

@Composable
internal fun journalDay(zone: ZoneId): LocalDate {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val date by produceState(LocalDate.now(zone), zone, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now(zone)
                value = now.toLocalDate()
                val tomorrow = value.plusDays(1).atStartOfDay(zone)
                delay(Duration.between(now, tomorrow).toMillis().coerceIn(1, 60_000))
            }
        }
    }
    return date
}

@Composable
private fun SummaryCard(title: String, open: (() -> Unit)? = null, art: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    val modifier = if (open == null) Modifier else Modifier.clickable(onClickLabel = JournalMessage.EntryDetails.text(), onClick = open)
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val heading = Modifier.semantics { heading() }
            if (art == null) Text(title, heading, style = MaterialTheme.typography.titleMedium)
            else FeatureLabel(art, title, heading, style = MaterialTheme.typography.titleMedium, size = 24.dp)
            content()
        }
    }
}

@Composable
private fun CountCard(art: Int, label: String, count: Int?, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 10.dp, vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            FeatureLabel(art, label, style = MaterialTheme.typography.titleSmall, size = 22.dp)
            Text(count?.toString() ?: "—", style = MaterialTheme.typography.headlineMedium)
        }
    }
}
