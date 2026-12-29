package dev.milkyrhythm.journal

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
internal val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

internal fun LocalDate.displayDate(): String = format(dateFormat.withLocale(JournalLanguage.locale))

internal fun JournalEntry.dateAndTime(zone: ZoneId): String {
    val hour = instant?.atZone(zone)?.format(timeFormat) ?: JournalMessage.TimeUnknown.text()
    val end = endInstant?.atZone(zone) ?: return "${date.displayDate()} · $hour"
    val endLabel = if (end.toLocalDate() == date) end.format(timeFormat)
        else "${end.toLocalDate().displayDate()} ${end.format(timeFormat)}"
    return "${date.displayDate()} · $hour – $endLabel"
}

@Composable
internal fun EntryForm(
    draft: EntryDraft,
    zone: ZoneId,
    back: (() -> Unit)?,
    lastEditor: String?,
    change: ((EntryDraft) -> EntryDraft) -> Unit,
    save: () -> Unit,
    delete: () -> Unit,
) {
    var confirming by rememberSaveable(draft.id) { mutableStateOf(false) }
    Screen {
        ScreenTitle(draft.type.label, back)
        EntryDateAndTime(draft, zone, change)
        for (field in draft.visibleFields) {
            val value = draft.values[field].orEmpty()
            val update = { input: String -> change { it.copy(values = it.values + (field to input)) } }
            if (field.input == FieldInput.Choice) {
                val selection = if (field == EntryField.PumpingDevice && value.isEmpty()) PumpDevice.Unspecified.key else value
                ChoiceField(field, selection, update)
            } else {
                TextField(field, value, draft.error?.takeIf { it.field == field }?.message, update)
            }
        }
        if (!draft.canSave) {
            Text(if (draft.type == EntryType.Calendar) JournalMessage.ProvideCalendarTitle.text() else JournalMessage.EnterTheWeightInGrams.text())
        }
        draft.error?.takeIf { it.field == null }?.let { ErrorText(it.message) }
        if (draft.original != null) {
            Text(JournalMessage.LastEditedBy.text(lastEditor ?: JournalMessage.Unknown.text()), style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = save, enabled = draft.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(JournalMessage.Save.text())
        }
        if (draft.original != null) {
            OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                Text(JournalMessage.DeleteEntry.text(), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirming) ConfirmDeleteEntry({ confirming = false }, delete)
}

@Composable
internal fun NearbyEntryWarning(entry: JournalEntry, zone: ZoneId, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        icon = { Text("ⓘ", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.headlineSmall) },
        title = { Text(JournalMessage.ASimilarEntryAlreadyExists.text()) },
        text = { Text(JournalMessage.NearbyEntryExplanation.text() +
            JournalMessage.NearbyEntryConfirmation.text(entry.type.label, entry.dateAndTime(zone))) },
        confirmButton = { TextButton(onClick = confirm) { Text(JournalMessage.AddAnyway.text()) } },
        dismissButton = { TextButton(onClick = cancel) { Text(JournalMessage.Cancel.text()) } },
    )
}

@Composable
private fun EntryDateAndTime(draft: EntryDraft, zone: ZoneId, change: ((EntryDraft) -> EntryDraft) -> Unit) {
    val defaultTime = { defaultEntryTime(LocalTime.now(zone)) }
    val end = draft.endTime
    Column {
        val dateLabel = if (draft.type == EntryType.Calendar) JournalMessage.StartDate else JournalMessage.Date
        JournalDateButton(dateLabel.text(), draft.date) { date -> change { it.copy(date = date) } }
        if (draft.type == EntryType.Calendar) {
            EntryTimeRow(JournalMessage.StartTime.text(), draft.time, defaultTime,
                shift = { minutes -> change { it.shiftTimeBy(minutes, LocalTime.now(zone)) } },
                select = { time -> change { it.copy(time = time) } })
            if (end == null) {
                TextButton(onClick = {
                    change {
                        val finish = it.date.atTime(it.time ?: defaultTime()).plusMinutes(30)
                        it.copy(endDate = finish.toLocalDate(), endTime = finish.toLocalTime())
                    }
                }) { Text(JournalMessage.AddEndTime.text()) }
            } else {
                JournalDateButton(JournalMessage.EndDate.text(), draft.endDate ?: draft.date) { date -> change { it.copy(endDate = date) } }
                EntryTimeRow(JournalMessage.To.text(), end, defaultTime, isEnd = true, shift = { minutes ->
                    change {
                        val finish = (it.endDate ?: it.date).atTime(end).plusMinutes(minutes)
                        it.copy(endDate = finish.toLocalDate(), endTime = finish.toLocalTime())
                    }
                }, select = { time -> change { it.copy(endTime = time) } })
                TextButton(onClick = { change { it.copy(endDate = null, endTime = null) } }) { Text(JournalMessage.RemoveEndTime.text()) }
            }
            return@Column
        }
        if (draft.type == EntryType.Other) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(end == null, onClick = { change { it.copy(endTime = null) } }, label = { Text(JournalMessage.Time.text()) })
                FilterChip(end != null, onClick = {
                    if (end == null) change { it.copy(endTime = (it.time ?: defaultTime()).plusMinutes(30)) }
                }, label = { Text(JournalMessage.TimeRange.text()) })
            }
        }
        EntryTimeRow(if (end == null) JournalMessage.Time.text() else JournalMessage.From.text(), draft.time, defaultTime,
            shift = { minutes -> change { it.shiftTimeBy(minutes, LocalTime.now(zone)) } },
            select = { time -> change { it.copy(time = time) } })
        if (end != null) {
            EntryTimeRow(JournalMessage.To.text(), end, defaultTime, isEnd = true,
                shift = { minutes -> change { it.copy(endTime = it.endTime?.plusMinutes(minutes)) } },
                select = { time -> change { it.copy(endTime = time) } })
            if (draft.time?.let { end < it } == true) Text(JournalMessage.EndsTheNextDay.text(), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EntryTimeRow(
    label: String,
    current: LocalTime?,
    defaultTime: () -> LocalTime,
    isEnd: Boolean = false,
    shift: (Long) -> Unit,
    select: (LocalTime) -> Unit,
) {
    val dialogContext = journalPickerContext()
    Row(verticalAlignment = Alignment.CenterVertically) {
        HourArrow("‹", if (isEnd) JournalMessage.MoveTheEndFiveMinutesEarlier.text() else JournalMessage.MoveFiveMinutesEarlier.text()) { shift(-5) }
        OutlinedButton(modifier = Modifier.weight(1f, fill = false), onClick = {
            val time = current ?: defaultTime()
            TimePickerDialog(
                dialogContext,
                { _, hour, minute ->
                    // Accepting the displayed minute preserves any finer source precision.
                    select(current?.takeIf { it.hour == hour && it.minute == minute } ?: LocalTime.of(hour, minute))
                },
                time.hour,
                time.minute,
                true,
            ).show()
        }) {
            Text(current?.let { "$label · ${it.format(timeFormat)}" } ?: JournalMessage.TimeUnknown.text())
        }
        HourArrow("›", if (isEnd) JournalMessage.MoveTheEndFiveMinutesLater.text() else JournalMessage.MoveFiveMinutesLater.text()) { shift(5) }
    }
}

@Composable
private fun HourArrow(symbol: String, description: String, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.semantics { contentDescription = description }) {
        Text(symbol, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
internal fun JournalDateButton(label: String, date: LocalDate, change: (LocalDate) -> Unit) {
    OutlinedButton(onClick = journalDatePicker(date, change = change)) { Text("$label · ${date.displayDate()}") }
}

@Composable
internal fun journalDatePicker(date: LocalDate, latest: LocalDate? = null, change: (LocalDate) -> Unit): () -> Unit {
    val dialogContext = journalPickerContext()
    return {
        val picker = DatePickerDialog(
            dialogContext,
            { _, year, month, day -> change(LocalDate.of(year, month + 1, day)) },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth,
        )
        latest?.let { picker.datePicker.maxDate = it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        picker.show()
    }
}

@Composable
private fun journalPickerContext(): ContextThemeWrapper {
    val context = LocalContext.current
    val night = LocalJournalNight.current
    val locale = JournalLanguage.locale
    return remember(context, night, locale) {
        ContextThemeWrapper(context, if (night) R.style.Theme_MilkyRhythm_Picker_Night else R.style.Theme_MilkyRhythm_Picker).apply {
            applyOverrideConfiguration(Configuration().apply { setLocale(locale) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceField(field: EntryField, selected: String, select: (String) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(field.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                field.choices.forEach { (value, label) ->
                    FilterChip(selected == value, onClick = { select(value) }, label = { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun TextField(field: EntryField, value: String, error: String?, change: (String) -> Unit) {
    val label = if (field.unit.isEmpty()) field.label else "${field.label} (${field.unit})"
    val keyboard = when (field.input) {
        FieldInput.PositiveInteger, FieldInput.SignedInteger, FieldInput.Volume -> KeyboardType.Number
        FieldInput.Note, FieldInput.Title, FieldInput.Choice -> KeyboardType.Text
    }
    val multiline = field.input == FieldInput.Note
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var editor by rememberSaveable(field, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(value, TextRange(value.length)))
    }
    val current = if (editor.text == value) editor else TextFieldValue(value, TextRange(value.length))
    val update = { next: TextFieldValue ->
        editor = next
        if (next.text != value) change(next.text)
    }
    val extraKey = when (field.input) {
        FieldInput.Volume -> JournalLanguage.decimalSeparator.toString()
        FieldInput.SignedInteger -> "±"
        else -> null
    }
    OutlinedTextField(
        value = current,
        onValueChange = update,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        label = { Text(label) },
        singleLine = !multiline,
        minLines = if (multiline) 2 else 1,
        maxLines = if (multiline) 5 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        trailingIcon = extraKey?.let { key ->
            {
                val description = if (field.input == FieldInput.Volume) JournalMessage.InsertDecimalSeparator.text() else JournalMessage.ChangeTheSign.text()
                IconButton(
                    onClick = {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                        if (field.input == FieldInput.Volume) {
                            val before = current.text.take(current.selection.min)
                            val after = current.text.drop(current.selection.max)
                            if ((before + after).none { it == ',' || it == '.' }) {
                                val prefix = before.ifEmpty { "0" } + key
                                update(TextFieldValue(prefix + after, TextRange(prefix.length)))
                            }
                        } else {
                            val digits = current.text.removePrefix("-").removePrefix("+")
                            val signed = if (current.text.startsWith("-")) digits else "-$digits"
                            val cursor = (current.selection.end + signed.length - current.text.length).coerceIn(0, signed.length)
                            update(TextFieldValue(signed, TextRange(cursor)))
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = description },
                ) {
                    Text(key, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
                }
            }
        },
        isError = error != null,
        supportingText = error?.let { message -> { ErrorText(message) } },
    )
}

@Composable
internal fun EntryDetails(
    entry: JournalEntry?,
    zone: ZoneId,
    back: (() -> Unit)?,
    edit: () -> Unit,
    delete: () -> Unit,
) {
    var confirming by rememberSaveable(entry?.id) { mutableStateOf(false) }
    Screen {
        ScreenTitle(entry?.displayTitle ?: JournalMessage.Entry.text(), back)
        if (entry == null) {
            Text(JournalMessage.ThisEntryWasDeleted.text())
            return@Screen
        }
        Text(entry.dateAndTime(zone))
        if (entry.isEmptyDiaper) Text(JournalMessage.EmptyDiaperNoPeeOrPoop.text())
        if (entry.pending) Text(JournalMessage.WaitingToSync.text(), color = MaterialTheme.colorScheme.primary)
        for ((field, value) in entry.fields) if (field != EntryField.Title) DetailField(field.label, field.display(value))
        entry.imported.note?.let { DetailField(JournalMessage.SourceNote.text(), it) }
        entry.imported.bottleMinutes?.let { DetailField(JournalMessage.BottleFeedingDuration.text(), "$it min") }
        entry.imported.pumpingEnd?.atZone(zone)?.let {
            DetailField(JournalMessage.PumpingEnd.text(), "${it.toLocalDate().displayDate()} · ${it.format(timeFormat)}")
        }
        FilledTonalButton(onClick = edit, modifier = Modifier.fillMaxWidth()) { Text(JournalMessage.Edit.text()) }
        OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
            Text(JournalMessage.Delete.text(), color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirming && entry != null) {
        ConfirmDeleteEntry({ confirming = false }, delete)
    }
}

@Composable
internal fun ConfirmDeleteEntry(dismiss: () -> Unit, delete: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(JournalMessage.DeleteEntryQuestion.text()) },
        text = { Text(JournalMessage.TheEntryWillBeRemovedFrom.text()) },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                delete()
            }) {
                Text(JournalMessage.DeleteEntry.text(), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(JournalMessage.Cancel.text()) } },
    )
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(value)
    }
}
