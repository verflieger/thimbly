package at.mtr.sewfar.data

import at.mtr.sewfar.data.db.endedOn
import at.mtr.sewfar.data.db.ProjectEntity
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SPEC 3, 5.2: status dates, timer, manual time, links, setting values. */
@RunWith(RobolectricTestRunner::class)
class ProjectRepositoryTest {
    private lateinit var t: TestDb

    @Before fun setUp() { t = TestDb() }
    @After fun tearDown() = t.close()

    @Test
    fun statusChangesSetAndKeepDates() = runTest {
        val id = t.projects.create("Shirt")
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        val started = t.time.day
        assertEquals(started, t.projects.get(id)!!.startedOn)
        t.time.day = t.time.day.plusDays(3)
        val finished = t.time.day
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertEquals(finished, t.projects.get(id)!!.finishedOn)
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        val p = t.projects.get(id)!!
        assertEquals(finished, p.finishedOn) // kept while not Done (SPEC 3.2)
        assertEquals(started, p.startedOn) // the first start stays
        t.time.day = t.time.day.plusDays(5)
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertEquals(finished, t.projects.get(id)!!.finishedOn) // back to Done brings it back

        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        t.projects.edit(id) { it.copy(startedOn = finished.plusDays(2)) } // start moved past the kept finish
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertEquals(t.time.day, t.projects.get(id)!!.finishedOn) // then today, never "finished before started"
    }

    @Test(expected = IllegalArgumentException::class)
    fun editCannotChangeStatus() = runTest {
        val id = t.projects.create("Shirt")
        t.projects.edit(id) { it.copy(status = ProjectStatus.DONE) }
    }

    @Test
    fun onlyOneTimerRunsAndStartingMovesPlannedToInProgress() = runTest {
        val a = t.projects.create("A")
        val b = t.projects.create("B")
        t.projects.startTimer(a)
        assertEquals(ProjectStatus.IN_PROGRESS, t.projects.get(a)!!.status)
        t.time.advance(30 * 60_000)
        t.projects.startTimer(b) // stops A
        val timeA = t.projects.observeTime(a).first().single()
        assertEquals(30 * 60_000L, timeA.endedAt!! - timeA.startedAt)
        assertNull(t.projects.observeTime(b).first().single().endedAt)
        t.projects.startTimer(b) // already running: no second entry
        assertEquals(1, t.projects.observeTime(b).first().size)
    }

    @Test
    fun onlyLongTimersAreReportedHoweverTheyStop() = runTest {
        val a = t.projects.create("A")
        val b = t.projects.create("B")
        t.projects.startTimer(a)
        t.time.advance(LongTimerMillis - 1)
        t.projects.stopTimer(a) // just under the limit
        t.projects.startTimer(a)
        t.time.advance(LongTimerMillis)
        t.projects.startTimer(b) // stops A: forgotten
        t.time.advance(LongTimerMillis)
        t.projects.setStatus(b, ProjectStatus.DONE) // stops B: forgotten
        assertEquals(listOf(a, b), t.longStops.map { t.projects.getTime(it)!!.projectId })
        t.projects.startTimer(a)
        t.time.advance(LongTimerMillis)
        t.projects.delete(a) // stops A, but the project is going away: no question
        assertEquals(2, t.longStops.size)
    }

    @Test
    fun editTimeKeepsTheStartOnTheSameDayAndMovesToNoonOnAnother() = runTest {
        val zone = ZoneOffset.UTC
        val id = t.projects.create("A")
        t.time.now = LocalDate.of(2026, 11, 23).atTime(9, 0).toInstant(zone).toEpochMilli()
        t.projects.startTimer(id)
        t.time.advance(9 * 60 * 60_000L) // forgotten until 18:00
        t.projects.stopTimer(id)
        val entry = t.projects.observeTime(id).first().single()

        t.projects.editTime(entry.id, LocalDate.of(2026, 11, 23), 90, zone)
        val sameDay = t.projects.observeTime(id).first().single()
        assertEquals(entry.startedAt, sameDay.startedAt)
        assertEquals(90 * 60_000L, sameDay.endedAt!! - sameDay.startedAt)

        t.projects.editTime(entry.id, LocalDate.of(2026, 11, 20), 45, zone)
        val moved = t.projects.observeTime(id).first().single()
        assertEquals(LocalDate.of(2026, 11, 20).atTime(12, 0).toInstant(zone).toEpochMilli(), moved.startedAt)
        assertEquals(45 * 60_000L, moved.endedAt!! - moved.startedAt)
    }

