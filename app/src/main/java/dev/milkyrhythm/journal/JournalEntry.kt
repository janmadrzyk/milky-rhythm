package dev.milkyrhythm.journal

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val diaperAmounts = mapOf(
    "" to JournalMessage.None, "small" to JournalMessage.Small, "medium" to JournalMessage.Medium,
    "large" to JournalMessage.Large, "unspecified" to JournalMessage.NotSpecified,
)

internal fun BigDecimal.formatVolume(): String = stripTrailingZeros().toPlainString().replace('.', JournalLanguage.decimalSeparator)

enum class FieldInput { Choice, PositiveInteger, SignedInteger, Volume, Title, Note }

internal enum class PumpDevice(val key: String, val labelMessage: JournalMessage, val marker: String) {
    Medela("medela", JournalMessage.Medela, "M"),
    Canpol("canpol", JournalMessage.Canpol, "C"),
    Unspecified("unspecified", JournalMessage.Unspecified, "•");

    val label: String get() = labelMessage.text()
}

enum class EntryField(
    val key: String,
    private val labelMessage: JournalMessage,
    val input: FieldInput,
    val unit: String = "",
    private val choiceMessages: Map<String, JournalMessage> = emptyMap(),
) {
    Pee("pee", JournalMessage.Pee, FieldInput.Choice, choiceMessages = diaperAmounts),
    Poo("poo", JournalMessage.Poop, FieldInput.Choice, choiceMessages = diaperAmounts),
    LeftMinutes("leftMinutes", JournalMessage.LeftBreast, FieldInput.PositiveInteger, "min"),
    RightMinutes("rightMinutes", JournalMessage.RightBreast, FieldInput.PositiveInteger, "min"),
    WeightDifference("weightDifferenceGrams", JournalMessage.WeightChangeAfterFeeding, FieldInput.SignedInteger, "g"),
    WeightGrams("weightGrams", JournalMessage.Weight, FieldInput.PositiveInteger, "g"),
    DrunkVolume("volumeMl", JournalMessage.AmountTaken, FieldInput.Volume, "ml"),
    FormulaVolume("formulaMl", JournalMessage.Formula, FieldInput.Volume, "ml"),
    SupplementExpressedVolume("expressedMl", JournalMessage.ExpressedMilk, FieldInput.Volume, "ml"),
    ExpressedVolume("volumeMl", JournalMessage.AmountExpressed, FieldInput.Volume, "ml"),
    Milk("milkType", JournalMessage.MilkType, FieldInput.Choice, choiceMessages = mapOf(
        "" to JournalMessage.ValueNotRecorded, "expressed" to JournalMessage.Expressed, "formula" to JournalMessage.FormulaChoice,
    )),
    Breast("breast", JournalMessage.Breast, FieldInput.Choice, choiceMessages = mapOf(
        "" to JournalMessage.ValueNotRecorded, "left" to JournalMessage.Left, "right" to JournalMessage.Right, "both" to JournalMessage.Both,
    )),
    PumpingDevice("pumpDevice", JournalMessage.BreastPump, FieldInput.Choice, choiceMessages = PumpDevice.entries.associate { it.key to it.labelMessage }),
    Title("title", JournalMessage.EventTitle, FieldInput.Title),
    Note("note", JournalMessage.Note, FieldInput.Note);

    val label: String get() = labelMessage.text()

    val choices: Map<String, String> get() = choiceMessages.mapValues { it.value.text() }

    fun formatInput(value: Any?): String = when {
        value == null -> ""
        input == FieldInput.Volume && value is Number ->
            value.toDouble().toBigDecimal().formatVolume()
        else -> value.toString()
    }

    fun display(value: Any): String = when {
        input == FieldInput.Choice -> choiceMessages[formatInput(value)]?.text() ?: formatInput(value)
        unit.isNotEmpty() -> "${formatInput(value)} $unit"
        else -> formatInput(value)
    }

    fun parse(value: String): Any? = when (input) {
        FieldInput.Choice -> value.takeIf(choiceMessages::containsKey)
        FieldInput.PositiveInteger -> value.trim().toLongOrNull()?.takeIf { it > 0 }
        FieldInput.SignedInteger -> value.trim().toLongOrNull()
        FieldInput.Volume -> value.trim().takeIf(decimalPattern::matches)
            ?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }
        FieldInput.Title -> value.trim().takeIf { it.isNotEmpty() && it.length <= 120 && it.none(Char::isISOControl) }
        FieldInput.Note -> value
    }

    fun validationError(): String = when (input) {
        FieldInput.PositiveInteger -> if (this == WeightGrams) JournalMessage.PositiveWeightValidation.text()
            else JournalMessage.PositiveMinutesValidation.text()
        FieldInput.SignedInteger -> JournalMessage.WeightChangeValidation.text()
        FieldInput.Volume -> JournalMessage.VolumeValidation.text()
        FieldInput.Title -> JournalMessage.CalendarTitleValidation.text()
        FieldInput.Choice, FieldInput.Note -> JournalMessage.CheckFieldValue.text(label)
    }

    private companion object {
        val decimalPattern = Regex("[0-9]+([.,][0-9]+)?")
    }
}

