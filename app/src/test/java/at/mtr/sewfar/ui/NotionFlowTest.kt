package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PurchaseCategory
import at.mtr.sewfar.ui.common.formatAmount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 3.2, 4.5: notions on a project, their form and page, and how they stay apart from fabrics. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class NotionFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun openProject(name: String) {
        waitFor(name)
        compose.onNodeWithText(name).performClick()
        waitForTag("status-DONE")
    }

    @Test
    fun aNotionCreatedOnAProjectShowsWhatIsLeft() {
        runBlocking { c.projects.create("Blouse") }
        openProject("Blouse")
        compose.onNodeWithTag("addNotion").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Shell")
        compose.onNodeWithText("Create “Shell”").performClick()
        compose.onNodeWithTag("dialogText").assertTextEquals("Shell")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save").assertExists() // the name isn't enough, the kind sets the unit
        compose.onNodeWithTag("field-amount").assertDoesNotExist()
        compose.onNodeWithTag("notionKindField").performScrollTo().performClick()
        compose.onNodeWithTag("notionKindItem-ELASTIC").performScrollTo().performClick()
        compose.onNodeWithTag("field-amount").performTextInput("1.5")
        compose.onNodeWithTag("notionKindField").performScrollTo().performClick()
        compose.onNodeWithTag("notionKindItem-BUTTONS").performScrollTo().performClick()
        compose.onNodeWithTag("field-amount").performTextInput("12") // the metres are gone, else "1.512"
        compose.onNodeWithTag("field-size").performTextInput("11.5 mm")
        for (colour in listOf("WHITE", "RED")) compose.onNodeWithTag("colour-$colour").performScrollTo().performClick() // as for a fabric (SPEC 4.5)
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("purchasePrice").performTextInput("3.90")
        compose.onTopDialog("dialogSave").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Shell · Buttons") // linked, the project stays open
        compose.onNodeWithTag("field-used").assertDoesNotExist() // one just created doesn't ask for the amount

        compose.onNodeWithText("Add amount").performScrollTo().performClick()
        compose.onNodeWithTag("field-used").performTextInput("14")
        compose.onNodeWithText("2 pcs too little").assertExists()
        compose.onNodeWithTag("field-used").performTextReplacement("4")
        compose.onNodeWithText("Leaves 8 pcs").assertExists()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("4 pcs planned")
        compose.onNodeWithTag("status-DONE").performScrollTo().performClick()
        waitFor("4 pcs used · 8 pcs left")

        compose.onNodeWithText("4 pcs used · 8 pcs left").performScrollTo().performClick()
        compose.onNodeWithText("Open notion").performClick()
        waitForTag("amount")
        compose.onNodeWithText("8 pcs left").assertExists()
        compose.onNodeWithTag("add-width").assertDoesNotExist() // only a fabric has one
        compose.onNodeWithText("11.5 mm").performScrollTo().assertExists()
        compose.onNodeWithText("White/Red").performScrollTo().performClick()
        compose.onNodeWithTag("colour-BLUE").performClick()
        waitFor("White/Red/Blue")
        compose.onNodeWithText("Done").performClick()
        waitFor("Done · 4 pcs") // loaded apart from the notion
        compose.onNodeWithText("Done · 4 pcs").performScrollTo().assertExists() // Used in
        compose.onNodeWithTag("add-weight").assertDoesNotExist() // only a fabric has one
        assertEquals(PurchaseCategory.NOTIONS, runBlocking { c.purchases.observeAll().first().single() }.category)

        // The Sewing room lists it under Notions, with what is left.
        compose.back(2)
        compose.onNodeWithTag("library").performClick()
        waitFor("1 notion")
        compose.openRoomList("NOTIONS")
        waitFor("8 pcs left · Buttons")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithText("New notion").assertExists()
    }

    private fun AndroidComposeTestRule<*, MainActivity>.back(times: Int = 1) = repeat(times) {
        runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
    }

    private fun openKindDialog(notion: String) {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("NOTIONS")
        waitFor(notion)
        compose.onNodeWithText(notion).performClick()
        waitForTag("edit-kind")
        compose.onNodeWithTag("edit-kind").performScrollTo().performClick()
    }

    /** SPEC 4.5: nothing counted yet, so a wrong unit can still be corrected; an amount then fixes the unit. */
    @Test
    fun withoutAnyAmountEveryKindIsOffered() {
        val id = runBlocking { c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS)).also { c.projects.addFabric(c.projects.create("Bag"), it) } }
        openKindDialog("Shell")
        waitForTag("type-ELASTIC")
        for (k in NotionKind.entries) compose.onNodeWithTag("type-$k").assertExists()
        compose.onNodeWithTag("type-ELASTIC").performClick()
        compose.waitUntil(5_000) { runBlocking { c.fabrics.observe(id).first()!!.fabric.notionKind == NotionKind.ELASTIC } }
        runBlocking { c.fabrics.edit(id) { it.copy(amountCm = 300.0) } }
        waitForTag("amount")
        compose.onNodeWithTag("edit-amount").assertExists() // ✎ as on a fabric (SPEC 4.4)
        compose.onNodeWithTag("edit-kind").performScrollTo().performClick()
        for (k in NotionKind.entries) compose.onNodeWithTag("type-$k").run { if (k.inPieces) assertDoesNotExist() else assertExists() }
    }

    /** SPEC 4.5: an amount used by a project keeps the unit, also one of a deleted project that Undo can bring back. */
    @Test
    fun anAmountUsedByADeletedProjectKeepsTheUnit() {
        runBlocking {
            val id = c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS))
            val project = c.projects.create("Bag")
            c.projects.addFabric(project, id)
            c.projects.setFabricUsed(c.projects.observeFabrics(project).first().single().linkId, 4.0)
            c.projects.delete(project)
        }
        openKindDialog("Shell")
        for (k in NotionKind.entries) compose.onNodeWithTag("type-$k").run { if (k.inPieces) assertExists() else assertDoesNotExist() }
    }

    /** SPEC 4.5: thread's "used" normally stays empty, so its dialog says when to fill it in. */
    @Test
    fun onlyThreadSaysToLeaveUsedEmpty() {
        runBlocking {
            val project = c.projects.create("Bag")
            c.projects.addFabric(project, c.fabrics.create(NewFabric("Mara", notionKind = NotionKind.THREAD, amountCm = 4.0)))
            c.projects.addFabric(project, c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS, amountCm = 12.0)))
        }
        openProject("Bag")
        waitFor("Mara · Thread")
        compose.onAllNodesWithText("Add amount").assertCountEquals(1) // only below the buttons (SPEC 3.2)
        compose.onNodeWithText("Mara · Thread").performScrollTo().performClick()
        compose.onNodeWithText("Leave empty until a spool is used up").assertExists()
        compose.onNodeWithTag("field-used").performTextInput("1")
        compose.onNodeWithText("Leaves 3 pcs").assertExists()
        compose.onNodeWithText("Leave empty until a spool is used up").assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Shell · Buttons").performScrollTo().performClick()
        compose.onNodeWithText("Leaves 12 pcs").assertExists()
        compose.onNodeWithText("Leave empty until a spool is used up").assertDoesNotExist()
    }

    /** SPEC 3.2, 4.5: a picked notion asks for the amount used, thread doesn't. */
    @Test
    fun pickingANotionAsksForTheAmountButThreadDoesNot() {
        val (thread, buttons) = runBlocking {
            c.projects.create("Bag")
            c.fabrics.create(NewFabric("Mara", notionKind = NotionKind.THREAD, amountCm = 4.0)) to
                c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS, amountCm = 12.0))
        }
        openProject("Bag")
        compose.onNodeWithTag("addNotion").performScrollTo().performClick()
        waitForTag("pick-$thread")
        compose.onNodeWithTag("pick-$thread").performClick()
        waitFor("Mara · Thread")
        compose.onNodeWithTag("field-used").assertDoesNotExist()

        compose.onNodeWithTag("addNotion").performScrollTo().performClick()
        compose.onNodeWithTag("pick-$buttons").performClick()
        waitForTag("field-used")
        compose.onNodeWithText("Skip").assertExists()
        compose.onNodeWithTag("openFabric").assertDoesNotExist()
        compose.onNodeWithTag("field-used").performTextInput("4")
        compose.onNodeWithText("Leaves 8 pcs").assertExists()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("4 pcs planned")
        compose.onNodeWithText("4 pcs planned").performScrollTo().performClick()
        compose.onNodeWithText("Open notion").assertExists() // a tap on the row opens it with the link
    }

    /** SPEC 3.1, 4.5: each picker offers only its half of the stash; search on home finds linked notions. */
    @Test
    fun fabricsAndNotionsStayApart() {
        runBlocking {
            c.fabrics.create(NewFabric("Dino", FabricType.JERSEY, amountCm = 150.0))
            val zip = c.fabrics.create(NewFabric(notionKind = NotionKind.ENDLESS_ZIPPER, size = "No. 5", colour = FabricColour.BLUE.name, amountCm = 300.0))
            c.projects.addFabric(c.projects.create("Bag"), zip)
            c.projects.create("Shirt")
        }
        waitFor("Shirt")
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Dino")
        compose.onNodeWithText("Endless zipper", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("filter-type").performClick()
        compose.onNodeWithTag("filterItem-ENDLESS_ZIPPER").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.back(2)

        openProject("Shirt")
        compose.onNodeWithTag("addFabric").performScrollTo().performClick()
        waitFor("Dino")
        compose.onNodeWithText("Endless zipper", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("addNotion").performScrollTo().performClick()
        compose.onNodeWithText("Dino").assertDoesNotExist()
        compose.onNodeWithTag("pickerSearch").performTextInput("zipper")
        compose.onNodeWithText("Endless zipper · No. 5 · Blue").assertExists()
        compose.onNodeWithText("3 m left").assertExists()
        compose.onNodeWithText("Cancel").performClick()

        compose.back()
        waitForTag("newProject")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithTag("search").performTextInput("no. 5")
        waitFor("Bag")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Shirt")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun amountsAreShownInTheirUnit() {
        val res = compose.activity.resources
        assertEquals(
            listOf("1 pc", "8 pcs", "0.08 m", "1.5 m"),
            listOf(formatAmount(res, 1.0, NotionKind.BUTTONS, LengthUnits.METRIC), formatAmount(res, 8.0, NotionKind.THREAD, LengthUnits.METRIC), formatAmount(res, 8.0, NotionKind.TAPE, LengthUnits.METRIC), formatAmount(res, 150.0, null, LengthUnits.METRIC)),
        )
    }
}
