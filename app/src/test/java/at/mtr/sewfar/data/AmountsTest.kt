package at.mtr.sewfar.data

import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.ProjectStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SPEC 4.4, 6: planned and used by status, typing what is left, and a deleted project's fabric, which stays used. */
@RunWith(RobolectricTestRunner::class)
class AmountsTest {
    private lateinit var t: TestDb

    @Before fun setUp() { t = TestDb() }
    @After fun tearDown() = t.close()

    private suspend fun fabric(id: String) = t.fabrics.observe(id).first()!!
    private suspend fun left(id: String) = fabric(id).remainingCm
    private suspend fun link(project: String) = t.projects.observeFabrics(project).first().single()

    private suspend fun project(fabric: String, cm: Int?, status: ProjectStatus = ProjectStatus.DONE): String {
        val project = t.projects.create("P")
        t.projects.addFabric(project, fabric)
        t.projects.setFabricUsed(link(project).linkId, cm)
        t.projects.setStatus(project, status)
        return project
    }

    private suspend fun purgeAfterUndoWindow() {
        t.time.advance(SoftDeleter.UndoWindowMillis + 1_000)
        t.deleter.purge()
    }

    @Test
    fun theStatusDecidesWhatIsPlannedAndWhatIsUsed() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 100))
        val dress = project(jersey, 100, ProjectStatus.PLANNED)
        suspend fun state() = fabric(jersey).let { Triple(it.remainingCm, it.plannedTotalCm, it.usedUp) }
        assertEquals(Triple(100, 100, false), state()) // all of it planned, but still on the shelf
        assertTrue(link(dress).planned)
        for (status in listOf(ProjectStatus.IN_PROGRESS, ProjectStatus.DONE, ProjectStatus.ABANDONED, ProjectStatus.IN_PROGRESS)) {
            t.projects.setStatus(dress, status)
            assertEquals("$status", Triple(0, 0, true), state())
            assertFalse(link(dress).planned)
        }
        t.projects.setStatus(dress, ProjectStatus.PLANNED)
        assertEquals(Triple(100, 100, false), state())
        t.projects.startTimer(dress)
        assertEquals(Triple(0, 0, true), state())
        t.projects.stopTimer(dress) // also the notification's Stop: the fabric stays used
        assertEquals(Triple(0, 0, true), state())
    }

    @Test
    fun aPlannedProjectsHintTakesOffEveryPlan() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        project(jersey, 50)
        project(jersey, 100, ProjectStatus.PLANNED)
        project(jersey, null) // no amount: counts 0
        val planned = link(project(jersey, 80, ProjectStatus.PLANNED))
        assertEquals(listOf(70, 50, 150, -50), listOf(80, 100, null, 200).map(planned::remainingWith))
        // In progress the hint is the number the row and the fabric's page show: plans don't count.
        val inProgress = link(project(jersey, 20, ProjectStatus.IN_PROGRESS))
        assertEquals(230, inProgress.stock.remainingCm)
        assertEquals(listOf(230, 210), listOf(20, 40).map(inProgress::remainingWith))
    }

    @Test
    fun theTypedAmountIsExactlyWhatIsLeft() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 100))
        val done = project(jersey, 120)
        project(jersey, 60, ProjectStatus.PLANNED)
        assertEquals(-20, left(jersey))
        for (cm in listOf(0, 73, 350)) {
            t.fabrics.setLeft(jersey, cm)
            assertEquals(cm, left(jersey))
        }
        assertEquals(120, link(done).usedCm) // projects keep their amounts
        t.fabrics.setLeft(jersey, null)
        assertNull(left(jersey))
        t.fabrics.setLeft(jersey, 40) // an amount for the first time, with a project that already used some
        assertEquals(40, left(jersey))

        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS, amountCm = 12))
        project(buttons, 4)
        t.fabrics.setLeft(buttons, 10)
        assertEquals(10, left(buttons))
    }

    @Test
    fun aDeletedProjectLeavesItsFabricUsedAlsoAfterThePurge() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS, amountCm = 3))
        val unknown = t.fabrics.create(NewFabric("Unknown"))
        val dress = project(jersey, 120)
        for (id in listOf(buttons, unknown)) t.projects.addFabric(dress, id)
        t.projects.observeFabrics(dress).first().filter { it.fabric.id != jersey }.forEach { t.projects.setFabricUsed(it.linkId, 5) }
        project(jersey, 30, ProjectStatus.IN_PROGRESS).also { t.projects.delete(it) }
        project(jersey, null).also { t.projects.delete(it) }
        project(jersey, 40)
        t.projects.delete(dress)
        suspend fun all() = listOf(jersey, buttons, unknown).map { left(it) }
        assertEquals(listOf(110, -2, null), all())
        repeat(2) { // a second purge takes nothing off again
            purgeAfterUndoWindow()
            assertEquals(listOf(110, -2, null), all())
        }
        assertEquals("only the live project's link is left", 1, t.count("project_fabric", live = false))
        assertEquals(150, fabric(jersey).fabric.amountCm)
    }

    /** Amount and links change in one transaction: a purge that fails takes nothing off, and the next one does it once. */
    @Test
    fun aFailedPurgeTakesNothingOff() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        t.projects.delete(project(jersey, 120))
        t.time.advance(SoftDeleter.UndoWindowMillis + 1_000)
        val sql = t.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail BEFORE DELETE ON project BEGIN SELECT RAISE(ABORT, 'no space'); END")
        assertTrue(runCatching { t.deleter.purge() }.isFailure)
        sql.execSQL("DROP TRIGGER fail")
        assertEquals(300 to 180, fabric(jersey).fabric.amountCm to left(jersey))
        t.deleter.purge()
        assertEquals(180 to 180, fabric(jersey).fabric.amountCm to left(jersey))
    }

    @Test
    fun aDeletedPlannedProjectFreesItsFabric() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        t.projects.delete(project(jersey, 120, ProjectStatus.PLANNED))
        suspend fun state() = fabric(jersey).let { it.remainingCm to it.plannedTotalCm }
        assertEquals(300 to 0, state())
        purgeAfterUndoWindow()
        assertEquals(300 to 0, state())
    }

    @Test
    fun undoingADeletionKeepsACountMadeInBetween() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val dress = project(jersey, 120)
        val token = t.projects.delete(dress)!!
        t.fabrics.setLeft(jersey, 70)
        assertEquals(70, left(jersey))
        t.deleter.undo(token)
        assertEquals(70 to 120, left(jersey) to link(dress).usedCm)
        purgeAfterUndoWindow() // nothing to take off: the project is back
        assertEquals(70, left(jersey))
        t.projects.delete(dress)
        t.fabrics.setLeft(jersey, 50)
        purgeAfterUndoWindow()
        assertEquals(50, left(jersey))
    }

    @Test
    fun removingARowGivesTheAmountBackAlsoWhenItsProjectIsDeletedLater() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val dress = project(jersey, 120)
        val removed = t.projects.removeFabric(link(dress).linkId)!!
        assertEquals(300, left(jersey))
        t.deleter.undo(removed)
        assertEquals(180, left(jersey))
        t.projects.removeFabric(link(dress).linkId)
        t.projects.delete(dress)
        assertEquals(300, left(jersey))
        purgeAfterUndoWindow()
        assertEquals(300, left(jersey))
    }

    /** SPEC 3.1: removing the row was the activity, not the purge that lowers the fabric's amount later. */
    @Test
    fun thePurgeIsNoProjectActivity() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val kept = project(jersey, 40)
        val dress = project(jersey, 120)
        t.time.advance()
        t.projects.removeFabric(link(dress).linkId)
        assertEquals(t.time.now, t.projects.get(dress)!!.lastActivityAt)
        t.projects.delete(project(jersey, 60))
        val before = listOf(kept, dress).map { t.projects.get(it) }
        purgeAfterUndoWindow()
        assertEquals(200, left(jersey))
        assertEquals(before, listOf(kept, dress).map { t.projects.get(it) })
    }

    @Test
    fun aRowUndoneAfterItsProjectWasDeletedCountsAsUsed() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val dress = project(jersey, 120)
        val removed = t.projects.removeFabric(link(dress).linkId)!!
        t.projects.delete(dress)
        t.deleter.undo(removed)
        assertEquals(180, left(jersey))
        purgeAfterUndoWindow()
        assertEquals(180, left(jersey))
    }

    @Test
    fun aFabricDeletedBeforeOrAfterItsProjectComesBackWithWhatWasLeft() = runTest {
        for (fabricFirst in listOf(true, false)) for (purgeBetween in listOf(true, false)) {
            val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
            val dress = project(jersey, 120)
            if (!fabricFirst) t.projects.delete(dress)
            if (purgeBetween) t.time.advance(40_000)
            val token = t.fabrics.delete(jersey)!!
            if (fabricFirst) t.projects.delete(dress)
            // Only a project deleted 40 s before the fabric is past its Undo window here.
            t.time.advance(30_000)
            t.deleter.purge()
            t.deleter.undo(token)
            assertEquals("fabric first $fabricFirst, purge between $purgeBetween", 180, left(jersey))
            purgeAfterUndoWindow()
            assertEquals("fabric first $fabricFirst, purge between $purgeBetween, purged", 180, left(jersey))
        }
    }
}
