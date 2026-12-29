package dev.milkyrhythm.journal

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.delay

@Composable
internal fun UpcomingCalendarText(entries: List<JournalEntry>) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(Instant.now(), lifecycle, entries) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Instant.now()
                val nextEvent = nextCalendarEvent(entries, value)?.instant
                val nextRefresh = 60_000L - Math.floorMod(value.toEpochMilli(), 60_000L)
                val untilEvent = nextEvent?.let { (it.toEpochMilli() - value.toEpochMilli()).coerceAtLeast(1L) }
                delay(minOf(nextRefresh, untilEvent ?: nextRefresh))
            }
        }
    }
    val upcoming = remember(entries, now) { nextCalendarEvent(entries, now) }
    if (upcoming != null) {
        Text(JournalMessage.UpcomingCalendarEvent.text(upcoming.displayTitle, calendarCountdown(now, requireNotNull(upcoming.instant))))
    }
}

@Composable
internal fun CalendarScreen(
    state: JournalState,
    back: (() -> Unit)?,
    select: (LocalDate) -> Unit,
    add: (LocalDate) -> Unit,
    open: (String) -> Unit,
    clearFocus: (String) -> Unit,
) {
    val zone = requireNotNull(state.zone)
    val today = journalDay(zone)
    val day = state.calendarDate ?: today
    val month = YearMonth.from(day)
    val locale = JournalLanguage.locale
    val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val events = remember(state.entries) {
        state.entries.filter { it.type == EntryType.Calendar }.sortedBy { it.instant }
    }
    val eventsByDay = remember(events, zone, month) {
        (1..month.lengthOfMonth()).associate { number ->
            val date = month.atDay(number)
            date to events.filter { it.occursOn(date, zone) }
        }
    }
    val agenda = eventsByDay[day].orEmpty()
    val list = rememberLazyListState()
    val focus = state.calendarFocus
    val focusedIndex = agenda.indexOfFirst { it.id == focus }
    LaunchedEffect(focus, focusedIndex) {
        if (focus != null && focusedIndex >= 0) {
            // Keep the month in view if the new entry already fits.
            if (list.layoutInfo.visibleItemsInfo.none { it.key == focus }) list.scrollToItem(3 + focusedIndex)
            delay(2_000)
            clearFocus(focus)
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenTitle(JournalMessage.Calendar.text(), back, state) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.fillMaxWidth().padding(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MonthArrow("‹", JournalMessage.PreviousMonth.text()) { select(month.minusMonths(1).atDay(1)) }
                            Text(month.format(monthFormat), Modifier.weight(1f).semantics { heading() },
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                            MonthArrow("›", JournalMessage.NextMonth.text()) { select(month.plusMonths(1).atDay(1)) }
                        }
                        Row(Modifier.fillMaxWidth()) {
                            for (weekday in DayOfWeek.entries) {
                                Text(weekday.getDisplayName(TextStyle.SHORT, locale), Modifier.weight(1f), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        val inset = month.atDay(1).dayOfWeek.value - 1
                        val count = inset + month.lengthOfMonth()
                        for (row in 0 until (count + 6) / 7) {
                            Row(Modifier.fillMaxWidth()) {
                                for (column in 0..6) {
                                    val number = row * 7 + column - inset + 1
                                    if (number in 1..month.lengthOfMonth()) {
                                        val date = month.atDay(number)
                                        CalendarDay(date, day, today, eventsByDay[date].orEmpty().size,
                                            Modifier.weight(1f)) { select(date) }
                                    } else Box(Modifier.weight(1f).height(44.dp))
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(day.displayDate(), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { select(today) }) { Text(JournalMessage.Today.text()) }
                }
                if (agenda.isEmpty()) Text(if (state.historyLoaded) JournalMessage.NoEventsOnDay.text() else JournalMessage.LoadingCalendarEvents.text())
            }
            items(agenda, key = JournalEntry::id) { event ->
                val colors = MaterialTheme.colorScheme
                val highlight by animateColorAsState(
                    if (event.id == focus) colors.primaryContainer else colors.surfaceContainerLow,
                    label = "Calendar event highlight",
                )
                Card(onClick = { open(event.id) }, colors = CardDefaults.cardColors(containerColor = highlight)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FeatureLabel(R.drawable.ic_feature_calendar, event.displayTitle, size = 27.dp,
                            style = MaterialTheme.typography.titleMedium)
                        Text(event.dateAndTime(zone), style = MaterialTheme.typography.bodyMedium)
                        if (event.pending) Text(JournalMessage.WaitingToSync.text(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        AddEntryButton(JournalMessage.AddCalendarEvent.text(), Modifier.align(Alignment.BottomEnd).padding(16.dp)) { add(day) }
    }
}

@Composable
private fun MonthArrow(symbol: String, description: String, action: () -> Unit) {
    IconButton(onClick = action, modifier = Modifier.semantics { contentDescription = description }) {
        Text(symbol, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate, selected: LocalDate, today: LocalDate, eventCount: Int, modifier: Modifier, select: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.height(44.dp).padding(horizontal = 1.dp, vertical = 2.dp)
            .background(if (date == selected) colors.primaryContainer else colors.surfaceContainerLow, CircleShape)
            .selectable(selected = date == selected, role = Role.Button, onClick = select)
            .semantics { contentDescription = JournalMessage.EventsOnDate.text(date.displayDate(), eventCount) },
        contentAlignment = Alignment.Center,
    ) {
        Text(date.dayOfMonth.toString(), Modifier.clearAndSetSemantics {}, color = if (date == today) colors.primary else colors.onSurface,
            style = if (date == today || date == selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
        if (eventCount > 0) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(5.dp)
            .background(colors.primary, CircleShape))
    }
}
