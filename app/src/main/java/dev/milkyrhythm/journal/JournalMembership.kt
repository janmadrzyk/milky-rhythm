package dev.milkyrhythm.journal

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.TransactionOptions
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

internal data class ChildProfile(val name: String, val date: LocalDate, val sex: ChildSex, val weightGrams: Long) {
    val fields: Map<String, Any> get() = mapOf(
        "childName" to name.trim(),
        "birthDate" to date.toString(),
        "childSex" to sex.key,
        "birthWeightGrams" to weightGrams,
    )
}

internal class JournalMembership(private val firestore: FirebaseFirestore) {
    fun journal(id: String) = firestore.collection("journals").document(id)
    fun account(uid: String) = firestore.collection("journalMembership").document(uid)
    private val invitationOptions = TransactionOptions.Builder().setMaxAttempts(1).build()

    private fun invitation(code: String) = firestore.collection("journalInvites").document(code)

    fun create(uid: String, profile: ChildProfile, zone: ZoneId, withDemo: Boolean = false) = firestore.runBatch { batch ->
        val fields = profile.fields + mapOf("members" to listOf(uid), "zoneId" to zone.id)
        batch.set(journal(uid), if (withDemo) fields + ("demoSeedDay" to 0) else fields)
        batch.set(account(uid), mapOf("journalId" to uid))
    }

    // Store each group and its checkpoint together. Another device can safely resume the same import.
    fun importDemoBatch(uid: String) = firestore.runTransaction { transaction ->
        val document = journal(uid)
        val data = transaction.get(document)
        val next = data.getLong("demoSeedDay")?.toInt() ?: return@runTransaction false
        val birth = LocalDate.parse(requireNotNull(data.getString("birthDate")))
        val zone = ZoneId.of(requireNotNull(data.getString("zoneId")))
        val days = ChronoUnit.DAYS.between(birth, birth.plusMonths(2)).toInt() + 1
        val end = minOf(next + DemoJournal.daysPerBatch, days)
        for (day in next until end) {
            for (event in DemoJournal.entries(birth, day)) {
                val time = event.date.atTime(event.time).atZone(zone).toInstant()
                transaction.set(document.collection("entries").document(event.id), event.fields + mapOf(
                    "type" to event.type.key, "eventDate" to event.date.toString(),
                    "eventTime" to Timestamp(time.epochSecond, time.nano), "lastEditedBy" to uid,
                ))
            }
        }
        transaction.update(document, "demoSeedDay", if (end < days) end else FieldValue.delete())
        end < days
    }

    // Invitations require a server commit and must never be queued for offline replay.
    fun issue(journalId: String, code: String) = firestore.runTransaction(invitationOptions) { transaction ->
        transaction.set(invitation(code), mapOf("journalId" to journalId, "createdAt" to FieldValue.serverTimestamp()))
        code
    }

    fun join(uid: String, code: String) = firestore.runTransaction(invitationOptions) { transaction ->
        val invite = invitation(code)
        val journalId = transaction.get(invite).getString("journalId")
            ?: throw FirebaseFirestoreException("Invitation unavailable", FirebaseFirestoreException.Code.NOT_FOUND)
        transaction.update(journal(journalId), "members", FieldValue.arrayUnion(uid))
        transaction.set(account(uid), mapOf("journalId" to journalId, "inviteCode" to code))
        transaction.delete(invite)
        journalId
    }

    companion object {
        val codePattern = Regex("[0-9a-f]{32}")

        fun newCode(): String = UUID.randomUUID().toString().replace("-", "")
    }
}
