package at.mtr.sewfar.ui

import androidx.compose.material3.SnackbarHostState
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.ui.common.Messages
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC 6: an Undo snackbar never outlives the Undo window, so Undo can't silently do nothing after the purge. */
class MessagesTest {
    private val host = SnackbarHostState()

    @Test
    fun undoSnackbarClosesBeforeThePurge() = runTest {
        var undone = 0
        // A very long accessibility timeout is still capped before the purge.
        val messages = Messages(host, backgroundScope) { "Undo" }.apply { undoMillis = Long.MAX_VALUE }

        messages.showUndo("Deleted") { undone++ }
        runCurrent()
        assertNotNull(host.currentSnackbarData)
        advanceTimeBy(Messages.UndoShownMillis + 1)
        assertNull(host.currentSnackbarData)
        assertTrue(Messages.UndoShownMillis < SoftDeleter.UndoWindowMillis)

        messages.showUndo("Deleted") { undone++ }
        runCurrent()
        host.currentSnackbarData!!.performAction()
        runCurrent()
        assertEquals(1, undone)
    }

    @Test
    fun undoBarClosesAfter6sAndANewOneReplacesTheOld() = runTest {
        val messages = Messages(host, backgroundScope) { "Undo" }

        messages.showUndo("First") {}
        runCurrent()
        messages.showUndo("Second") {}
        runCurrent()
        assertEquals("Second", host.currentSnackbarData?.visuals?.message)

        advanceTimeBy(Messages.UndoMillis + 1)
        assertNull(host.currentSnackbarData)
    }

    @Test
    fun photoAddedNeverReplacesTheUndoBar() = runTest {
        val messages = Messages(host, backgroundScope) { "Undo" }
        val shown = { host.currentSnackbarData?.visuals?.message }

        messages.showAction("Photo added", "Another photo") {}
        runCurrent()
        assertEquals("Photo added", shown())
        messages.showUndo("Deleted") {}
        runCurrent()
        assertEquals("Deleted", shown())
        messages.showAction("Photo added", "Another photo") {}
        advanceTimeBy(Messages.UndoMillis - 1)
        assertEquals("for its full time", "Deleted", shown())
        advanceTimeBy(2)
        assertNull("left out, not late", shown())
    }

    @Test
    fun failuresNeitherHideTheUndoBarNorPileUp() = runTest {
        val messages = Messages(host, backgroundScope) { "Undo" }
        val shown = { host.currentSnackbarData?.visuals?.message }

        listOf("Not saved", "Not saved", "Not removed", "Not undone", "Not removed").forEach(messages::show)
        runCurrent()
        assertEquals("Not saved", shown())
        messages.showUndo("Deleted") {}
        runCurrent()
        assertEquals("at once", "Deleted", shown())
        messages.show("Not saved")
        advanceTimeBy(Messages.UndoMillis - 1)
        assertEquals("for its full time", "Deleted", shown())
        advanceTimeBy(2)

        // Each waiting text once.
        val after = generateSequence { shown()?.also { host.currentSnackbarData!!.dismiss(); runCurrent() } }.take(10).toList()
        assertEquals(listOf("Not removed", "Not undone", "Not saved"), after)
    }
}
