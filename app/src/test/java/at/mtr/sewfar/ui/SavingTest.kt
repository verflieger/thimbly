package at.mtr.sewfar.ui

import android.database.SQLException
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.withTransaction
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.ui.common.Messages
import at.mtr.sewfar.ui.common.Saving
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NotSaved = "That could not be saved"
private const val NotRemoved = "That could not be removed"
private const val NotUndone = "That could not be undone"
private const val Full = "\nNot enough storage space. Free some up and try again."

/** SPEC 2, 6: what can't be stored is said, and a deletion always brings its Undo bar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class SavingTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c by lazy { (compose.activity.application as SewFarApp).container }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = compose.waitUntil(5_000) { shown(text) }
    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun projects() = runBlocking { c.projects.observeAll().first().map { it.name } }

    /** From now on [event] (e.g. "UPDATE ON project") fails like on a full storage: it needs more pages than the database may get. */
    private fun fillStorage(event: String) = runBlocking {
        c.database.withTransaction {
            val db = c.database.openHelper.writableDatabase
            db.execSQL("CREATE TABLE filler (x)")
            db.execSQL("CREATE TRIGGER storage_full BEFORE $event BEGIN INSERT INTO filler VALUES (zeroblob(1000000)); END")
            db.query("PRAGMA max_page_count = 1").use { it.moveToFirst() }
        }
    }

    private fun failWrites(event: String) = runBlocking {
        c.database.withTransaction {
            c.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER broken BEFORE $event BEGIN SELECT RAISE(ABORT, 'broken'); END")
        }
    }

    /** Holds every write back until the returned function is called. */
    private fun holdWrites(): () -> Unit {
        val done = CompletableDeferred<Unit>()
        val holding = CountDownLatch(1)
        c.appScope.launch { c.database.withTransaction { holding.countDown(); done.await() } }
        holding.await()
        return { done.complete(Unit) }
    }

    private fun openProject(name: String): String {
        val id = runBlocking { c.projects.create(name) }
        waitFor(name)
        compose.onNodeWithText(name).performClick()
        waitForTag("delete")
        return id
    }

    private fun delete() {
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithTag("confirmDelete").performClick()
    }

    @Test
    fun aChangeThatDoesNotFitIsSaidAlsoAfterLeavingThePage() {
        openProject("Coat")
        fillStorage("UPDATE ON project")
        val release = holdWrites()
        compose.onNodeWithTag("edit").performClick()
        compose.onNodeWithTag("dialogText").performTextClearance()
        compose.onNodeWithTag("dialogText").performTextInput("Jacket")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForTag("newProject")
        release()
        waitFor(NotSaved + Full)
        assertEquals(listOf("Coat"), projects())
    }

    @Test
    fun aFailedDeletionKeepsThePageAndOffersNoUndo() {
        openProject("Coat")
        failWrites("UPDATE ON project")
        delete()
        waitFor(NotRemoved)
        compose.onNodeWithText("Undo").assertDoesNotExist()
        compose.onNodeWithTag("delete").assertExists()
        assertEquals(listOf("Coat"), projects())
    }

    @Test
    fun aFailedUndoIsSaidAndTheRecordStaysDeleted() {
        openProject("Coat")
        delete()
        waitFor("Project deleted")
        waitForTag("newProject")
        failWrites("UPDATE ON project")
        compose.onNodeWithText("Undo").performClick()
        waitFor(NotUndone)
        assertEquals(emptyList<String>(), projects())
    }

    @Test
    fun aNewRecordThatCannotBeStoredOpensNoPage() {
        failWrites("INSERT ON project")
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Coat")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor(NotSaved)
        compose.onNodeWithTag("newProject").assertExists()
        assertEquals(emptyList<String>(), projects())
    }

    /** SPEC 3.2: the last row fails, so nothing half-copied stays, the page stays open and the button works again. */
    @Test
    fun sewingAgainThatCannotBeStoredLeavesNothing() {
        val id = openProject("Coat")
        runBlocking { c.projects.addTag(id, "Winter"); c.projects.setStatus(id, ProjectStatus.DONE) }
        waitForTag("sewAgain")
        failWrites("INSERT ON project_tag")
        compose.onNodeWithTag("sewAgain").performScrollTo().performClick()
        waitFor(NotSaved)
        compose.onNodeWithTag("sewAgain").assertExists()
        assertEquals(listOf("Coat"), projects())

        runBlocking { c.database.withTransaction { c.database.openHelper.writableDatabase.execSQL("DROP TRIGGER broken") } }
        compose.onNodeWithTag("sewAgain").performScrollTo().performClick()
        compose.waitUntil(5_000) { projects() == listOf("Coat", "Coat") }
    }

    /** The fabric's expense fails: neither stays (SPEC 4.4). */
    @Test
    fun aNewFabricWhoseExpenseFailsLeavesNothing() {
        failWrites("INSERT ON purchase")
        val photo = File(compose.activity.cacheDir, "prepared.jpg").apply { writeText("photo") }
        val stored = c.saving.save { c.createFabric(NewFabric("Linen", priceCents = 990), photo.path) }
        waitFor(NotSaved)
        assertNull(runBlocking { stored.await() })
        assertTrue(runBlocking { c.fabrics.observeAll().first().isEmpty() })
        assertTrue(!photo.exists())
    }

    /** SPEC 3.5: only the photo fails, so the fabric stays and the app says so, whoever created it. */
    @Test
    fun aNewFabricWhosePhotoFailsStaysAndSaysSo() {
        c.saving.save { c.createFabric(NewFabric("Linen"), "/gone.jpg") }
        waitFor("1 photo could not be added")
        assertEquals(listOf("Linen"), runBlocking { c.fabrics.observeAll().first().map { it.fabric.name } })
    }

    @Test
    fun aTimerThatCannotBeStoppedRunsOn() {
        val id = runBlocking { c.projects.create("Coat").also { c.projects.startTimer(it) } }
        waitForTag("timer-$id")
        failWrites("UPDATE ON time_entry")
        compose.onNodeWithTag("timer-$id").performClick()
        waitFor(NotSaved)
        assertEquals(id, runBlocking { c.projects.observeRunning().first()?.projectId })
    }

    /** SPEC 3.3: the question covers the whole app, so it closes even if the correction can't be stored; it stays remembered. */
    @Test
    fun theLongTimerQuestionClosesWhenItsAnswerCannotBeStored() {
        val entry = runBlocking {
            val id = c.projects.create("Coat")
            c.projects.addTime(id, LocalDate.now(), 300)
            c.projects.observeTime(id).first().single().id
        }
        failWrites("UPDATE ON time_entry")
        runBlocking { c.settings.addPendingLongStops(listOf(entry)) }
        try {
            waitForTag("duration")
            compose.onNodeWithTag("dialogSave").performClick()
            waitFor(NotSaved)
            compose.onNodeWithTag("duration").assertDoesNotExist()
            assertTrue(entry in runBlocking { c.settings.pendingLongStops.first() })
        } finally {
            runBlocking { c.settings.removePendingLongStops(listOf(entry)) } // the DataStore outlives the test
        }
    }

    @Test
    fun turningThePhoneWhileAPageIsDeletedKeepsUndo() {
        openProject("Coat")
        val release = holdWrites()
        delete()
        compose.activityRule.scenario.recreate()
        waitForTag("delete")
        release()
        waitFor("Project deleted")
        waitForTag("newProject") // the page closed
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { projects() == listOf("Coat") }
    }

    @Test
    fun turningThePhoneWhileALinkIsRemovedKeepsUndo() {
        val id = openProject("Coat")
        runBlocking { c.projects.addTag(id, "Winter") }
        val link = runBlocking { c.projects.observeTags(id).first().single().linkId }
        waitForTag("remove-$link")
        val release = holdWrites()
        compose.onNodeWithTag("remove-$link").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        release()
        waitFor("Removed")
        assertTrue(runBlocking { c.projects.observeTags(id).first().isEmpty() })
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { runBlocking { c.projects.observeTags(id).first().size == 1 } }
    }

    /** Only storage and database errors are caught: a bug still reaches the app's crash handler. */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun onlyStorageErrorsAreCaught() = runTest {
        val crashes = mutableListOf<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, e -> crashes += e })
        val host = SnackbarHostState()
        val saving = Saving(scope, Messages(host, scope) { "Undo" }, { "$it" }, {})
        assertTrue(runCatching { saving.save { error("bug") }.await() }.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf("bug"), crashes.map { it.message })
        assertNull(host.currentSnackbarData)
        assertNull(saving.save { throw SQLException("disk") }.await())
        runCurrent()
        assertNotNull(host.currentSnackbarData)
    }

    /** SPEC 4.4: the link fails, so the project isn't stored either and the fabric's page stays open. */
    @Test
    fun aProjectFromAFabricThatCannotBeStoredLeavesNothing() {
        runBlocking { c.fabrics.create(NewFabric("Linen")) }
        failWrites("INSERT ON project_fabric")
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Linen")
        compose.onNodeWithText("Linen").performClick()
        waitForTag("addProject")
        compose.onNodeWithTag("addProject").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Dress")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor(NotSaved)
        compose.onNodeWithTag("addProject").assertExists()
        assertEquals(emptyList<String>(), projects())
    }
}
