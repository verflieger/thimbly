package at.mtr.sewfar.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.ui.projects.ProjectPdf
import at.mtr.sewfar.ui.projects.SheetSetup
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.6: the project sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectPdfTest {
    private lateinit var t: TestDb

    @Before fun setUp() { t = TestDb() }
    @After fun tearDown() = t.close()

    @Test
    fun fullProjectBecomesAPdf() = runTest {
        val id = t.projects.create("Summer dress")
        t.projects.setStatus(id, ProjectStatus.DONE)
        t.projects.edit(id) { it.copy(notes = List(40) { "Line $it of the notes, long enough to wrap around on the page at least once." }.joinToString("\n")) }
        val pattern = t.patterns.create("Mila", GarmentType.DRESS)
        t.patterns.edit(pattern) { it.copy(designer = "Studio X", url = "https://www.example.com/mila") }
        t.projects.addPattern(id, pattern)
        t.projects.addFabric(id, t.fabrics.create(NewFabric(
            name = "Striped jersey", amountCm = 300.0, composition = "95% cotton, 5% elastane", weightGsm = 220, widthCm = 150,
        )))
        val buttons = t.fabrics.create(NewFabric("Shell buttons", notionKind = NotionKind.BUTTONS, size = "11.5 mm", amountCm = 12.0))
        t.projects.addFabric(id, buttons)
        t.projects.setFabricUsed(t.projects.observeFabrics(id).first().last().linkId, 4.0)
        t.projects.addFabric(id, t.fabrics.create(NewFabric(notionKind = NotionKind.ZIPPER, size = "20 cm", colour = "BLUE")))
        val machine = t.machines.create("Brother", MachineType.SEWING_MACHINE)
        val setup = t.machines.createSetup(machine, "Jersey hem", mapOf("stitch_length" to "3.0", "needle" to "80 jersey"))
        t.projects.addSetup(id, setup)
        t.projects.addTag(id, "Gift")
        t.persons.create("Anna").also { p -> t.projects.edit(id) { it.copy(personId = p) } }
        repeat(8) { t.photos.add(PhotoOwner.PROJECT, id) { TestDb.jpeg(400, 300).inputStream() } }

        val state = t.projectPage.state(id).first()
        val values = t.machines.observeValues(setup).first().associate { it.key to it.value }
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        assertEquals(listOf(null, "4 pcs used", null), state.fabrics.map { ProjectPdf.usedText(res, it, LengthUnits.METRIC) })
        t.projects.setStatus(id, ProjectStatus.PLANNED)
        assertEquals(listOf(null, "4 pcs planned", null), t.projects.observeFabrics(id).first().map { ProjectPdf.usedText(res, it, LengthUnits.METRIC) })
        val sheet = ProjectPdf.layOut(
            res, state,
            listOf(SheetSetup(setup, MachineType.SEWING_MACHINE, values, "Walking foot on")), trackTime = true, units = LengthUnits.METRIC, now = t.time.now, t.photoFiles::file,
        )
        assertTrue("long notes continue on another page", sheet.pageCount >= 2)
        // PdfDocument has no Robolectric backend: draw the pages on bitmaps instead (build/sheet-<n>.png, to look at).
        repeat(sheet.pageCount) { n ->
            val bitmap = Bitmap.createBitmap(595 * 2, 842 * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            sheet.draw(n, Canvas(bitmap).apply { scale(2f, 2f) })
            File("build/sheet-$n.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** SPEC 3.6: below a named notion its size and colours; without a name its label has them. */
    @Test
    fun aNamedNotionShowsItsColours() = runTest {
        val id = t.projects.create("Bag")
        for (name in listOf("Coat zip", "")) t.projects.addFabric(id, t.fabrics.create(NewFabric(name, notionKind = NotionKind.ZIPPER, size = "20 cm", colour = "BLUE,WHITE")))
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        assertEquals(listOf("20 cm · Blue/White", ""), t.projects.observeFabrics(id).first().map { ProjectPdf.detailsText(res, it.fabric, LengthUnits.METRIC) })
    }

    /** SPEC 3.6, 9: the sheet has the app's units; pieces and g/m² stay. */
    @Test
    fun theSheetIsInTheAppsUnits() = runTest {
        val id = t.projects.create("Bag")
        t.projects.addFabric(id, t.fabrics.create(NewFabric("Linen", widthCm = 150, weightGsm = 220)))
        t.projects.addFabric(id, t.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS)))
        t.projects.observeFabrics(id).first().forEach { t.projects.setFabricUsed(it.linkId, if (it.fabric.notionKind == null) 148.59 else 4.0) }
        t.projects.setStatus(id, ProjectStatus.DONE)
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val links = t.projects.observeFabrics(id).first()
        fun shown(units: LengthUnits) = links.map { ProjectPdf.usedText(res, it, units) } + ProjectPdf.detailsText(res, links[0].fabric, units)
        assertEquals(listOf("1 5/8 yd used", "4 pcs used", "220 g/m² · 59 in wide"), shown(LengthUnits.INCHES))
        assertEquals(listOf("1.49 m used", "4 pcs used", "220 g/m² · 150 cm wide"), shown(LengthUnits.METRIC))
    }

    @Test
    fun missingPhotoFilesAreLeftOut() = runTest {
        val id = t.projects.create("Shirt")
        val photos = List(2) { t.photos.add(PhotoOwner.PROJECT, id) { TestDb.jpeg(400, 300).inputStream() } }
        t.photoFiles.file(photos.last()).delete() // the newest, so the cover
        val sheet = ProjectPdf.layOut(
            ApplicationProvider.getApplicationContext<android.content.Context>().resources, t.projectPage.state(id).first(),
            emptyList(), trackTime = true, units = LengthUnits.METRIC, now = t.time.now, t.photoFiles::file,
        )
        val bitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        sheet.draw(0, Canvas(bitmap))
        assertEquals(1, sheet.pageCount)
    }

    @Test
    fun headingMovesWithTheNextBlockAndBigBlocksStartANewPage() {
        val pages = ProjectPdf.paginate(listOf(50f to false, 10f to true, 30f to false, 90f to false, 5f to false), top = 0f, bottom = 70f)
        // The 90 high block can't fit anywhere: it gets a page of its own rather than an endless loop of new pages.
        assertEquals(listOf(listOf(0 to 0f), listOf(1 to 0f, 2 to 10f), listOf(3 to 0f), listOf(4 to 0f)), pages)
    }

    @Test
    fun fileNameIsSafe() {
        assertEquals("Hose_Rock_ Teil 2.pdf", ProjectPdf.fileName("  Hose/Rock:\n Teil   2 ", "Untitled"))
        assertEquals("Untitled.pdf", ProjectPdf.fileName("   ", "Untitled"))
        assertEquals(84, ProjectPdf.fileName("x".repeat(200), "Untitled").length)
    }
}