    @Test
    fun doneStopsTheTimer() = runTest {
        val id = t.projects.create("A")
        t.projects.startTimer(id)
        t.time.advance(60_000)
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertNotNull(t.projects.observeTime(id).first().single().endedAt)
    }

    /** SPEC 3.2: abandoning follows Done; Undo brings back the status and the finish date, the timer stays stopped. */
    @Test
    fun abandonStopsTheTimerAndUndoRestoresStatusAndDate() = runTest {
        val id = t.projects.create("T-shirt")
        assertNull("Planned", t.projects.abandon(id))
        t.projects.startTimer(id)
        t.time.advance(LongTimerMillis)
        val before = t.projects.abandon(id)!!
        assertEquals(ProjectStatus.ABANDONED to t.time.day, t.projects.get(id)!!.let { it.status to it.endedOn })
        val entry = t.projects.observeTime(id).first().single()
        assertNotNull(entry.endedAt)
        assertEquals(listOf(entry.id), t.longStops)
        assertNull("already abandoned", t.projects.abandon(id))

        t.projects.undoAbandon(before)
        val undone = t.projects.get(id)!!
        assertEquals(listOf(ProjectStatus.IN_PROGRESS, before.startedOn, null), listOf(undone.status, undone.startedOn, undone.finishedOn))
        assertNotNull(t.projects.observeTime(id).first().single().endedAt)

        // Resumed meanwhile, then Done: a late Undo changes nothing.
        t.projects.abandon(id)
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertNull("Done", t.projects.abandon(id))
        t.projects.undoAbandon(before)
        assertEquals(ProjectStatus.DONE, t.projects.get(id)!!.status)
    }

    /** SPEC 3.2: neither "Abandoned on" nor a later Done shows an older day. */
    @Test
    fun abandonSetsTodayAndResumeClearsIt() = runTest {
        val id = t.projects.create("T-shirt")
        t.projects.setStatus(id, ProjectStatus.DONE)
        val done = t.time.day
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        t.time.day = done.plusMonths(1)
        val before = t.projects.abandon(id)!!
        assertEquals(done.plusMonths(1), t.projects.get(id)!!.finishedOn)
        t.projects.undoAbandon(before)
        assertEquals(done, t.projects.get(id)!!.finishedOn) // the kept one is back

        t.projects.abandon(id)
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        assertNull(t.projects.get(id)!!.finishedOn)
        t.time.day = done.plusMonths(3)
        t.projects.setStatus(id, ProjectStatus.DONE)
        assertEquals(done.plusMonths(3), t.projects.get(id)!!.finishedOn)
    }

    @Test
    fun undoingADeletionDoesNotReviveARunningTimer() = runTest {
        val a = t.projects.create("A")
        val b = t.projects.create("B")
        t.projects.startTimer(a)
        val token = t.projects.delete(a)!!
        t.projects.startTimer(b)
        t.deleter.undo(token)
        assertEquals(1, t.count("time_entry", "endedAt IS NULL"))
    }

    @Test
    fun aRunningEntryCannotBeDeleted() = runTest {
        val id = t.projects.create("A")
        t.projects.startTimer(id)
        val entry = t.projects.observeTime(id).first().single()
        assertNull(t.projects.deleteTime(entry.id))
        assertEquals(1, t.count("time_entry", "endedAt IS NULL"))
    }

