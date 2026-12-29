package dev.milkyrhythm.journal

import android.app.Application
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Patterns
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Access { Starting, SignedOut, Checking, NoJournal, Ready, Denied, Unavailable }
enum class Page { Home, ChildProfile, JoinJournal, Invite, ChooseEntry, EntryForm, Statistics, Weight, History, Timeline, Calendar, DailyCharts, Report, EntryDetails }

sealed interface ReportExportStatus {
    data object Idle : ReportExportStatus
    data object ChoosingFile : ReportExportStatus
    data object Writing : ReportExportStatus
    data object Failed : ReportExportStatus
    data class Saved(val uri: Uri, val filename: String?) : ReportExportStatus
}

data class JournalState(
    val access: Access = Access.Starting,
    val page: Page = Page.Home,
    val timelineOrigin: Page = Page.Statistics,
    val timelineFocus: TimelineFocus? = null,
    val timelineSession: String = UUID.randomUUID().toString(),
    val calendarDate: LocalDate? = null,
    val calendarFocus: String? = null,
    val email: String? = null,
    val accountId: String? = null,
    val journalId: String? = null,
    val invitationCode: String? = null,
    val invitationError: String? = null,
    val workingWithInvitation: Boolean = false,
    val signingIn: Boolean = false,
    val loginError: String? = null,
    val zone: ZoneId? = null,
    val birthDate: LocalDate? = null,
    val childName: String? = null,
    val childSex: ChildSex? = null,
    val birthWeightGrams: Long? = null,
    val demoBirthDate: LocalDate? = null,
    val demoImportPending: Boolean = false,
    val profileSaving: Boolean = false,
    val profileError: String? = null,
    val memberIds: List<String> = emptyList(),
    val draft: EntryDraft? = null,
    val nearbyEntryWarning: JournalEntry? = null,
    val selectedId: String? = null,
    val entryOrigin: Page = Page.History,
    val entryFormBack: Page = Page.ChooseEntry,
    val statisticsPeriod: StatisticsPeriod = StatisticsPeriod.All,
    val hiddenTimelineLayers: Set<TimelineLayer> = emptySet(),
    val reportExport: ReportExportStatus = ReportExportStatus.Idle,
    val entries: List<JournalEntry> = emptyList(),
    val historyObserved: Boolean = false,
    val historyLoaded: Boolean = false,
    val profileCached: Boolean = true,
    val historyCached: Boolean = true,
    val historyPending: Boolean = false,
    val pendingMutations: Int = 0,
    val restoringMutations: Boolean = false,
    val syncError: String? = null,
) {
    val canNavigateBack: Boolean get() = !profileSaving

    internal fun beginInvitation(isConnected: Boolean): JournalState = copy(
        workingWithInvitation = isConnected,
        invitationError = if (isConnected) null else JournalMessage.InvitationNeedsNetwork.text(),
    )

    val canInvite: Boolean get() = journalId == accountId && memberIds.size == 1
    val accountName: String? get() = accountId?.let(::memberName)

    internal fun memberName(uid: String): String? {
        val index = memberIds.indexOf(uid)
        return DemoCaregiver.entries.getOrNull(index)?.label
            ?: if (index >= 0) JournalMessage.Parent.text(index + 1) else null
    }

    val hasChildProfile: Boolean get() =
        !childName.isNullOrBlank() && birthDate != null && childSex != null && birthWeightGrams != null
    val fromCache: Boolean get() = profileCached || historyCached
    val pending: Boolean get() = historyPending || pendingMutations > 0 || restoringMutations
    val selectedEntry: JournalEntry? get() = entries.find { it.id == selectedId }
}

class JournalViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MilkyRhythmApplication
    private val auth = app.auth
    private val membership = JournalMembership(app.firestore)
    private val journal get() = membership.journal(requireNotNull(state.value.journalId))
    private val entries get() = journal.collection("entries")
    private val preferences = app.getSharedPreferences("journal_access", Application.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(JournalState())
    val state = mutableState.asStateFlow()

    private var profileListener: ListenerRegistration? = null
    private var historyListener: ListenerRegistration? = null
    private var sessionUid: String? = null
    private var invitationRequest = 0L
    private var backgroundedAt: Long? = null
    private var reportForPicker: JournalReport? = null
    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user?.uid != sessionUid || state.value.access == Access.Starting) {
            closeListeners()
            reportForPicker = null
            invitationRequest++
            sessionUid = user?.uid
            mutableState.value = if (user == null) {
                JournalState(access = Access.SignedOut)
            } else {
                JournalState(access = Access.Checking, email = user.email)
            }
            user?.let { findJournal(it.uid) }
        }
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    internal fun signIn(caregiver: DemoCaregiver) =
        authenticate(caregiver.email, JournalFirebase.DEMO_PASSWORD, create = false)

    internal fun authenticate(email: String, password: String, create: Boolean) {
        if (state.value.signingIn || state.value.access != Access.SignedOut) return
        val address = email.trim()
        val invalid = when {
            !Patterns.EMAIL_ADDRESS.matcher(address).matches() -> JournalMessage.InvalidEmail
            password.length < 6 -> JournalMessage.PasswordHint
            else -> null
        }
        if (invalid != null) {
            mutableState.update { it.copy(loginError = invalid.text()) }
            return
        }
        mutableState.update { it.copy(signingIn = true, loginError = null) }
        val login = if (create) auth.createUserWithEmailAndPassword(address, password)
            else auth.signInWithEmailAndPassword(address, password)
        login.addOnFailureListener { error ->
            val message = when ((error as? FirebaseAuthException)?.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" -> JournalMessage.EmailAlreadyUsed
                "ERROR_INVALID_EMAIL" -> JournalMessage.InvalidEmail
                "ERROR_WEAK_PASSWORD" -> JournalMessage.PasswordHint
                "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
                    JournalMessage.InvalidSignIn
                else -> JournalMessage.AuthUnavailable
            }
            mutableState.update { it.copy(signingIn = false, loginError = message.text()) }
        }
    }

    private fun findJournal(uid: String) {
        membership.account(uid).get().addOnCompleteListener { result ->
            if (sessionUid != uid) return@addOnCompleteListener
            val snapshot = if (result.isSuccessful) result.result else null
            val previouslyVerified = preferences.getString(VERIFIED_UID, null) == uid
            if (snapshot == null || (snapshot.metadata.isFromCache && !previouslyVerified)) {
                clearAccess(Access.Unavailable)
                return@addOnCompleteListener
            }
            val id = snapshot.getString("journalId")
            when {
                id != null -> connectToJournal(uid, id)
                snapshot.metadata.isFromCache -> clearAccess(Access.Unavailable)
                else -> mutableState.update {
                    it.copy(access = Access.NoJournal, zone = ZoneId.systemDefault(), accountId = uid)
                }
            }
        }
    }

    private fun connectToJournal(uid: String, id: String) {
        mutableState.update {
            JournalState(access = Access.Checking, email = it.email, journalId = id)
        }
        listenToProfile(uid)
    }

    internal fun saveChildProfile(name: String, date: LocalDate, sex: ChildSex, grams: Long) {
        saveChildProfile(ChildProfile(name, date, sex, grams))
    }

    internal fun openDemoJournal() {
        val current = state.value
        if (current.access != Access.NoJournal) return
        val zone = requireNotNull(current.zone)
        if (!hasNetwork()) {
            mutableState.update { it.copy(profileError = JournalMessage.ImportDemoFailed.text()) }
            return
        }
        saveChildProfile(DemoJournal.profile(LocalDate.now(zone)), withDemo = true)
    }

    private fun saveChildProfile(profile: ChildProfile, withDemo: Boolean = false) {
        val uid = sessionUid ?: return
        val current = state.value
        if (current.access !in setOf(Access.Ready, Access.NoJournal) || current.profileSaving || current.demoImportPending ||
            (current.access == Access.NoJournal && current.workingWithInvitation)) return
        if (current.access == Access.Ready && current.profileCached) {
            mutableState.update { it.copy(profileError = JournalMessage.ConnectToFirebaseToSaveThe.text()) }
            return
        }
        val creating = current.access == Access.NoJournal
        mutableState.update { it.copy(profileSaving = true, profileError = null) }
        val task = if (creating) membership.create(uid, profile, requireNotNull(current.zone), withDemo)
            else journal.update(profile.fields)
        task.addOnCompleteListener { result ->
            if (sessionUid != uid) return@addOnCompleteListener
            if (result.isSuccessful && creating) {
                connectToJournal(uid, uid)
            } else {
                mutableState.update {
                    if (result.isSuccessful) it.copy(profileSaving = false, page = Page.Home)
                    else it.copy(profileSaving = false,
                        profileError = (if (withDemo) JournalMessage.ImportDemoFailed else JournalMessage.SaveProfileFailed).text())
                }
            }
        }
    }

    internal fun resumeDemoJournal() {
        val uid = sessionUid ?: return
        val current = state.value
        if (!current.demoImportPending || current.profileSaving || current.journalId != uid) return
        if (!hasNetwork()) {
            mutableState.update { it.copy(profileError = JournalMessage.ImportDemoFailed.text()) }
            return
        }
        mutableState.update { it.copy(profileSaving = true, profileError = null) }
        importDemoBatch(uid)
    }

    private fun importDemoBatch(uid: String) {
        membership.importDemoBatch(uid).addOnCompleteListener { result ->
            if (sessionUid != uid) return@addOnCompleteListener
            if (result.isSuccessful && result.result == true) {
                importDemoBatch(uid)
            } else {
                mutableState.update { it.copy(profileSaving = false,
                    profileError = if (result.isSuccessful) null else JournalMessage.ImportDemoFailed.text()) }
            }
        }
    }

    internal fun issueInvitation() {
        val uid = sessionUid ?: return
        val current = state.value
        val id = current.journalId ?: return
        if (!current.canInvite || current.workingWithInvitation || current.invitationCode != null) return
        val request = beginInvitation() ?: return
        membership.issue(id, JournalMembership.newCode()).addOnCompleteListener { result ->
            if (sessionUid != uid || invitationRequest != request) return@addOnCompleteListener
            mutableState.update {
                it.copy(
                    workingWithInvitation = false,
                    invitationCode = if (result.isSuccessful && it.canInvite) result.result else null,
                    invitationError = if (result.isSuccessful) null else invitationError(
                        result.exception, JournalMessage.InvitationFailed,
                    ),
                )
            }
        }
    }

    internal fun joinJournal(rawCode: String) {
        val uid = sessionUid ?: return
        val current = state.value
        if (current.access != Access.NoJournal || current.workingWithInvitation) return
        val code = rawCode.trim().lowercase(java.util.Locale.ROOT)
        if (!JournalMembership.codePattern.matches(code)) {
            mutableState.update { it.copy(invitationError = JournalMessage.InvalidInvitation.text()) }
            return
        }
        val request = beginInvitation() ?: return
        membership.join(uid, code).addOnCompleteListener { result ->
            if (sessionUid != uid || invitationRequest != request) return@addOnCompleteListener
            if (result.isSuccessful) {
                connectToJournal(uid, result.result)
            } else {
                val error = invitationError(result.exception, JournalMessage.JoinInvitationFailed, joining = true)
                mutableState.update { it.copy(workingWithInvitation = false, invitationError = error) }
            }
        }
    }

    private fun hasNetwork(): Boolean =
        app.getSystemService(ConnectivityManager::class.java).activeNetwork != null

    private fun beginInvitation(): Long? {
        val isConnected = hasNetwork()
        mutableState.update { it.beginInvitation(isConnected) }
        return if (isConnected) ++invitationRequest else null
    }

    private fun invitationError(error: Exception?, fallback: JournalMessage, joining: Boolean = false): String {
        val code = (error as? FirebaseFirestoreException)?.code
        val message = when {
            !hasNetwork() || code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> JournalMessage.InvitationNeedsNetwork
            joining && (code == FirebaseFirestoreException.Code.NOT_FOUND ||
                code == FirebaseFirestoreException.Code.PERMISSION_DENIED) -> JournalMessage.InvalidInvitation
            else -> fallback
        }
        return message.text()
    }

    fun signOut() {
        val current = state.value
        if (current.pending || current.profileSaving ||
            (current.access == Access.Ready && !current.historyObserved && !current.demoImportPending)) return
        closeListeners()
        reportForPicker = null
        preferences.edit { remove(VERIFIED_UID) }
        invitationRequest++
        sessionUid = null
        auth.signOut()
        mutableState.value = JournalState(access = Access.SignedOut)
    }

    fun retryAccess() {
        val uid = sessionUid ?: return
        closeListeners()
        mutableState.update { it.copy(access = Access.Checking) }
        findJournal(uid)
    }

    fun open(page: Page) {
        mutableState.update {
            it.copy(
                page = page,
                draft = null,
                selectedId = it.selectedId.takeIf { page == Page.EntryDetails },
                nearbyEntryWarning = null,
                timelineFocus = it.timelineFocus.takeIf { page == Page.Timeline },
                profileError = null,
                invitationCode = it.invitationCode.takeIf { page == Page.Invite },
                invitationError = null,
            )
        }
    }

    fun openTimeline() {
        mutableState.update { it.copy(page = Page.Timeline, timelineOrigin = it.page, timelineFocus = null) }
    }

    fun selectCalendarDate(date: LocalDate) {
        mutableState.update { it.copy(calendarDate = date, calendarFocus = null) }
    }

    fun clearCalendarFocus(id: String) {
        mutableState.update { if (it.calendarFocus == id) it.copy(calendarFocus = null) else it }
    }

    fun clearTimelineFocus(id: String) {
        mutableState.update { if (it.timelineFocus?.entryId == id) it.copy(timelineFocus = null) else it }
    }

    fun enterForeground() {
        val previous = backgroundedAt
        backgroundedAt = null
        if (previous != null && shouldReturnHome(SystemClock.elapsedRealtime() - previous)) {
            mutableState.update {
                it.copy(page = Page.Home, draft = null, selectedId = null, nearbyEntryWarning = null, timelineFocus = null,
                    timelineSession = UUID.randomUUID().toString())
            }
        }
    }

    fun leaveForeground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun showEntry(id: String) {
        mutableState.update { it.copy(page = Page.EntryDetails, selectedId = id, entryOrigin = it.page, timelineFocus = null) }
    }

    fun changeStatisticsPeriod(period: StatisticsPeriod) {
        mutableState.update { it.copy(statisticsPeriod = period) }
    }

    fun toggleTimelineLayer(layer: TimelineLayer) {
        mutableState.update {
            val hidden = it.hiddenTimelineLayers
            it.copy(hiddenTimelineLayers = if (layer in hidden) hidden - layer else hidden + layer)
        }
    }

    fun prepareReport(dates: JournalDateRange): String? {
        val current = state.value
        if (current.access != Access.Ready || (!current.historyLoaded && current.entries.isEmpty()) ||
            current.reportExport == ReportExportStatus.ChoosingFile || current.reportExport == ReportExportStatus.Writing) return null
        val report = JournalReport.capture(current, dates)
        reportForPicker = report
        mutableState.update { it.copy(reportExport = ReportExportStatus.ChoosingFile) }
        return report.filename
    }

    fun saveReport(uri: Uri?) {
        val report = reportForPicker ?: return
        reportForPicker = null
        if (state.value.access != Access.Ready) return
        if (uri == null) {
            mutableState.update { it.copy(reportExport = ReportExportStatus.Idle) }
            return
        }
        val uid = sessionUid
        mutableState.update { it.copy(reportExport = ReportExportStatus.Writing) }
        viewModelScope.launch {
            val result = try {
                val displayName = withContext(Dispatchers.IO) {
                    val reference = report.childSex?.loadWhoReference(app.resources)
                    val output = requireNotNull(app.contentResolver.openOutputStream(uri, "wt"))
                    output.use { writeJournalPdf(report, reference, it) }
                    runCatching {
                        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull()
                }
                ReportExportStatus.Saved(uri, displayName)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ReportExportStatus.Failed
            }
            if (sessionUid == uid && state.value.access == Access.Ready) mutableState.update { it.copy(reportExport = result) }
        }
    }

    fun newEntry(type: EntryType, date: LocalDate? = null) {
        val zone = state.value.zone ?: return
        val now = ZonedDateTime.now(zone)
        val draft = EntryDraft(
            id = entries.document().id,
            type = type,
            date = date ?: now.toLocalDate(),
            time = defaultEntryTime(now.toLocalTime()),
            values = if (type == EntryType.Pumping) mapOf(
                EntryField.Breast to "both", EntryField.PumpingDevice to PumpDevice.Unspecified.key,
            ) else emptyMap(),
        )
        mutableState.update {
            val shortcutOrigin = when (it.page) {
                Page.Timeline, Page.Weight, Page.Calendar -> it.page
                else -> null
            }
            it.copy(
                page = Page.EntryForm,
                draft = draft,
                selectedId = null,
                timelineFocus = null,
                entryOrigin = shortcutOrigin ?: Page.Home,
                entryFormBack = shortcutOrigin ?: Page.ChooseEntry,
            )
        }
    }

    fun editSelectedEntry() = editEntry(state.value.selectedId, Page.EntryDetails)

    fun editTimelineEntry(id: String) = editEntry(id, Page.Timeline)

    private fun editEntry(id: String?, returnTo: Page) {
        val current = state.value
        val entry = current.entries.find { it.id == id } ?: return
        val zone = current.zone ?: return
        val draft = EntryDraft(
            id = entry.id,
            type = entry.type,
            date = entry.date,
            time = entry.instant?.atZone(zone)?.toLocalTime(),
            original = entry,
            values = entry.fields.mapValues { (field, value) -> field.formatInput(value) },
            endTime = entry.endInstant?.atZone(zone)?.toLocalTime(),
            endDate = entry.endInstant?.atZone(zone)?.toLocalDate(),
        )
        mutableState.update {
            it.copy(
                page = Page.EntryForm,
                draft = draft,
                selectedId = entry.id,
                timelineFocus = null,
                entryOrigin = if (returnTo == Page.EntryDetails) it.entryOrigin else returnTo,
                entryFormBack = returnTo,
            )
        }
    }

    fun changeDraft(change: (EntryDraft) -> EntryDraft) {
        mutableState.update { current ->
            val draft = current.draft ?: return@update current
            current.copy(draft = change(draft).copy(error = null), nearbyEntryWarning = null)
        }
    }

    fun cancelNearbyEntryWarning() {
        mutableState.update { it.copy(nearbyEntryWarning = null) }
    }

    fun saveEntry() = saveEntry(confirmed = false)

    fun confirmNearbyEntry() {
        if (state.value.nearbyEntryWarning != null) saveEntry(confirmed = true)
    }

    private fun saveEntry(confirmed: Boolean) {
        val current = state.value
        val uid = sessionUid ?: return
        val draft = current.draft ?: return
        val zone = current.zone ?: return
        if (current.access != Access.Ready || !draft.canSave) return
        val fields = when (val write = draft.write(zone)) {
            is DraftWrite.Valid -> write.fields
            is DraftWrite.Invalid -> {
                mutableState.update { it.copy(draft = draft.copy(error = write.error)) }
                return
            }
        }
        if (fields.isEmpty()) {
            open(current.entryFormBack)
            return
        }
        val instant = (fields["eventTime"] as? com.google.firebase.Timestamp)?.let {
            Instant.ofEpochSecond(it.seconds, it.nanoseconds.toLong())
        } ?: draft.original?.instant
        if (!confirmed && draft.original == null) {
            val candidates = if (draft.type == EntryType.Calendar) current.entries.filter {
                it.displayTitle.equals(draft.values[EntryField.Title]?.trim(), ignoreCase = true)
            } else current.entries
            val near = instant?.let { nearbyEntry(candidates, draft.type, it) }
            if (near != null) {
                mutableState.update { it.copy(nearbyEntryWarning = near) }
                return
            }
        }
        val toCalendar = draft.type == EntryType.Calendar && (draft.original == null || current.entryOrigin == Page.Calendar)
        val focus = if (!toCalendar && draft.type != EntryType.Weight) TimelineFocus(draft.id, draft.date, instant) else null
        val destination = when {
            toCalendar -> Page.Calendar
            focus != null -> Page.Timeline
            draft.original == null && draft.type == EntryType.Weight -> Page.Weight
            else -> current.entryOrigin
        }
        val calendarDraft = draft.takeIf { toCalendar }
        beginMutation(destination, focus, calendarDraft)
        val document = entries.document(draft.id)
        val attributedFields = fields + ("lastEditedBy" to uid)
        val write = if (draft.original == null) document.set(attributedFields) else document.update(attributedFields)
        val error = if (draft.original == null) JournalMessage.AddEntryFailed.text() else JournalMessage.UpdateEntryFailed.text()
        observeMutation(uid, write, error, draft.original?.id, focus, calendarDraft?.id)
    }

    fun deleteSelectedEntry() = deleteEntry(state.value.selectedId)

    fun deleteEntry(id: String?) {
        val uid = sessionUid ?: return
        val current = state.value
        if (id == null || current.access != Access.Ready || current.entries.none { it.id == id }) return
        beginMutation(if (current.page == Page.Timeline) Page.Timeline else current.entryOrigin)
        observeMutation(uid, entries.document(id).delete(), JournalMessage.DeleteEntryFailed.text())
    }

    private fun beginMutation(destination: Page, focus: TimelineFocus? = null, calendarDraft: EntryDraft? = null) {
        mutableState.update {
            val revealed = if (focus == null) emptySet() else TimelineLane.entries
                .filter { lane -> it.draft?.type?.let(lane::includesType) == true }.map { lane -> lane.layer }.toSet()
            it.copy(
                page = destination,
                draft = null,
                nearbyEntryWarning = null,
                selectedId = null,
                timelineOrigin = if (focus != null && it.entryOrigin != Page.Timeline) it.entryOrigin else it.timelineOrigin,
                timelineFocus = focus,
                calendarDate = calendarDraft?.date ?: it.calendarDate,
                calendarFocus = calendarDraft?.id,
                hiddenTimelineLayers = it.hiddenTimelineLayers - revealed,
                pendingMutations = it.pendingMutations + 1,
                syncError = null,
            )
        }
    }

    private fun observeMutation(
        uid: String, task: Task<Void>, message: String, editedId: String? = null, focus: TimelineFocus? = null,
        calendarFocus: String? = null,
    ) {
        task.addOnCompleteListener { result ->
            if (sessionUid != uid || state.value.access != Access.Ready) return@addOnCompleteListener
            val errorCode = (result.exception as? FirebaseFirestoreException)?.code
            mutableState.update {
                it.copy(
                    pendingMutations = it.pendingMutations - 1,
                    timelineFocus = it.timelineFocus.takeUnless { target -> !result.isSuccessful && target == focus },
                    calendarFocus = it.calendarFocus.takeUnless { target -> !result.isSuccessful && target == calendarFocus },
                    syncError = when {
                        result.isSuccessful -> it.syncError
                        errorCode == FirebaseFirestoreException.Code.NOT_FOUND -> JournalMessage.TheEntryWasDeletedOnAnother.text()
                        else -> message
                    },
                )
            }
            if (editedId != null && errorCode == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                // Rules can reject the resulting create before Firestore checks update's existence precondition.
                entries.document(editedId).get(Source.SERVER).addOnSuccessListener { snapshot ->
                    if (sessionUid != uid || snapshot.exists()) return@addOnSuccessListener
                    mutableState.update {
                        if (it.syncError == message) it.copy(syncError = JournalMessage.TheEntryWasDeletedOnAnother.text()) else it
                    }
                }
            }
        }
    }

    private fun listenToProfile(uid: String) {
        profileListener = journal.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (sessionUid != uid) return@addSnapshotListener
            if (error != null) {
                handleReadFailure(error)
                return@addSnapshotListener
            }
            snapshot ?: return@addSnapshotListener
            val cached = snapshot.metadata.isFromCache
            val previouslyVerified = preferences.getString(VERIFIED_UID, null) == uid
            // A fresh login must pass Firestore rules before it can see a previous session's cache.
            if (cached && !previouslyVerified) return@addSnapshotListener
            if (!snapshot.exists()) {
                if (!cached) clearAccess(Access.Denied)
                return@addSnapshotListener
            }
            val zone = snapshot.getString("zoneId")?.let { value ->
                runCatching { ZoneId.of(value) }.getOrNull()
            }
            if (zone == null) {
                clearAccess(Access.Unavailable)
                return@addSnapshotListener
            }

            if (!cached) preferences.edit { putString(VERIFIED_UID, uid) }
            if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
            fun profileDate(field: String) = snapshot.getString(field)?.let { date ->
                runCatching { LocalDate.parse(date) }.getOrNull()
            }
            val members = (snapshot.get("members") as? List<*>).orEmpty().filterIsInstance<String>()
            val demoPending = snapshot.getLong("demoSeedDay") != null
            mutableState.update {
                it.copy(
                    access = Access.Ready, zone = zone, birthDate = profileDate("birthDate"),
                    childName = snapshot.getString("childName"),
                    childSex = ChildSex.entries.find { it.key == snapshot.getString("childSex") },
                    birthWeightGrams = snapshot.getLong("birthWeightGrams"),
                    demoBirthDate = profileDate("demoBirthDate"),
                    demoImportPending = demoPending,
                    memberIds = members, accountId = uid, profileCached = cached,
                    invitationCode = it.invitationCode.takeIf { members.size == 1 },
                )
            }
            if (demoPending) {
                if (!cached && state.value.profileError == null) resumeDemoJournal()
            } else if (historyListener == null) {
                listenToHistory(uid)
            }
        }
    }

    private fun listenToHistory(uid: String) {
        // Query metadata excludes locally deleted rows, so also monitor writes restored from disk.
        mutableState.update { it.copy(restoringMutations = true) }
        app.firestore.waitForPendingWrites().addOnCompleteListener {
            if (sessionUid == uid) mutableState.update { it.copy(restoringMutations = false) }
        }
        historyListener = entries.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (sessionUid != uid) return@addSnapshotListener
            if (error != null) {
                handleReadFailure(error)
                return@addSnapshotListener
            }
            snapshot ?: return@addSnapshotListener
            val cached = snapshot.metadata.isFromCache
            val historyKey = "history_loaded_$uid"
            if (!cached) preferences.edit { putBoolean(historyKey, true) }
            val history = snapshot.documents
                .mapNotNull(JournalEntry::fromDocument)
                .sortedWith(JournalEntry.newestFirst)
            mutableState.update {
                it.copy(
                    entries = history,
                    historyObserved = true,
                    historyLoaded = !cached || preferences.getBoolean(historyKey, false),
                    historyCached = cached,
                    historyPending = snapshot.metadata.hasPendingWrites(),
                )
            }
        }
    }

    private fun handleReadFailure(error: FirebaseFirestoreException) {
        if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            clearAccess(Access.Denied)
        } else {
            clearAccess(Access.Unavailable)
        }
    }

    private fun clearAccess(access: Access) {
        closeListeners()
        if (access == Access.Denied) preferences.edit { remove(VERIFIED_UID) }
        mutableState.value = JournalState(access = access, email = auth.currentUser?.email)
    }

    private fun closeListeners() {
        profileListener?.remove()
        historyListener?.remove()
        profileListener = null
        historyListener = null
    }

    override fun onCleared() {
        closeListeners()
        auth.removeAuthStateListener(authListener)
    }

    private companion object {
        const val VERIFIED_UID = "verified_uid"
    }
}
