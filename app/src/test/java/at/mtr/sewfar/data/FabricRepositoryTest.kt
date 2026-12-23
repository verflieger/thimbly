package at.mtr.sewfar.data

import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.domain.FabricMaterial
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
import org.robolectric.annotation.GraphicsMode
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate

/** SPEC 4.4: the remaining amount, computed from all its projects' links; deleting a fabric with its links. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FabricRepositoryTest {
    private lateinit var t: TestDb

    @Before fun setUp() { t = TestDb() }
    @After fun tearDown() = t.close()

    private suspend fun fabric(id: String) = t.fabrics.observe(id).first()!!

    private suspend fun linkUsing(fabric: String, usedCm: Int?, status: ProjectStatus): String {
        val project = t.projects.create("P")
        t.projects.addFabric(project, fabric)
        t.projects.setFabricUsed(t.projects.observeFabrics(project).first().single().linkId, usedCm)
        t.projects.setStatus(project, status)
        return project
    }

    /** SPEC 4.4, 7: sorting the old types twice changes nothing more, and a material that is set stays. */
    @Test
    fun sortingTheOldTypesIsSafeToRepeat() = runTest {
        val sql = t.db.openHelper.writableDatabase
        suspend fun stored() = OldFabricTypes.keys.withIndex().associate { (i, type) -> type to fabric("f$i").fabric.let { it.type?.name to it.material?.name } }
        OldFabricTypes.keys.forEachIndexed { i, type ->
            for (id in listOf("f$i", "set$i")) sql.execSQL(
                "INSERT INTO fabric (id, name, type, material, composition, colour, print, location, notes, createdAt, updatedAt) VALUES (?, '', ?, ?, '', '', '', '', '', 1, 1)",
                arrayOf(id, type, "POLYESTER".takeIf { id.startsWith("set") }),
            )
        }
        repeat(2) {
            SewFarDatabase.SORT_FABRIC_TYPES.forEach(sql::execSQL)
            // "SEQUINS", which no version ever had, reads as none instead of crashing.
            assertEquals(OldFabricTypes + ("SEQUINS" to (null to null)), stored())
            OldFabricTypes.keys.forEachIndexed { i, type -> assertEquals("$type", FabricMaterial.POLYESTER, fabric("set$i").fabric.material) }
        }
        sql.execSQL("UPDATE fabric SET material = 'BANANA'")
        assertEquals(setOf(null), t.fabrics.observeAll().first().map { it.fabric.material }.toSet())
    }

    @Test
    fun onlyProjectsInProgressAndDoneUseTheirAmount() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 400))
        assertEquals(400, fabric(jersey).remainingCm)
        linkUsing(jersey, 120, ProjectStatus.DONE)
        linkUsing(jersey, 60, ProjectStatus.IN_PROGRESS)
        linkUsing(jersey, 40, ProjectStatus.PLANNED)
        linkUsing(jersey, null, ProjectStatus.DONE) // no amount: counts 0
        assertEquals(220 to 40, fabric(jersey).let { it.remainingCm to it.plannedTotalCm })
        val deleted = linkUsing(jersey, 50, ProjectStatus.IN_PROGRESS)
        assertEquals(170, fabric(jersey).remainingCm)
        t.projects.delete(deleted) // what a deleted project used stays used
        assertEquals(170, fabric(jersey).remainingCm)
        assertFalse(fabric(jersey).usedUp)
    }

    @Test
    fun theDialogHintPutsTheTypedAmountInPlaceOfTheSavedOne() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        linkUsing(jersey, 100, ProjectStatus.DONE)
        val project = linkUsing(jersey, 50, ProjectStatus.IN_PROGRESS)
        val link = t.projects.observeFabrics(project).first().single()
        assertEquals(150, link.remainingCm)
        assertEquals(120, link.remainingWith(80))
        assertEquals(200, link.remainingWith(null))
        assertEquals(-50, link.remainingWith(250))
    }

    @Test
    fun usedUpAtZeroAndNeverWithoutAmount() = runTest {
        val rest = t.fabrics.create(NewFabric("Rest", amountCm = 100))
        linkUsing(rest, 120, ProjectStatus.DONE)
        assertEquals(-20, fabric(rest).remainingCm)
        assertTrue(fabric(rest).usedUp)
        val unknown = t.fabrics.create(NewFabric("Unknown"))
        linkUsing(unknown, 500, ProjectStatus.DONE)
        assertNull(fabric(unknown).remainingCm)
        assertFalse(fabric(unknown).usedUp)
    }

    @Test
    fun deletingAFabricTakesItsLinksAndUndoBringsThemBack() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey", amountCm = 300))
        val project = linkUsing(jersey, 120, ProjectStatus.DONE)
        val token = t.fabrics.delete(jersey)!!
        assertTrue(t.projects.observeFabrics(project).first().isEmpty())
        t.deleter.undo(token)
        assertEquals(120, t.projects.observeFabrics(project).first().single().usedCm)
    }

    @Test
    fun relinkingWithinTheUndoWindowRevivesTheAmountUsed() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey"))
        val project = linkUsing(jersey, 80, ProjectStatus.PLANNED)
        t.projects.removeFabric(t.projects.observeFabrics(project).first().single().linkId)
        t.projects.addFabric(project, jersey)
        assertEquals(80, t.projects.observeFabrics(project).first().single().usedCm)
    }

    /** SPEC 6: after the Undo window a deleted fabric goes for good with its links and photos, each logged. */
    @Test
    fun purgeRemovesADeletedFabricWithItsLinksAndPhotos() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey"))
        val project = linkUsing(jersey, 50, ProjectStatus.DONE)
        val photo = t.photos.add(PhotoOwner.FABRIC, jersey) { TestDb.jpeg(20, 20).inputStream() }
        t.fabrics.delete(jersey)
        t.time.advance(120_000)
        t.photoFiles.file(photo).setLastModified(0) // files carry the real clock, the test runs on FakeTime
        t.purge()
        for (table in listOf("fabric", "project_fabric", "photo")) assertEquals(table, 0, t.count(table, live = false))
        assertEquals(3, t.count("deletion_log", live = false))
        assertFalse(t.photoFiles.file(photo).exists())
        assertEquals(1, t.count("project", "id = '$project'"))
    }

    /** Step 2 (ROADMAP): purging a deleted expense leaves its fabric in the stash, without the link. */
    @Test
    fun purgingAnExpenseDetachesItsFabric() = runTest {
        val purchase = t.purchases.create("Jersey 2 m", PurchaseCategory.FABRIC, 1850, LocalDate.of(2026, 12, 2))
        val jersey = t.fabrics.create(NewFabric("Jersey"))
        t.fabrics.edit(jersey) { it.copy(purchaseId = purchase) }
        t.purchases.delete(purchase)
        t.time.advance(120_000)
        t.purge()
        assertNull(fabric(jersey).fabric.purchaseId)
    }

    /** SPEC 4.4: "New fabric" keeps what was added under "Add details". */
    @Test
    fun aNewFabricKeepsItsDetails() = runTest {
        val id = t.fabrics.create(NewFabric("Jersey", composition = " 95% cotton ", weightGsm = 180, location = "Box 3", notes = "Soft"))
        val f = fabric(id).fabric
        assertEquals(listOf("95% cotton", 180, "Box 3", "Soft"), listOf(f.composition, f.weightGsm, f.location, f.notes))
    }

    /** SPEC 4.4: the first price creates the fabric's expense, later ones change it; removing it is a deletion with Undo. */
    @Test
    fun aPriceLivesOnTheFabricsExpense() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey"))
        t.fabrics.setBought(jersey, "Jersey", 1850, " Stoffkiste ", LocalDate.of(2026, 12, 1))
        val id = fabric(jersey).fabric.purchaseId!!
        val first = t.purchases.observe(id).first()!!
        assertEquals(listOf("Jersey", PurchaseCategory.FABRIC, 1850L, "Stoffkiste"), listOf(first.name, first.category, first.priceCents, first.shop))
        t.fabrics.setBought(jersey, "Other name", 2000, "", LocalDate.of(2026, 12, 2))
        assertEquals(id, fabric(jersey).fabric.purchaseId)
        val second = t.purchases.observeAll().first().single()
        assertEquals(listOf("Jersey", 2000L, "", LocalDate.of(2026, 12, 2)), listOf(second.name, second.priceCents, second.shop, second.boughtOn))
        assertEquals(jersey, t.fabrics.observeByPurchase(id).first()!!.fabric.id)
        val token = t.purchases.delete(id)!!
        assertNull(t.purchases.observe(id).first())
        t.deleter.undo(token)
        assertEquals(2000L, t.purchases.observe(id).first()!!.priceCents)
        // Deleting the fabric keeps the money spent.
        t.fabrics.delete(jersey)
        assertEquals(1, t.purchases.observeAll().first().size)
        assertNull(t.fabrics.observeByPurchase(id).first())
    }

    /** SPEC 4.4: a new price within the Undo window of "Remove price" revives the expense; Undo then adds no second one. */
    @Test
    fun aNewPriceAfterRemovingRevivesTheExpense() = runTest {
        val jersey = t.fabrics.create(NewFabric("Jersey"))
        t.fabrics.setBought(jersey, "Jersey", 1850, "", LocalDate.of(2026, 12, 1))
        val id = fabric(jersey).fabric.purchaseId!!
        val token = t.purchases.delete(id)!!
        t.fabrics.setBought(jersey, "Jersey", 900, "", LocalDate.of(2026, 12, 2))
        t.deleter.undo(token)
        val live = t.purchases.observeAll().first()
        assertEquals(listOf(id to 900L), live.map { it.id to it.priceCents })
        assertEquals(id, fabric(jersey).fabric.purchaseId)
    }

    /** SPEC 4.4: a price in "New fabric" creates the expense, dated today; none creates nothing. */
    @Test
    fun newFabricWithAPriceCreatesItsExpense() = runTest {
        val jersey = t.fabrics.create(NewFabric(priceCents = 1250, expenseName = "Jersey · Blue"))
        t.fabrics.create(NewFabric(name = "No price"))
        val purchase = t.purchases.observeAll().first().single()
        assertEquals(listOf("Jersey · Blue", 1250L, t.time.today()), listOf(purchase.name, purchase.priceCents, purchase.boughtOn))
        assertEquals(purchase.id, fabric(jersey).fabric.purchaseId)
    }

    /** SPEC 4.5: a notion's price is an expense of category Notions, its amounts are counted like a fabric's. */
    @Test
    fun aNotionIsPaidAndUsedLikeAFabric() = runTest {
        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS, size = " 11.5 mm ", amountCm = 12, priceCents = 390, expenseName = "Buttons"))
        assertEquals(listOf(NotionKind.BUTTONS, "11.5 mm"), fabric(buttons).fabric.let { listOf(it.notionKind, it.size) })
        assertEquals(PurchaseCategory.NOTIONS, t.purchases.observeAll().first().single().category)
        val project = linkUsing(buttons, 4, ProjectStatus.PLANNED)
        assertEquals(12 to 4, fabric(buttons).let { it.remainingCm to it.plannedTotalCm })
        t.projects.setStatus(project, ProjectStatus.IN_PROGRESS)
        assertEquals(8 to 0, fabric(buttons).let { it.remainingCm to it.plannedTotalCm })
        val link = t.projects.observeFabrics(project).first().single()
        assertEquals(listOf(NotionKind.BUTTONS, "11.5 mm"), listOf(link.notionKind, link.size))
    }

    /** SPEC 4.5: a removed link still counts as used, since Undo brings its amount back. */
    @Test
    fun aRemovedLinkStillCountsAsUsed() = runTest {
        val buttons = t.fabrics.create(NewFabric(notionKind = NotionKind.BUTTONS))
        assertFalse(t.fabrics.observeHasUsed(buttons).first())
        val project = linkUsing(buttons, 4, ProjectStatus.PLANNED)
        val token = t.projects.removeFabric(t.projects.observeFabrics(project).first().single().linkId)!!
        assertTrue(t.projects.observeFabrics(project).first().isEmpty())
        assertTrue(t.fabrics.observeHasUsed(buttons).first())
        t.deleter.undo(token)
        assertEquals(4, t.projects.observeFabrics(project).first().single().usedCm)
        assertTrue(t.fabrics.observeHasUsed(buttons).first())
    }

    /** SPEC 3.2: the dropped fabric notes move to the end of the notes once; running it again changes nothing. */
    @Test
    fun fabricNotesFoldIntoTheNotesOnce() = runTest {
        val withNotes = t.projects.create("A")
        t.projects.edit(withNotes) { it.copy(notes = "Lined", fabric = "2 m linen") }
        val withoutNotes = t.projects.create("B")
        t.projects.edit(withoutNotes) { it.copy(fabric = "1 m jersey") }
        repeat(2) { t.db.projectDao().foldFabricIntoNotes(t.time.nowMillis()) }
        assertEquals(listOf("Lined\n\n2 m linen", ""), t.projects.get(withNotes)!!.let { listOf(it.notes, it.fabric) })
        assertEquals("1 m jersey", t.projects.get(withoutNotes)!!.notes)
    }
}