    @Test
    fun manualTimeIsStoredOnThatDay() = runTest {
        val id = t.projects.create("A")
        t.projects.addTime(id, LocalDate.of(2026, 11, 2), 90, ZoneOffset.UTC)
        val entry = t.projects.observeTime(id).first().single()
        assertEquals(90 * 60_000L, entry.endedAt!! - entry.startedAt)
        assertEquals(LocalDate.of(2026, 11, 2), java.time.Instant.ofEpochMilli(entry.startedAt).atZone(ZoneOffset.UTC).toLocalDate())
        val token = t.projects.deleteTime(entry.id)!!
        assertTrue(t.projects.observeTime(id).first().isEmpty())
        t.deleter.undo(token)
        assertEquals(1, t.projects.observeTime(id).first().size)
    }

    @Test
    fun relinkingARemovedPatternRevivesItsRow() = runTest {
        val project = t.projects.create("A")
        val pattern = t.patterns.create("Raglan")
        t.projects.addPattern(project, pattern)
        t.projects.addPattern(project, pattern)
        val link = t.projects.observePatterns(project).first().single()
        t.projects.removePattern(link.linkId)
        t.projects.addPattern(project, pattern)
        assertEquals(link.linkId, t.projects.observePatterns(project).first().single().linkId)
        assertEquals(1, t.count("project_pattern", live = false))
    }

    /** SPEC 3.2: the first pattern takes the project's size; size and adjustments are kept on the link, also when revived. */
    @Test
    fun patternLinksKeepTheirSizeAndAdjustments() = runTest {
        val project = t.projects.create("Outfit")
        t.projects.edit(project) { it.copy(size = "122") }
        val dress = t.patterns.create("Frieda")
        val leggings = t.patterns.create("Lou")
        t.projects.addPattern(project, dress)
        t.projects.addPattern(project, leggings)
        val (first, second) = t.projects.observePatterns(project).first()
        assertEquals(listOf("122", ""), listOf(first.size, second.size))

        val before = t.projects.observe(project).first()!!.lastActivityAt
        t.time.advance(1_000)
        t.projects.setPatternDetails(second.linkId, " 116 ", " lengthened 3 cm\n")
        val updated = t.projects.observePatterns(project).first()[1]
        assertEquals(listOf("116", "lengthened 3 cm"), listOf(updated.size, updated.adjustments))
        val changed = t.projects.observe(project).first()!!.lastActivityAt
        assertTrue(changed > before)
        t.time.advance(1_000)
        t.projects.setPatternDetails(second.linkId, "116", "lengthened 3 cm") // back in the unchanged dialog saves too
        assertEquals(changed, t.projects.observe(project).first()!!.lastActivityAt)

        val token = t.projects.removePattern(second.linkId)!!
        t.deleter.undo(token)
        assertEquals("lengthened 3 cm", t.projects.observePatterns(project).first()[1].adjustments)
    }

    /** SPEC 3.2: a tag is linked once per project, removed with Undo, and re-adding it revives its row. */
    @Test
    fun tagsLinkOnceUndoAndRevive() = runTest {
        val project = t.projects.create("A")
        t.projects.addTag(project, " Gift ")
        t.projects.addTag(project, "Gift")
        t.projects.addTag(project, " ")
        val link = t.projects.observeTags(project).first().single()
        assertEquals("Gift", link.name)
        val token = t.projects.removeTag(link.linkId)!!
        assertTrue(t.projects.observeTags(project).first().isEmpty())
        t.deleter.undo(token)
        assertEquals(listOf("Gift"), t.projects.observeTags(project).first().map { it.name })
        t.projects.removeTag(link.linkId)
        t.projects.addTag(project, "gift") // another spelling revives the removed "Gift", not a second tag
        assertEquals(link.linkId, t.projects.observeTags(project).first().single().linkId)
        assertEquals(1, t.count("project_tag", live = false))
        assertEquals(mapOf(project to listOf("Gift")), t.projects.observeAllTags().first())
    }

