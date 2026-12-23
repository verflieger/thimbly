package at.mtr.sewfar.data

import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.parseCm
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SPEC 4.2: dated measurings are added or corrected; a finished project shows the newest one from its finish date or before. */
@RunWith(RobolectricTestRunner::class)
class MeasurementTest {
    private lateinit var t: TestDb

    @Before fun setUp() { t = TestDb() }
    @After fun tearDown() = t.close()

    private suspend fun all(person: String) = t.persons.observeMeasurements(person).first()
    private suspend fun newest(person: String) = all(person).firstOrNull()
    private suspend fun add(person: String, waist: Double, on: LocalDate = t.time.day): String {
        val before = all(person).map { it.id }.toSet()
        t.time.advance()
        t.persons.addMeasurements(person, mapOf("waist" to waist), on)
        return all(person).single { it.id !in before }.id
    }
    private suspend fun doneFor(person: String, on: LocalDate): String {
        val id = t.projects.create("Dress")
        t.projects.setStatus(id, ProjectStatus.DONE)
        t.projects.edit(id) { it.copy(personId = person, finishedOn = on) }
        return id
    }
    private suspend fun waistOn(project: String) = t.projectPage.state(project).first().measurements?.valuesCm?.get("waist")

    @Test
    fun addingKeepsTheOldOnesAlsoOnTheSameDayAndWithTheSameValues() = runTest {
        val lena = t.persons.create("Lena")
        assertNull(newest(lena))
        val day = t.time.day
        val first = add(lena, 55.0)
        val second = add(lena, 56.0) // the same day: the one added last is the newer one
        assertEquals(listOf(second to 56.0, first to 55.0), all(lena).map { it.id to it.valuesCm["waist"] })
        assertEquals(56.0, waistOn(doneFor(lena, day)))
        t.db.openHelper.writableDatabase.execSQL("UPDATE measurement SET rowid = -rowid") // stored in another order, as a restore may
        assertEquals(listOf(second, first), all(lena).map { it.id })

        t.time.day = day.plusMonths(4)
        val same = add(lena, 56.0) // measured again, nothing changed
        assertEquals(t.time.day, newest(lena)!!.measuredOn)
        val earlier = add(lena, 50.0, on = day.minusMonths(1)) // typed last, but measured first
        assertEquals(listOf(same, second, first, earlier), all(lena).map { it.id })
    }

    @Test
    fun correctingChangesTheSameSetAndTheProjectsFinishedThen() = runTest {
        val lena = t.persons.create("Lena")
        val day = t.time.day
        val old = add(lena, 12.0)
        val dress = doneFor(lena, day)
        t.time.day = day.plusDays(1)
        val new = add(lena, 57.0)
        t.persons.correctMeasurements(old, mapOf("waist" to 54.0, "hips" to 60.0), day)
        assertEquals(listOf(new, old), all(lena).map { it.id })
        assertEquals(mapOf("waist" to 54.0, "hips" to 60.0), all(lena).last().valuesCm)
        assertEquals(day, all(lena).last().measuredOn)
        assertEquals(57.0, newest(lena)!!.valuesCm["waist"])
        assertEquals(54.0, waistOn(dress))
    }

    @Test
    fun correctingWithoutAChangeStoresNothing() = runTest {
        val lena = t.persons.create("Lena")
        val id = add(lena, 74.25)
        val stamp = t.time.now
        t.time.advance()
        t.persons.correctMeasurements(id, mapOf("waist" to 74.25), t.time.day)
        assertEquals("untouched", 1, t.count("measurement", "updatedAt = $stamp"))
        assertEquals(1, t.count("measurement_value", "updatedAt = $stamp", live = false))
    }

    @Test
    fun anotherDateMovesASetPastTheOthersAndProjectsFollow() = runTest {
        val lena = t.persons.create("Lena")
        val day = t.time.day
        val may = add(lena, 55.0, day.minusMonths(6))
        val today = add(lena, 57.0, day)
        val dress = doneFor(lena, day.minusDays(7))
        assertEquals(55.0, waistOn(dress))

        t.persons.correctMeasurements(today, mapOf("waist" to 57.0), day.minusDays(8)) // measured before the dress was done
        assertEquals(57.0, waistOn(dress))
        t.persons.correctMeasurements(today, mapOf("waist" to 57.0), day.minusMonths(7)) // past the older one
        assertEquals(listOf(may, today), all(lena).map { it.id })
        assertEquals(55.0, waistOn(dress))
        t.persons.correctMeasurements(may, mapOf("waist" to 55.0), day)
        assertEquals(57.0, waistOn(dress))
        t.persons.correctMeasurements(today, mapOf("waist" to 57.0), day)
        assertNull("both after the finish date", waistOn(dress))
        assertEquals("on one day the one added last", listOf(today, may), all(lena).map { it.id })
    }