enum class EntryType(val key: String, private val labelMessage: JournalMessage, vararg val fields: EntryField) {
    Diaper("diaper", JournalMessage.Diaper, EntryField.Pee, EntryField.Poo),
    Breastfeeding("breastfeeding", JournalMessage.Breastfeeding,
        EntryField.LeftMinutes, EntryField.RightMinutes, EntryField.WeightDifference, EntryField.Note),
    Supplement("supplement", JournalMessage.SupplementalFeeding, EntryField.FormulaVolume, EntryField.SupplementExpressedVolume,
        EntryField.DrunkVolume, EntryField.Milk, EntryField.Note),
    Pumping("pumping", JournalMessage.Pumping, EntryField.Breast, EntryField.PumpingDevice, EntryField.ExpressedVolume, EntryField.Note),
    Weight("weight", JournalMessage.WeightMeasurement, EntryField.WeightGrams),
    Other("other", JournalMessage.OtherEvent, EntryField.Note),
    Calendar("calendar", JournalMessage.CalendarEvent, EntryField.Title, EntryField.Note);

    val label: String get() = labelMessage.text()
}

data class JournalEntry(
    val id: String,
    val type: EntryType,
    val date: LocalDate,
    val instant: Instant?,
    val fields: Map<EntryField, Any>,
    val pending: Boolean,
    val imported: ImportedEntryDetails = ImportedEntryDetails(),
    val lastEditedBy: String? = null,
    val endInstant: Instant? = null,
    val isEmptyDiaper: Boolean = false,
) {
    val weightGrams: Long?
        get() = if (type == EntryType.Weight) (fields[EntryField.WeightGrams] as? Long)?.takeIf { it > 0 } else null

    val displayTitle: String get() = (fields[EntryField.Title] as? String) ?: type.label

    companion object {
        fun fromDocument(document: DocumentSnapshot): JournalEntry? {
            val type = EntryType.entries.find { it.key == document.getString("type") } ?: return null
            val date = document.getString("eventDate")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            return JournalEntry(
                id = document.id,
                type = type,
                date = date,
                instant = document.getTimestamp("eventTime")?.let {
                    Instant.ofEpochSecond(it.seconds, it.nanoseconds.toLong())
                },
                fields = buildMap {
                    for (field in type.fields) {
                        document.get(field.key)?.let { put(field, it) }
                    }
                },
                pending = document.metadata.hasPendingWrites(),
                lastEditedBy = document.getString("lastEditedBy"),
                isEmptyDiaper = type == EntryType.Diaper && document.getBoolean("emptyDiaper") == true,
                endInstant = document.getTimestamp("eventEndTime")?.let {
                    Instant.ofEpochSecond(it.seconds, it.nanoseconds.toLong())
                },
                imported = ImportedEntryDetails(
                    order = document.getLong("importInfo.order"),
                    note = document.getString("importInfo.note") ?: document.getString("sourceDetail"),
                    bottleMinutes = document.getLong("importInfo.bottleMinutes"),
                    pumpingEnd = document.getTimestamp("importInfo.pumpingEnd")?.let {
                        Instant.ofEpochSecond(it.seconds, it.nanoseconds.toLong())
                    },
                ),
            )
        }

        val newestFirst = compareByDescending<JournalEntry> { it.date }
            .thenByDescending { it.instant }
            .thenBy { it.imported.order ?: Long.MAX_VALUE }
            .thenBy { it.id }
    }
}

data class ImportedEntryDetails(
    val order: Long? = null,
    val note: String? = null,
    val bottleMinutes: Long? = null,
    val pumpingEnd: Instant? = null,
)

data class DraftError(val message: String, val field: EntryField? = null)