    /** SPEC 3.2: renaming a label changes it on every project; a case fix stays in place, another name merges. */
    @Test
    fun renamingALabelFixesItEverywhereAndMerges() = runTest {
        val a = t.projects.create("A")
        val b = t.projects.create("B")
        t.projects.addTag(a, "Geshenk")
        t.projects.addTag(b, "Geshenk")
        t.projects.addTag(b, "Geschenk")
        t.time.advance(1_000)
        t.projects.renameTag("Geshenk", "Geschenk")
        assertEquals(listOf(t.time.now, t.time.now), listOf(a, b).map { t.projects.get(it)!!.lastActivityAt }) // merging counts too (SPEC 3.1)
        assertEquals(listOf("Geschenk"), t.projects.observeTags(a).first().map { it.name })
        assertEquals(listOf("Geschenk"), t.projects.observeTags(b).first().map { it.name }) // merged, not twice
        t.projects.renameTag("geschenk", "GESCHENK")
        assertEquals(mapOf(a to listOf("GESCHENK"), b to listOf("GESCHENK")), t.projects.observeAllTags().first())
        t.projects.renameTag("GESCHENK", " ")
        assertEquals(listOf("GESCHENK"), t.projects.observeTags(a).first().map { it.name }) // blank does nothing
    }

    @Test
    fun relinkingARemovedSettingRevivesItsRow() = runTest {
        val project = t.projects.create("A")
        val setup = t.machines.createSetup(t.machines.create("M"), "Hem")
        t.projects.addSetup(project, setup)
        val link = t.projects.observeSetups(project).first().single()
        t.projects.removeSetup(link.linkId)
        t.projects.addSetup(project, setup)
        assertEquals(link.linkId, t.projects.observeSetups(project).first().single().linkId)
        assertEquals(1, t.count("project_setup", live = false))
    }

    @Test
    fun concurrentEditsOfDifferentFieldsAreAllKept() = runBlocking {
        val id = t.projects.create("A")
        listOf(
            async { t.projects.edit(id) { it.copy(notes = "notes") } },
            async { t.projects.edit(id) { it.copy(learned = "learned") } },
            async { t.projects.edit(id) { it.copy(rating = 4) } },
        ).awaitAll()
        val p = t.projects.get(id)!!
        assertEquals(Triple("notes", "learned", 4), Triple(p.notes, p.learned, p.rating))
    }

    @Test
    fun learnedTextMovesToTheNotes() = runTest {
        val both = t.projects.create("A")
        t.projects.edit(both) { it.copy(notes = "Fits", learned = "Grade the seams") }
        val onlyLearned = t.projects.create("B")
        t.projects.edit(onlyLearned) { it.copy(learned = "Pre-wash") }
        val none = t.projects.create("C")
        t.projects.edit(none) { it.copy(notes = "Kept") }

        t.db.projectDao().foldLearnedIntoNotes(t.time.nowMillis())

        assertEquals("Fits\n\nGrade the seams" to "", t.projects.get(both)!!.let { it.notes to it.learned })
        assertEquals("Pre-wash" to "", t.projects.get(onlyLearned)!!.let { it.notes to it.learned })
        assertEquals("Kept", t.projects.get(none)!!.notes)
    }

    @Test
    fun setupValuesAreTrimmedClearedAndRevived() = runTest {
        val machine = t.machines.create("Overlock")
        val setup = t.machines.createSetup(machine, "Jersey")
        t.machines.setValue(setup, "differential_feed", " 1.3 ")
        assertEquals("1.3", t.machines.observeValues(setup).first().single().value)
        t.machines.setValue(setup, "differential_feed", "")
        assertTrue(t.machines.observeValues(setup).first().isEmpty())
        t.machines.setValue(setup, "differential_feed", "1.5")
        assertEquals(1, t.count("setup_value", live = false))
    }

