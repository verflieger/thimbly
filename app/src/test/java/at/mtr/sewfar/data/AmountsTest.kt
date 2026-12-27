package at.mtr.sewfar.data

import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.LengthUnits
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

    private suspend fun project(fabric: String, cm: Double?, status: ProjectStatus = ProjectStatus.DONE): String {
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
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 100.0))
        val dress = project(jersey, 100.0, ProjectStatus.PLANNED)
        suspend fun state() = fabric(jersey).let { Triple(it.remainingCm, it.plannedTotalCm, it.usedUp) }
        assertEquals(Triple(100.0, 100.0, false), state()) // all of it planned, but still on the shelf
        assertTrue(link(dress).planned)
        for (status in listOf(ProjectStatus.IN_PROGRESS, ProjectStatus.DONE, ProjectStatus.ABANDONED, ProjectStatus.IN_PROGRESS)) {
            t.projects.setStatus(dress, status)
            assertEquals("$status", Triple(0.0, 0.0, true), state())
            assertFalse(link(dress).planned)
        }
        t.projects.setStatus(dress, ProjectStatus.PLANNED)
        assertEquals(Triple(100.0, 100.0, false), state())
        t.projects.startTimer(dress)
        assertEquals(Triple(0.0, 0.0, true), state())
        t.projects.stopTimer(dress) // also the notification's Stop: the fabric stays used
        assertEquals(Triple(0.0, 0.0, true), state())
    }

    @Test
    fun aPlannedProjectsHintTakesOffEveryPlan() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        project(jersey, 50.0)
        project(jersey, 100.0, ProjectStatus.PLANNED)
        project(jersey, null) // no amount: counts 0
        val planned = link(project(jersey, 80.0, ProjectStatus.PLANNED))
        assertEquals(listOf(70.0, 50.0, 150.0, -50.0), listOf(80.0, 100.0, null, 200.0).map(planned::remainingWith))
        // In progress the hint is the number the row and the fabric's page show: plans don't count.
        val inProgress = link(project(jersey, 20.0, ProjectStatus.IN_PROGRESS))
        assertEquals(230.0, inProgress.stock.remainingCm)
        assertEquals(listOf(230.0, 210.0), listOf(20.0, 40.0).map(inProgress::remainingWith))
    }

    /** SPEC 4.4: metre amounts typed in yards as shown, to two decimals, use a fabric up; a whole centimetre or piece left stays. */
    @Test
    fun usingUpTheShownYardsLeavesNothing() = runTest {
        for ((amount, yards) in listOf(150.0 to "1.64", 50.0 to "0.55", 200.0 to "2.19")) { // 0.04 cm left, 0.29 and 0.25 cm too little
            val used = LengthUnits.INCHES.readAmount(yards)!!
            val linen = t.fabrics.create(NewFabric("Linen", amountCm = amount))
            val planned = link(project(linen, null, ProjectStatus.PLANNED))
            assertEquals(yards, 0.0, planned.remainingWith(used))
            val done = link(project(linen, used))
            assertEquals(yards, 0.0 to true, fabric(linen).let { it.remainingCm to it.usedUp })
            assertEquals(yards, listOf(0.0, amount), listOf(used, null).map(done::remainingWith))
        }
        val rest = t.fabrics.create(NewFabric("Rest", amountCm = 150.0))
        project(rest, 149.0)
        assertEquals(1.0 to false, fabric(rest).let { it.remainingCm to it.usedUp })
        val tooLittle = t.fabrics.create(NewFabric("Rest", amountCm = 150.0))
        project(tooLittle, 151.0)
        assertEquals(-1.0, left(tooLittle))
    }

    @Test
    fun theTypedAmountIsExactlyWhatIsLeft() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 100.0))
        val done = project(jersey, 120.0)
        project(jersey, 60.0, ProjectStatus.PLANNED)
        assertEquals(-20.0, left(jersey))
        for (cm in listOf(0.0, 73.0, 350.0)) {
            t.fabrics.setLeft(jersey, cm)
            assertEquals(cm, left(jersey))
        }
        assertEquals(120.0, link(done).usedCm) // projects keep their amounts
        t.fabrics.setLeft(jersey, null)
        assertNull(left(jersey))
        t.fabrics.setLeft(jersey, 40.0) // an amount for the first time, with a project that already used some
        assertEquals(40.0, left(jersey))

        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS, amountCm = 12.0))
        project(buttons, 4.0)
        t.fabrics.setLeft(buttons, 10.0)
        assertEquals(10.0, left(buttons))
    }

    @Test
    fun aDeletedProjectLeavesItsFabricUsedAlsoAfterThePurge() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS, amountCm = 3.0))
        val unknown = t.fabrics.create(NewFabric("Unknown"))
        val dress = project(jersey, 120.0)
        for (id in listOf(buttons, unknown)) t.projects.addFabric(dress, id)
        t.projects.observeFabrics(dress).first().filter { it.fabric.id != jersey }.forEach { t.projects.setFabricUsed(it.linkId, 5.0) }
        project(jersey, 30.0, ProjectStatus.IN_PROGRESS).also { t.projects.delete(it) }
        project(jersey, null).also { t.projects.delete(it) }
        project(jersey, 40.0)
        t.projects.delete(dress)
        suspend fun all() = listOf(jersey, buttons, unknown).map { left(it) }
        assertEquals(listOf(110.0, -2.0, null), all())
        repeat(2) { // a second purge takes nothing off again
            purgeAfterUndoWindow()
            assertEquals(listOf(110.0, -2.0, null), all())
        }
        assertEquals("only the live project's link is left", 1, t.count("project_fabric", live = false))
        assertEquals(150.0, fabric(jersey).fabric.amountCm)
    }

    /** Amount and links change in one transaction: a purge that fails takes nothing off, and the next one does it once. */
    @Test
    fun aFailedPurgeTakesNothingOff() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        t.projects.delete(project(jersey, 120.0))
        t.time.advance(SoftDeleter.UndoWindowMillis + 1_000)
        val sql = t.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail BEFORE DELETE ON project BEGIN SELECT RAISE(ABORT, 'no space'); END")
        assertTrue(runCatching { t.deleter.purge() }.isFailure)
        sql.execSQL("DROP TRIGGER fail")
        assertEquals(300.0 to 180.0, fabric(jersey).fabric.amountCm to left(jersey))
        t.deleter.purge()
        assertEquals(180.0 to 180.0, fabric(jersey).fabric.amountCm to left(jersey))
    }

    @Test
    fun aDeletedPlannedProjectFreesItsFabric() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        t.projects.delete(project(jersey, 120.0, ProjectStatus.PLANNED))
        suspend fun state() = fabric(jersey).let { it.remainingCm to it.plannedTotalCm }
        assertEquals(300.0 to 0.0, state())
        purgeAfterUndoWindow()
        assertEquals(300.0 to 0.0, state())
    }

    @Test
    fun undoingADeletionKeepsACountMadeInBetween() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val dress = project(jersey, 120.0)
        val token = t.projects.delete(dress)!!
        t.fabrics.setLeft(jersey, 70.0)
        assertEquals(70.0, left(jersey))
        t.deleter.undo(token)
        assertEquals(70.0 to 120.0, left(jersey) to link(dress).usedCm)
        purgeAfterUndoWindow() // nothing to take off: the project is back
        assertEquals(70.0, left(jersey))
        t.projects.delete(dress)
        t.fabrics.setLeft(jersey, 50.0)
        purgeAfterUndoWindow()
        assertEquals(50.0, left(jersey))
    }

    @Test
    fun removingARowGivesTheAmountBackAlsoWhenItsProjectIsDeletedLater() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val dress = project(jersey, 120.0)
        val removed = t.projects.removeFabric(link(dress).linkId)!!
        assertEquals(300.0, left(jersey))
        t.deleter.undo(removed)
        assertEquals(180.0, left(jersey))
        t.projects.removeFabric(link(dress).linkId)
        t.projects.delete(dress)
        assertEquals(300.0, left(jersey))
        purgeAfterUndoWindow()
        assertEquals(300.0, left(jersey))
    }

    /** SPEC 3.1: removing the row was the activity, not the purge that lowers the fabric's amount later. */
    @Test
    fun thePurgeIsNoProjectActivity() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val kept = project(jersey, 40.0)
        val dress = project(jersey, 120.0)
        t.time.advance()
        t.projects.removeFabric(link(dress).linkId)
        assertEquals(t.time.now, t.projects.get(dress)!!.lastActivityAt)
        t.projects.delete(project(jersey, 60.0))
        val before = listOf(kept, dress).map { t.projects.get(it) }
        purgeAfterUndoWindow()
        assertEquals(200.0, left(jersey))
        assertEquals(before, listOf(kept, dress).map { t.projects.get(it) })
    }

    @Test
    fun aRowUndoneAfterItsProjectWasDeletedCountsAsUsed() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val dress = project(jersey, 120.0)
        val removed = t.projects.removeFabric(link(dress).linkId)!!
        t.projects.delete(dress)
        t.deleter.undo(removed)
        assertEquals(180.0, left(jersey))
        purgeAfterUndoWindow()
        assertEquals(180.0, left(jersey))
    }

    @Test
    fun aFabricDeletedBeforeOrAfterItsProjectComesBackWithWhatWasLeft() = runTest {
        for (fabricFirst in listOf(true, false)) for (purgeBetween in listOf(true, false)) {
            val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
            val dress = project(jersey, 120.0)
            if (!fabricFirst) t.projects.delete(dress)
            if (purgeBetween) t.time.advance(40_000)
            val token = t.fabrics.delete(jersey)!!
            if (fabricFirst) t.projects.delete(dress)
            // Only a project deleted 40 s before the fabric is past its Undo window here.
            t.time.advance(30_000)
            t.deleter.purge()
            t.deleter.undo(token)
            assertEquals("fabric first $fabricFirst, purge between $purgeBetween", 180.0, left(jersey))
            purgeAfterUndoWindow()
            assertEquals("fabric first $fabricFirst, purge between $purgeBetween, purged", 180.0, left(jersey))
        }
    }
}
