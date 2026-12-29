package dev.milkyrhythm.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvitationNavigationTest {
    @Test
    fun disconnectedInvitationDoesNotStartProgressAndCanBeRetried() {
        val offline = JournalState(page = Page.Invite).beginInvitation(isConnected = false)

        assertFalse(offline.workingWithInvitation)
        assertEquals(JournalMessage.InvitationNeedsNetwork.text(), offline.invitationError)
        assertTrue(offline.canNavigateBack)
        assertTrue(offline.beginInvitation(isConnected = true).workingWithInvitation)
        assertNull(offline.beginInvitation(isConnected = true).invitationError)
    }

    @Test
    fun pendingInvitationDoesNotDisableBackOnEitherScreen() {
        for (page in listOf(Page.Invite, Page.JoinJournal)) {
            val pending = JournalState(page = page).beginInvitation(isConnected = true)

            assertTrue(pending.workingWithInvitation)
            assertTrue(pending.canNavigateBack)
        }
    }
}
