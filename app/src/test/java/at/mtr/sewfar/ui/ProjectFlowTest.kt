package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 2, 3: name dialog, pattern and machine setting created inline, edit form, timer, delete and undo. */
@RunWith(RobolectricTestRunner::class)
// Default Robolectric screen (320x470dp): a larger qualifier made dialogs with text fields never go idle.
// Off-screen controls are reached with performScrollTo.
@Config(qualifiers = "en")
class ProjectFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun pageOpen() =
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("status-DONE").fetchSemanticsNodes().isNotEmpty() }

    @After fun resetSettings() = runBlocking { (compose.activity.application as SewFarApp).container.settings.setTrackTime(true) }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun createWithPatternSettingAndTimerThenDeleteAndUndo() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hoodie")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()

        compose.onNodeWithTag("addPattern").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Raglan")
        compose.onNodeWithText("Create “Raglan”").performClick()
        compose.onNodeWithTag("dialogText").assertTextEquals("Raglan") // New pattern dialog, type optional (SPEC 4.1)
        compose.onNodeWithTag("type-T_SHIRT").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Raglan · T-shirt")

        // A machine setting with a new machine, straight from the project; its form opens for the values.
        compose.onNodeWithTag("addSetup").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Jersey seam")
        compose.onNodeWithText("New setting “Jersey seam”").performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Overlock")
        compose.onNodeWithText("Create “Overlock”").performClick()
        compose.onNodeWithTag("dialogText").assertTextEquals("Overlock") // the New machine dialog has the name filled in
        compose.onNodeWithTag("type-OVERLOCKER").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("field-differential_feed").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field-differential_feed").performTextInput("1.3")
        compose.onNodeWithTag("save").performClick()
        waitFor("Overlock · Overlocker") // view mode: machine chip with its type
        compose.onNodeWithText("1.3").assertExists()
        back()
        waitFor("Jersey seam · Overlock")

        compose.onNodeWithTag("timer").performScrollTo().performClick()
        waitFor("Stop")
        back()
        waitFor("In progress (1)")

        compose.onNodeWithText("Hoodie").performClick()
        pageOpen() // the project page is open, not still sliding in
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithText("Delete “Hoodie”?").assertExists() // asks first (SPEC 2)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("status-DONE").assertExists() // still on the page
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithTag("confirmDelete").performClick()
        waitFor("Project deleted")
        compose.onNodeWithText("Undo").performClick()
        waitFor("Hoodie")
    }

    @Test
    fun undoBarSurvivesRotation() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithTag("confirmDelete").performClick()
        waitFor("Project deleted")

        compose.activityRule.scenario.recreate()

        waitFor("Project deleted")
        compose.onNodeWithText("Undo").performClick()
        waitFor("Skirt")
    }

    /** SPEC 3.1, 3.2: a tag picked from the suggestions; the empty search offers it and a tap filters the list. */
    @Test
    fun tagFromSuggestionsFiltersTheSearch() {
        for (name in listOf("Skirt", "Jeans")) {
            compose.onNodeWithTag("newProject").performClick()
            compose.onNodeWithTag("dialogText").performTextInput(name)
            compose.onNodeWithTag("dialogSave").performClick()
            pageOpen()
            if (name == "Jeans") {
                compose.onNodeWithTag("addTag").performScrollTo().performClick()
                compose.onNodeWithTag("pick-Alteration").performClick()
                compose.onNodeWithTag("pick-Gift").performClick() // several in one go
                // Ticked labels move above the others (SPEC 3.2), once the tick is back from the database.
                compose.waitUntil(5_000) {
                    compose.onNodeWithTag("pick-Gift").getBoundsInRoot().top < compose.onNodeWithTag("pick-Costume").getBoundsInRoot().top
                }
                compose.onNodeWithTag("pickerDone").performClick()
                waitFor("Labels")
                compose.onNodeWithText("Gift").assertExists()
            }
            back()
            waitFor("Planned")
        }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithTag("suggest-Alteration").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Skirt")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Jeans").assertExists()
    }

    /** SPEC 4.1: the type picked in the New pattern dialog (or changed on the page) groups the Library pattern list. */
    @Test
    fun patternTypeGroupsTheLibrary() {
        compose.onNodeWithTag("library").performClick()
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Raglan")
        compose.onNodeWithTag("type-DRESS").performClick()
        compose.onNodeWithTag("type-HOODIE").performScrollTo().performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-garmentType").fetchSemanticsNodes().isNotEmpty() }
        waitFor("Hoodie & sweater")
        back()
        waitFor("Hoodie & sweater (1)")
        compose.onNodeWithText("Raglan").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-garmentType").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("edit-garmentType").performClick()
        compose.onNodeWithTag("type-SKIRT").performClick()
        waitFor("Skirt")
        back()
        waitFor("Skirt (1)")
        // A second tap deselects: the type stays optional.
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Tote")
        compose.onNodeWithTag("type-BAG").performClick()
        compose.onNodeWithTag("type-BAG").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-garmentType").fetchSemanticsNodes().isNotEmpty() }
        back()
        waitFor("No type (1)")
    }

    /** SPEC 2, 5.1: name and type in one dialog (Save waits for a type); the type is then shown read-only. */
    @Test
    fun newMachineAsksForItsTypeOnce() {
        compose.onNodeWithTag("library").performClick()
        compose.onNodeWithTag("tab-MACHINES").performClick()
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Juki")
        compose.onNodeWithTag("dialogSave").assertIsNotEnabled()
        compose.onNodeWithTag("type-COVERSTITCH").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Coverstitch")
    }

    @Test
    fun libraryTextsAreEditedInADialog() {
        compose.onNodeWithTag("library").performClick()
        compose.onNodeWithTag("tab-PATTERNS").performClick()
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Raglan")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Raglan")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("edit-designer").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Studio X")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Studio X")
        compose.onNodeWithTag("edit").performClick() // rename
        compose.onNodeWithTag("dialogText").performTextReplacement("Raglan shirt")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Raglan shirt")
    }

    @Test
    fun measurementsEnteredOnThePersonShowOnTheProject() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Dress for Lena")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("addPerson").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Lena")
        compose.onNodeWithText("Create “Lena”").performClick()
        // Linked once the add chip is gone (the title also contains "Lena").
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("addPerson").fetchSemanticsNodes().isEmpty() }
        // A plain tap on a short name opens the person, not the remove × next to it.
        compose.onNodeWithText("Lena", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("Not measured yet")

        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithTag("measure-waist").performScrollTo().performTextInput("55,5")
        compose.waitForIdle() // on a phone there is always a frame between typing and back
        back() // saves the form
        waitFor("Measured on")
        compose.onNodeWithText("55.5 cm").assertExists()
        back()
        waitFor("Measurements from")
    }

    @Test
    fun sizeAndFabricAreShownLikeNotes() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hoodie")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("edit-size").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("122")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("122") // the Size section appears and shifts the Add details row; don't click while it moves
        compose.onNodeWithTag("edit-fabric").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("1,5 m jersey")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("1,5 m jersey")
        compose.onNodeWithText("122").assertExists()
    }

    @Test
    fun backInATextDialogSavesButNotInANewDialog() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Never created")
        compose.waitForIdle()
        Espresso.pressBack() // a "New …" dialog discards (SPEC 2)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("dialogText").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Never created").assertDoesNotExist()

        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("edit-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hem 3 cm")
        compose.waitForIdle()
        Espresso.pressBack() // editing: back saves
        waitFor("Hem 3 cm")
    }

    @Test
    fun leavingDoneHidesTheFinishDateAndDoneBringsItBack() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Coat")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("status-DONE").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("finishedOn").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("status-IN_PROGRESS").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("finishedOn").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("startedOn").performScrollTo().performClick() // opens the date picker
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("status-DONE").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("finishedOn").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun emptySectionsFoldIntoTheAddRow() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Apron")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithText("Sewn for").assertDoesNotExist() // empty person section folded into the Add details row
        compose.onNodeWithText("Add details").performScrollTo().assertExists()
        compose.onNodeWithTag("edit-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Pocket left")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Pocket left")
        // An empty picker says what the record is good for (SPEC 2).
        compose.onNodeWithTag("addPattern").performScrollTo().performClick()
        waitFor("A linked pattern shows every project you sewed from it.")
    }

    @Test
    fun timeTrackingOffHidesTheTimer() {
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("trackTime").performClick()
        back()
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Apron")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("timer").assertDoesNotExist()
        compose.onNodeWithTag("timeTotal").assertDoesNotExist()
        back()
        waitFor("Planned (1)")
        compose.onAllNodes(hasContentDescription("Start")).assertCountEquals(0)
    }

    @Test
    fun aRunningTimerStaysStoppableWhenTimeTrackingIsOff() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Apron")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("timer").performScrollTo().performClick()
        waitFor("Stop")
        runBlocking { (compose.activity.application as SewFarApp).container.settings.setTrackTime(false) }
        compose.waitForIdle()
        compose.onNodeWithTag("timer").performScrollTo().performClick() // Stop
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("timer").fetchSemanticsNodes().isEmpty() }
    }
}