    /** SPEC 3.2: how it was sewn is copied, what belongs to the old piece is not. */
    @Test
    fun sewAgainCopiesHowItWasSewnAndNothingElse() = runTest {
        val lena = t.persons.create("Lena")
        val dress = t.patterns.create("Dress")
        val collar = t.patterns.create("Collar")
        val hat = t.patterns.create("Hat")
        val machine = t.machines.create("Overlock")
        val (seam, hem, zip) = listOf("Seam", "Hem", "Zip").map { t.machines.createSetup(machine, it) }
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val old = t.projects.create("Twirl dress")
        // Added in another order than created, one of each removed again.
        for (id in listOf(hat, collar, dress)) t.projects.addPattern(old, id)
        for (id in listOf(zip, hem, seam)) t.projects.addSetup(old, id)
        for (tag in listOf("Summer", "Gift", "Alteration")) t.projects.addTag(old, tag)
        val links = t.projects.observePatterns(old).first()
        t.projects.setPatternDetails(links.single { it.patternId == dress }.linkId, "122", "lengthened 3 cm")
        t.projects.removePattern(links.single { it.patternId == hat }.linkId)
        t.projects.removeSetup(t.projects.observeSetups(old).first().single { it.setupId == zip }.linkId)
        t.projects.removeTag(t.projects.observeTags(old).first().single { it.name == "Summer" }.linkId)
        t.projects.addFabric(old, jersey)
        t.projects.setFabricUsed(t.projects.observeFabrics(old).first().single().linkId, 120.0)
        t.projects.addTime(old, t.time.day, 90)
        val photo = t.photos.add(PhotoOwner.PROJECT, old) { TestDb.jpeg(40, 30).inputStream() }
        t.photos.setCover(PhotoOwner.PROJECT, old, photo)
        t.projects.setStatus(old, ProjectStatus.DONE)
        t.projects.edit(old) { it.copy(personId = lena, size = "116", notes = "Fits", fabric = "Old text", learned = "Pre-wash", rating = 5) }
        val before = t.projects.get(old)!!
        val stash = t.fabrics.observeAll().first()
        t.time.advance()

        val new = t.projects.sewAgain(old)!!

        val now = t.time.now
        assertEquals(
            ProjectEntity(id = new, name = "Twirl dress", personId = lena, size = "116", lastActivityAt = now, createdAt = now, updatedAt = now),
            t.projects.get(new),
        )
        // The collar's empty size stays empty, unlike a newly linked first pattern's.
        assertEquals(
            listOf(Triple(collar, "", ""), Triple(dress, "122", "lengthened 3 cm")),
            t.projects.observePatterns(new).first().map { Triple(it.patternId, it.size, it.adjustments) },
        )
        assertEquals(listOf(hem, seam), t.projects.observeSetups(new).first().map { it.setupId })
        assertEquals(listOf("Gift", "Alteration"), t.projects.observeTags(new).first().map { it.name })
        for (table in listOf("project_fabric", "time_entry")) assertEquals(table, 0, t.count(table, "projectId = '$new'", live = false))
        assertEquals(0, t.count("photo", "ownerId = '$new'", live = false))

        assertEquals(before, t.projects.get(old)) // also its place in the list
        assertEquals(2, t.projects.observePatterns(old).first().size)
        assertEquals(stash, t.fabrics.observeAll().first())
        assertEquals(180.0, stash.single().remainingCm)
        assertEquals(1, t.count("project_fabric"))
    }

    @Test
    fun sewAgainOfADeletedProjectCreatesNothing() = runTest {
        val id = t.projects.create("Shirt")
        t.projects.delete(id)
        assertNull(t.projects.sewAgain(id))
        assertEquals(0, t.count("project"))
    }

    /** SPEC 4.4: the fabric is linked without an amount, and what is left of it doesn't change. */
    @Test
    fun aProjectFromAFabricLinksItWithoutAnAmount() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300.0))
        val id = t.projects.create(" Dress ", jersey)
        assertEquals("Dress" to ProjectStatus.PLANNED, t.projects.get(id)!!.let { it.name to it.status })
        assertEquals(listOf(jersey to null), t.projects.observeFabrics(id).first().map { it.fabric.id to it.usedCm })
        val stash = t.fabrics.observeAll().first().single()
        assertEquals(300.0 to 300.0, stash.fabric.amountCm to stash.remainingCm)
    }
}