data class EntryDraft(
    val id: String,
    val type: EntryType,
    val date: LocalDate,
    val time: LocalTime?,
    val original: JournalEntry? = null,
    val values: Map<EntryField, String> = emptyMap(),
    val error: DraftError? = null,
    val endTime: LocalTime? = null,
    val endDate: LocalDate? = null,
) {
    val visibleFields: List<EntryField>
        get() {
            if (type != EntryType.Supplement) return type.fields.toList()
            val legacy = original?.fields.orEmpty().keys.any { it == EntryField.DrunkVolume || it == EntryField.Milk }
            return if (legacy) listOf(EntryField.DrunkVolume, EntryField.Milk, EntryField.Note)
            else listOf(EntryField.FormulaVolume, EntryField.SupplementExpressedVolume, EntryField.Note)
        }

    val canSave: Boolean
        get() = when (type) {
            EntryType.Weight -> !values[EntryField.WeightGrams].isNullOrBlank()
            EntryType.Calendar -> !values[EntryField.Title].isNullOrBlank()
            else -> true
        }

    fun write(zone: ZoneId): DraftWrite {
        val fields = mutableMapOf<String, Any>()
        if (original == null) fields["type"] = type.key
        val previousStart = original?.instant?.atZone(zone)
        val previousTime = previousStart?.toLocalTime()
        val start = time?.let { time ->
            date.atTime(time).let { local ->
                val offsets = zone.rules.getValidOffsets(local)
                val offset = offsets.find { it == previousStart?.offset } ?: offsets.firstOrNull()
                    ?: return DraftWrite.Invalid(DraftError(JournalMessage.TimeDoesNotExist.text()))
                local.toInstant(offset)
            }
        }
        if (original?.date != date || previousTime != time) {
            fields["eventDate"] = date.toString()
            if (start != null) fields["eventTime"] = Timestamp(start.epochSecond, start.nano)
        }
        if (type == EntryType.Other || type == EntryType.Calendar) {
            if (time == null || start == null) return DraftWrite.Invalid(DraftError(JournalMessage.ChooseATimeForTheEvent.text()))
            val previousEnd = original?.endInstant
            if (endTime == null) {
                if (previousEnd != null) fields["eventEndTime"] = FieldValue.delete()
            } else {
                if (type == EntryType.Other && endTime == time) return DraftWrite.Invalid(DraftError(JournalMessage.ChooseADifferentEndTime.text()))
                val finishDate = if (type == EntryType.Calendar) endDate ?: date
                    else if (endTime < time) date.plusDays(1) else date
                val local = finishDate.atTime(endTime)
                val offsets = zone.rules.getValidOffsets(local)
                val offset = offsets.find { it == previousEnd?.atZone(zone)?.offset } ?: offsets.firstOrNull()
                    ?: return DraftWrite.Invalid(DraftError(JournalMessage.EndTimeDoesNotExist.text()))
                val end = local.toInstant(offset)
                if (end <= start) return DraftWrite.Invalid(DraftError(JournalMessage.TheEventMustEndAfterIt.text()))
                if (end != previousEnd) fields["eventEndTime"] = Timestamp(end.epochSecond, end.nano)
            }
        }

        if (type == EntryType.Calendar && EntryField.Title.parse(values[EntryField.Title].orEmpty()) == null) {
            return DraftWrite.Invalid(DraftError(EntryField.Title.validationError(), EntryField.Title))
        }

        for (field in visibleFields) {
            val oldValue = original?.fields?.get(field)
            val raw = values[field].orEmpty()
            if (raw == field.formatInput(oldValue)) continue
            if (raw.isBlank()) {
                if (oldValue != null) fields[field.key] = FieldValue.delete()
            } else {
                val value = field.parse(raw)
                    ?: return DraftWrite.Invalid(DraftError(field.validationError(), field))
                if (field.formatInput(value) != field.formatInput(oldValue)) fields[field.key] = value
            }
        }
        if (type == EntryType.Diaper) {
            val empty = values[EntryField.Pee].isNullOrBlank() && values[EntryField.Poo].isNullOrBlank()
            val wasEmpty = original?.isEmptyDiaper == true
            if (empty != wasEmpty) fields["emptyDiaper"] = if (empty) true else FieldValue.delete()
        }
        return DraftWrite.Valid(fields)
    }
}

sealed interface DraftWrite {
    data class Valid(val fields: Map<String, Any>) : DraftWrite
    data class Invalid(val error: DraftError) : DraftWrite
}
