package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Assert.assertEquals
import kotlinx.coroutines.flow.first
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.ProjectStatus
import org.junit.After
import androidx.compose.ui.semantics.SemanticsActions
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

    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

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

        // A machine setting with a new machine and its values in one dialog, straight from the project (SPEC 5.2).
        compose.onNodeWithTag("addSetup").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Jersey seam")
        compose.onNodeWithText("New setting “Jersey seam”").performClick()
        compose.onNodeWithTag("dialogText").assertTextEquals("Jersey seam") // the New setting dialog has the name filled in
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save").assertExists() // no machine yet
        compose.onNodeWithTag("newMachine").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Overlock")
        compose.onNodeWithTag("type-OVERLOCKER").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithTag("field-differential_feed").performScrollTo().performTextInput("1.3") // back, the overlocker's fields
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Jersey seam · Overlock") // linked; the project stays open
        compose.onNodeWithText("Jersey seam · Overlock").performClick()
        waitFor("Overlock · Overlocker")
        compose.onNodeWithText("1.3").assertExists()
        back()
        pageOpen()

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
        waitForTag("suggest-Alteration")
        compose.onNodeWithTag("suggest-Alteration").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Skirt")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Jeans").assertExists()
        compose.onNodeWithTag("search").performTextInput("x") // the cursor is at the end (SPEC 2)
        compose.onNodeWithTag("search").assert(hasText("Alterationx"))
    }

    /** SPEC 4.1: the type picked in the New pattern dialog (or changed on the page) groups the Library pattern list. */
    @Test
    fun patternTypeGroupsTheLibrary() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PATTERNS")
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
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-garmentType").fetchSemanticsNodes().isNotEmpty() }
        back()
        waitFor("No type (1)")
        // On the page too, a tap on the ticked type clears it (SPEC 2).
        compose.onNodeWithText("Raglan").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-garmentType").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("edit-garmentType").performClick()
        compose.onNodeWithTag("type-SKIRT").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Skirt").fetchSemanticsNodes().isEmpty() }
        // Without any typed pattern the list is no longer grouped (SPEC 4.1).
        back()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("No type", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    /** SPEC 2, 4.1: "New pattern" takes the designer, and link and notes through "Add details" like the page. */
    @Test
    fun newPatternTakesDesignerLinkAndNotes() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PATTERNS")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").assertIsFocused()
        compose.onNodeWithTag("dialogText").performTextInput("Lotte")
        compose.onNodeWithTag("field-designer").performScrollTo().performTextInput("Fadenkäfer")
        compose.onNodeWithTag("add-link").performScrollTo().performClick()
        compose.onTopDialog("dialogText").performTextInput("fadenkaefer.de/lotte")
        // Rotating keeps the form, the link dialog on top of it and what was typed in both.
        compose.activityRule.scenario.recreate()
        waitFor("fadenkaefer.de/lotte")
        compose.onTopDialog("dialogSave").performClick()
        compose.onNodeWithTag("dialogText").assertIsNotFocused().assertTextContains("Lotte")
        waitFor("fadenkaefer.de/lotte") // now a row of the form; the name typed before stays
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onTopDialog("dialogText").performTextInput("Size 38 fits")
        compose.onTopDialog("dialogSave").performClick()
        waitFor("Size 38 fits")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-garmentType").fetchSemanticsNodes().isNotEmpty() }
        waitFor("Lotte")
        listOf("Fadenkäfer", "fadenkaefer.de/lotte", "Size 38 fits").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun aSingleMachineIsPreselectedButAnotherCanBeAdded() {
        val container = (compose.activity.application as SewFarApp).container
        runBlocking { container.machines.createSetup(container.machines.create("Juki", MachineType.COVERSTITCH), "Seam") }
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("addSetup").performScrollTo().performClick()
        waitFor("Seam") // the machine to preselect is loaded together with its settings
        compose.onNodeWithTag("pickerSearch").performTextInput("Hem")
        compose.onNodeWithText("New setting “Hem”").performClick()
        // The only machine is chosen but visible: its coverstitch fields show at once.
        compose.onNodeWithTag("field-looper_tension_lever").performScrollTo().performTextInput("SOFT")
        compose.onNodeWithTag("field-stitch_length").performScrollTo().performTextInput("3")
        compose.onNodeWithTag("newMachine").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Brother")
        compose.onNodeWithTag("type-SEWING_MACHINE").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        // Switched to the new machine: its fields; the shared stitch length keeps its value, the lever is not saved.
        compose.onNodeWithTag("field-looper_tension_lever").assertDoesNotExist()
        compose.onNodeWithTag("field-stitch_length").performScrollTo().assertTextEquals("3")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Hem · Brother")
        runBlocking {
            assertEquals(listOf("Brother", "Juki"), container.machines.observeAll().first().map { it.name })
            val setup = container.machines.observeSetups().first().single { it.title == "Hem" }
            assertEquals(mapOf("stitch_length" to "3"), container.machines.observeValues(setup.id).first().associate { it.key to it.value })
        }
    }

    @Test
    fun cancellingTheSettingLeavesNoNewMachine() {
        val container = (compose.activity.application as SewFarApp).container
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("addSetup").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Hem")
        compose.onNodeWithText("New setting “Hem”").performClick()
        compose.onNodeWithTag("newMachine").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Brother")
        compose.onNodeWithTag("type-SEWING_MACHINE").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithTag("machine-new").assertExists()
        compose.onNodeWithTag("dialogCancel").performClick()
        pageOpen()
        runBlocking { assertEquals(0, container.machines.observeAll().first().size) }
    }

    @Test
    fun aNewSettingOnTheMachinePageStaysThere() {
        val container = (compose.activity.application as SewFarApp).container
        runBlocking { container.machines.create("Juki", MachineType.COVERSTITCH) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("MACHINES")
        waitFor("Juki")
        compose.onNodeWithText("Juki").performClick()
        waitForTag("newSetup")
        compose.onNodeWithTag("newSetup").performScrollTo().performClick()
        compose.onNodeWithText("Juki · Coverstitch").assertExists() // the machine is fixed, shown as a line
        compose.onNodeWithTag("newMachine").assertDoesNotExist()
        compose.onNodeWithTag("dialogText").performTextInput("Hem")
        compose.onNodeWithTag("field-looper_tension_lever").performScrollTo().performTextInput("TIGHT")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Hem") // listed on the machine page, which stays open
        compose.onNodeWithTag("newSetup").assertExists()
        runBlocking {
            val setup = container.machines.observeSetups().first().single()
            assertEquals(mapOf("looper_tension_lever" to "TIGHT"), container.machines.observeValues(setup.id).first().associate { it.key to it.value })
        }
    }

    /** SPEC 2, 5.2: every field (empty ones too) in one "Values" form, back saves; name and notes are edited alone. */
    @Test
    fun aSettingsValuesAreOneFormItsNameAndNotesAlone() {
        val container = (compose.activity.application as SewFarApp).container
        runBlocking {
            val machine = container.machines.create("Juki", MachineType.COVERSTITCH)
            container.machines.createSetup(machine, "Hem", mapOf("stitch_length" to "3", "looper_tension" to "4"))
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("MACHINES")
        waitFor("Juki")
        compose.onNodeWithText("Juki").performClick()
        waitFor("Hem")
        compose.onNodeWithText("Hem").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-values").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Presser foot pressure").assertDoesNotExist() // the page shows only filled values
        compose.onNodeWithTag("edit-values").performClick()
        compose.onNodeWithTag("field-stitch_length").performScrollTo().performTextReplacement("") // cleared = removed
        compose.onNodeWithTag("field-presser_foot_pressure").performScrollTo().performTextInput("2")
        compose.waitForIdle()
        Espresso.pressBack()
        waitFor("Presser foot pressure")
        compose.onNodeWithTag("edit").performClick() // rename
        compose.onNodeWithTag("dialogText").performTextReplacement("Jersey hem")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Jersey hem")
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Slow")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Slow")
        runBlocking {
            val setup = container.machines.observeSetups().first().single()
            assertEquals(mapOf("looper_tension" to "4", "presser_foot_pressure" to "2"), container.machines.observeValues(setup.id).first().associate { it.key to it.value })
            assertEquals("Slow", container.machines.observeSetup(setup.id).first()!!.notes)
        }
    }

    /** SPEC 2, 5.1: a machine's name (✎ in the top bar) and notes are edited alone. */
    @Test
    fun aMachinesNameAndNotesAreEditedAlone() {
        val container = (compose.activity.application as SewFarApp).container
        runBlocking { container.machines.create("Juki", MachineType.COVERSTITCH) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("MACHINES")
        waitFor("Juki")
        compose.onNodeWithText("Juki").performClick()
        waitForTag("edit")
        compose.onNodeWithTag("edit").performClick()
        compose.onNodeWithTag("dialogText").performTextReplacement("Juki MO")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Juki MO")
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Oil monthly")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Oil monthly")
    }

    /** SPEC 2: a "New …" form opened from a project's picker keeps what was typed when the phone is rotated. */
    @Test
    fun aNewPersonFromThePickerSurvivesRotation() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Dress")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("addPerson").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Lena")
        compose.onNodeWithText("Create “Lena”").performClick()
        compose.onNodeWithTag("dialogText").performTextInput(" B.")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("dialogText").assertTextContains("Lena B.")
    }

    /** SPEC 2, 5.1: name and type in one dialog (Save asks for the type); the type is then shown read-only. */
    @Test
    fun newMachineAsksForItsTypeOnce() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("MACHINES")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Juki")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save").assertExists()
        compose.onNodeWithTag("type-COVERSTITCH").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Coverstitch")
    }

    @Test
    fun libraryTextsAreEditedInADialog() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PATTERNS")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Raglan")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForTag("add-designer")
        // Empty texts are chips in "Add details" (SPEC 2).
        compose.onNodeWithTag("add-designer").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Studio X")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Studio X")
        // SPEC 4.1: the link is kept as typed; ↗ shows only once there is one.
        compose.onAllNodesWithTag("openLink").assertCountEquals(0)
        compose.onNodeWithTag("add-link").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("studio-x.de/raglan")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("studio-x.de/raglan")
        compose.onNodeWithTag("openLink").assertExists()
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
        // SPEC 4.2: "New person" opens with the name filled in and takes the measurements right away.
        compose.onNodeWithTag("dialogText").assertTextContains("Lena")
        compose.onNodeWithTag("add-measurements").performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performScrollTo().performTextInput("55,5")
        compose.onTopDialog("dialogSave").performClick()
        waitFor("55.5 cm") // back in "New person"
        compose.onNodeWithTag("dialogSave").performClick()
        // Linked once the add chip is gone (the title also contains "Lena").
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("addPerson").fetchSemanticsNodes().isEmpty() }
        // A plain tap on a short name opens the person, not the remove × next to it.
        compose.onNodeWithText("Lena", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("Measured on")
        compose.onNodeWithText("55.5 cm").assertExists()

        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithTag("measure-waist").performScrollTo().performTextReplacement("56")
        compose.waitForIdle() // on a phone there is always a frame between typing and back
        Espresso.pressBack() // saves the form, a dialog of its own
        waitFor("56 cm")
        back()
        waitFor("Measurements from")
        // Collapsed until the heading is tapped (SPEC 3.2).
        compose.onNodeWithText("56 cm").assertDoesNotExist()
        compose.onNodeWithTag("measurementsHeader").performScrollTo().performClick()
        waitFor("56 cm")
    }

    @Test
    fun sizeIsShownLikeNotes() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hoodie")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("add-size").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("122")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("122")
        compose.onNodeWithTag("edit-fabric").assertDoesNotExist() // fabric notes went into the notes (SPEC 3.2)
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
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hem 3 cm")
        compose.waitForIdle()
        Espresso.pressBack() // editing: back saves
        waitFor("Hem 3 cm")
    }

    /** SPEC 2: rotating keeps the open Size and Notes dialogs with what was typed. */
    @Test
    fun sizeAndNotesDialogsSurviveRotation() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        for ((tag, text) in listOf("add-size" to "122", "add-notes" to "Hem 3 cm")) {
            compose.onNodeWithTag(tag).performScrollTo().performClick()
            compose.onNodeWithTag("dialogText").performTextInput(text)
            compose.activityRule.scenario.recreate()
            waitFor(text)
            compose.onNodeWithTag("dialogText").assertTextContains(text) // still in the dialog, not saved to the page
            compose.onNodeWithTag("dialogSave").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("dialogText").fetchSemanticsNodes().isEmpty() }
        }
    }

    /** SPEC 2, long texts: notes open full screen; ✕ discards. */
    @Test
    fun closingTheFullScreenNotesEditorDiscards() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Never saved")
        compose.onNodeWithTag("dialogCancel").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("dialogText").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Never saved").assertDoesNotExist()
    }

    /** SPEC 2, long texts: the cursor starts at the end, so typing adds to the notes. */
    @Test
    fun typingInTheNotesEditorAppends() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hem")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Hem")
        compose.onNodeWithTag("edit-notes").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput(" 3 cm")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Hem 3 cm")
    }

    /**
     * SPEC 3.2: the first pattern takes the project's size, which then shows on the pattern's row; a tap on the row
     * edits size and adjustments, "Open pattern" opens it.
     */
    @Test
    fun patternRowsShowSizeAndAdjustments() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Dress")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("add-size").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("122")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("122")
        compose.onNodeWithTag("addPattern").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Frieda")
        compose.onNodeWithText("Create “Frieda”").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Size 122") // the project's size moved onto the pattern, no separate Size line
        compose.onAllNodesWithText("122", substring = true).assertCountEquals(1)

        val row = SemanticsMatcher("pattern row") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("pattern-") == true }
        compose.onNode(row).performScrollTo().performClick()
        compose.onNodeWithTag("field-adjustments").performTextInput("lengthened 3 cm")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Size 122 · lengthened 3 cm")

        compose.onNode(row).performScrollTo().performClick()
        compose.onNodeWithTag("openPattern").performClick()
        waitFor("Used in")
    }

    /** SPEC 2: a pre-filled field opens with the cursor at the end (here the small Size dialog). */
    @Test
    fun typingInAPrefilledFieldAppends() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Skirt")
        compose.onNodeWithTag("dialogSave").performClick()
        pageOpen()
        compose.onNodeWithTag("add-size").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("122")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("122")
        compose.onNodeWithTag("edit-size").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("/128")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("122/128")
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
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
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
        compose.waitUntil(5_000) { runBlocking { !(compose.activity.application as SewFarApp).container.settings.trackTime.first() } }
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

    /** SPEC 2: two quick taps on Save, before the dialog can close, create one project. */
    @Test
    fun aDoubleTapOnSaveCreatesOneProject() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hoodie")
        val tap = compose.onNodeWithTag("dialogSave").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { repeat(2) { tap() } }
        pageOpen()
        compose.waitForIdle()
        val projects = (compose.activity.application as SewFarApp).container.projects
        assertEquals(1, runBlocking { projects.observeAll().first().size })
    }

    /** SPEC 3.2: only a Done project offers it; the new one opens with only home below it, and a double tap creates one. */
    @Test
    fun sewAgainOpensOneNewPlannedProject() {
        val projects = (compose.activity.application as SewFarApp).container.projects
        val old = runBlocking { projects.create("Twirl dress").also { projects.edit(it) { p -> p.copy(notes = "Lined bodice") } } }
        waitFor("Twirl dress")
        compose.onNodeWithText("Twirl dress").performClick()
        pageOpen()
        for (status in listOf("PLANNED", "IN_PROGRESS")) {
            compose.onNodeWithTag("status-$status").performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { projects.get(old)!!.status.name } == status }
            compose.waitForIdle()
            compose.onNodeWithTag("sewAgain").assertDoesNotExist()
        }
        compose.onNodeWithTag("status-DONE").performClick()
        waitForTag("sewAgain")
        compose.onNodeWithText("Sew again").assertExists()

        val tap = compose.onNodeWithTag("sewAgain").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { repeat(2) { tap() } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Lined bodice").fetchSemanticsNodes().isEmpty() }
        pageOpen()
        compose.onNodeWithTag("sewAgain").assertDoesNotExist()
        compose.onNodeWithText("Twirl dress").assertExists()
        assertEquals(listOf(ProjectStatus.PLANNED, ProjectStatus.DONE), runBlocking { projects.observeAll().first().map { it.status } })
        back()
        waitForTag("newProject")
        waitFor("Planned (1)")
        waitFor("Done (1)")
    }
}