    @Test
    fun deletingTheNewestAnOlderOrTheOnlySetAndUndo() = runTest {
        val lena = t.persons.create("Lena")
        val day = t.time.day
        val old = add(lena, 55.0, day.minusMonths(2))
        val middle = add(lena, 56.0, day.minusMonths(1))
        val new = add(lena, 57.0, day)
        val dress = doneFor(lena, day.minusDays(1))
        val open = t.projects.create("Skirt").also { id -> t.projects.edit(id) { it.copy(personId = lena) } }
        val before = all(lena)

        val newestGone = t.persons.deleteMeasurements(new)!!
        assertEquals(listOf(middle, old), all(lena).map { it.id })
        assertEquals(56.0 to 56.0, waistOn(open) to waistOn(dress))
        t.deleter.undo(newestGone)
        assertEquals(before, all(lena))

        val olderGone = t.persons.deleteMeasurements(middle)!!
        assertEquals(57.0 to 55.0, waistOn(open) to waistOn(dress))
        t.deleter.undo(olderGone)
        assertEquals(before, all(lena))
        assertEquals(57.0 to 56.0, waistOn(open) to waistOn(dress))

        t.persons.deleteMeasurements(old)
        t.persons.deleteMeasurements(middle)
        assertNull("none from its time", waistOn(dress))
        val onlyGone = t.persons.deleteMeasurements(new)!!
        assertEquals(emptyList<Any>(), all(lena))
        assertNull(waistOn(open))
        t.deleter.undo(onlyGone)
        assertEquals(listOf(new), all(lena).map { it.id })
        assertEquals(57.0, waistOn(open))
    }

    @Test
    fun aDeletedSetIsPurgedAndNotCorrected() = runTest {
        val lena = t.persons.create("Lena")
        val id = add(lena, 55.0)
        t.persons.deleteMeasurements(id)
        t.persons.correctMeasurements(id, mapOf("waist" to 56.0, "hips" to 60.0), t.time.day)
        assertEquals("a late correction adds nothing", 1, t.count("measurement_value", live = false))
        t.time.advance(120_000)
        t.purge()
        assertEquals(0, t.count("measurement", live = false) + t.count("measurement_value", live = false))
    }

    @Test
    fun aSetWithoutValuesFromAnOlderVersionStaysAndCanBeFilledOrDeleted() = runTest {
        val lena = t.persons.create("Lena")
        val old = add(lena, 55.0, t.time.day.minusDays(1))
        t.time.advance()
        t.persons.addMeasurements(lena, emptyMap())
        val empty = newest(lena)!!
        assertEquals(emptyMap<String, Double>(), empty.valuesCm)
        t.persons.correctMeasurements(empty.id, mapOf("waist" to 56.0), empty.measuredOn)
        assertEquals(mapOf("waist" to 56.0), newest(lena)!!.valuesCm)
        t.persons.deleteMeasurements(empty.id)
        assertEquals(old, newest(lena)!!.id)
    }

    @Test
    fun aKeptFinishDateCountsOnlyWhileDone() = runTest {
        val lena = t.persons.create("Lena")
        t.persons.addMeasurements(lena, mapOf("waist" to 55.0))
        val first = t.time.day
        val id = t.projects.create("Dress")
        t.projects.edit(id) { it.copy(personId = lena) }
        t.projects.setStatus(id, ProjectStatus.DONE)
        t.time.day = first.plusMonths(4)
        t.persons.addMeasurements(lena, mapOf("waist" to 57.0))
        assertEquals(first, t.projectPage.state(id).first().measurements!!.measuredOn)
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS) // finish date kept, but not used (SPEC 3.2)
        assertEquals(t.time.day, t.projectPage.state(id).first().measurements!!.measuredOn)
    }

    @Test
    fun aValueRemovedAndReEnteredComesBack() = runTest {
        val anna = t.persons.create("Anna")
        t.persons.addMeasurements(anna, mapOf("waist" to 74.0, "hips" to 98.0))
        val id = newest(anna)!!.id
        t.persons.correctMeasurements(id, mapOf("waist" to 74.0), t.time.day)
        assertEquals(mapOf("waist" to 74.0), newest(anna)!!.valuesCm)
        t.persons.correctMeasurements(id, mapOf("waist" to 74.0, "hips" to 99.0), t.time.day)
        assertEquals(mapOf("waist" to 74.0, "hips" to 99.0), newest(anna)!!.valuesCm)
        assertEquals(2, t.count("measurement_value", live = false))
    }

    @Test
    fun deletingAPersonTakesTheMeasurementsAlongAndUndoRestoresThem() = runTest {
        val anna = t.persons.create("Anna")
        val gone = add(anna, 70.0, t.time.day.minusDays(2))
        add(anna, 73.0, t.time.day.minusDays(1))
        add(anna, 74.0)
        t.persons.deleteMeasurements(gone)
        val before = all(anna)
        val token = t.persons.delete(anna)!!
        assertEquals(0, t.count("measurement") + t.count("measurement_value"))
        t.deleter.undo(token)
        assertEquals("both, but not the one deleted before", before, all(anna))
        assertEquals(2, before.size)
    }

    @Test
    fun parsesCentimetres() {
        assertEquals(74.5, parseCm(" 74,5 ")!!, 0.0)
        assertEquals(74.5, parseCm("74.5")!!, 0.0)
        assertNull(parseCm(""))
        assertNull(parseCm("about 60"))
        assertNull(parseCm("0"))
        assertNull(parseCm("1000"))
    }
}
