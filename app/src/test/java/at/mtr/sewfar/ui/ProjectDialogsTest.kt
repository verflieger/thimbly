package at.mtr.sewfar.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.domain.MachineType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 2, 3.2: the project page's pattern, person, setting and label dialogs: rotation, back, Cancel and Undo. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ProjectDialogsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { count(tag) > 0 }
    private fun waitGone(tag: String) = compose.waitUntil(5_000) { count(tag) == 0 }
    private fun open(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
    private fun rotate() = compose.activityRule.scenario.recreate()

    /** Opens a new project's page; [fill] links records to it first. */
    private fun project(fill: suspend (String) -> Unit = {}): String {
        val id = runBlocking { c.projects.create("Coat").also { fill(it) } }
        waitFor("Coat")
        compose.onNodeWithText("Coat").performClick()
        waitForTag("status-DONE")
        return id
    }

    private fun pressBack() {
        compose.waitForIdle()
        Espresso.pressBack()
    }

    /** The tags of [wanted] nodes in the order they stand on the page. */
    private fun order(vararg wanted: String): List<String> {
        val tags = SemanticsMatcher("any tag") { it.config.getOrNull(SemanticsProperties.TestTag) != null }
        return compose.onAllNodes(tags).fetchSemanticsNodes().sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
            .map { it.config[SemanticsProperties.TestTag] }.filter { it in wanted }
    }

    @Test
    fun theSectionsKeepTheirOrder() {
        val chips = arrayOf("addPattern", "add-size", "addFabric", "addNotion", "addPerson", "addSetup", "addTag", "add-notes")
        val id = project()
        assertEquals(chips.toList(), order(*chips))
        // Opening and closing a dialog leaves the row as it was.
        for (tag in listOf("addPattern", "addPerson", "addSetup", "addTag")) {
            open(tag)
            waitForTag("pickerSearch")
            pressBack()
            waitGone("pickerSearch")
        }
        assertEquals(chips.toList(), order(*chips))

        runBlocking {
            c.projects.addPattern(id, c.patterns.create("Juna"))
            val person = c.persons.create("Lena")
            c.projects.edit(id) { it.copy(personId = person) }
            c.projects.addSetup(id, c.machines.createSetup(c.machines.create("Juki"), "Hem"))
            c.projects.addTag(id, "Gift")
        }
        for (text in listOf("Juna", "Lena", "Hem", "Gift")) waitFor(text) // each is loaded on its own
        // Filled sections stand above "Add details", which keeps the rest.
        assertEquals(listOf("addPattern", "remove-${person(id)}", "addSetup", "addTag", "addFabric", "addNotion", "add-notes"), order(*chips, "remove-${person(id)}"))
    }

    private fun person(project: String) = runBlocking { c.projects.get(project)!!.personId }

    @Test
    fun thePatternDialogsSurviveRotationAndRemovingCanBeUndone() {
        val id = project { runBlocking { c.patterns.create("Juna"); c.patterns.create("Mila") } }
        fun links() = runBlocking { c.projects.observePatterns(id).first() }
        open("addPattern")
        compose.onNodeWithTag("pickerSearch").performTextInput("Jun")
        rotate()
        compose.onNodeWithTag("pickerSearch").assertTextContains("Jun")
        waitFor("Juna")
        compose.onNodeWithText("Juna").performClick()
        compose.waitUntil(5_000) { links().size == 1 }
        val link = links().single().linkId
        waitForTag("pattern-$link")
        assertEquals(0, count("pickerSearch"))

        open("addPattern")
        waitFor("Mila")
        assertEquals(0, count("pick-${links().single().patternId}")) // already linked, so not offered
        compose.onNodeWithTag("pickerSearch").performTextInput("Frieda")
        compose.onNodeWithText("Create “Frieda”").performClick()
        compose.onNodeWithTag("dialogText").performTextInput(" 2")
        rotate()
        compose.onNodeWithTag("dialogText").assertTextContains("Frieda 2")
        pressBack() // a "New …" dialog discards, back on the page and not in the picker
        waitGone("dialogText")
        assertEquals(0, count("pickerSearch"))
        assertEquals(1, links().size)

        open("pattern-$link")
        compose.onNodeWithTag("field-adjustments").performTextInput("longer")
        rotate()
        compose.onNodeWithTag("field-adjustments").assertTextContains("longer")
        assertEquals("", links().single().adjustments)
        pressBack() // editing: back saves
        waitGone("field-adjustments")
        compose.waitUntil(5_000) { links().single().adjustments == "longer" }
        open("pattern-$link")
        compose.onNodeWithTag("field-adjustments").performTextReplacement("shorter")
        compose.onNodeWithText("Cancel").performClick()
        waitGone("field-adjustments")
        assertEquals("longer", links().single().adjustments)

        open("remove-$link")
        waitGone("pattern-$link")
        compose.onNodeWithText("Undo").performClick()
        waitForTag("pattern-$link")
        assertEquals("longer", links().single().adjustments)
    }

    @Test
    fun aPersonIsPickedAfterRotationAndRemovingCanBeUndone() {
        val lena = runBlocking { c.persons.create("Lena") }
        val id = project()
        open("addPerson")
        rotate()
        waitForTag("pick-$lena")
        open("pick-$lena")
        waitForTag("remove-$lena")
        assertEquals(0, count("pickerSearch"))
        open("remove-$lena")
        waitForTag("addPerson")
        assertEquals(null, person(id))
        compose.onNodeWithText("Undo").performClick()
        waitForTag("remove-$lena")
        assertEquals(lena, person(id))
    }

    @Test
    fun aNewSettingIsKeptWhileItsMachineIsAddedAndRemovingCanBeUndone() {
        val juki = runBlocking { c.machines.create("Juki", MachineType.COVERSTITCH).also { c.machines.createSetup(it, "Seam") } }
        val id = project()
        fun links() = runBlocking { c.projects.observeSetups(id).first() }
        open("addSetup")
        waitFor("Seam") // the machine to preselect is loaded together with its settings
        compose.onNodeWithTag("pickerSearch").performTextInput("Hem")
        rotate()
        compose.onNodeWithTag("pickerSearch").assertTextContains("Hem")
        compose.onNodeWithText("New setting “Hem”").performClick()
        compose.onNodeWithTag("field-stitch_length").performScrollTo().performTextInput("3")
        rotate()
        compose.onNodeWithTag("field-stitch_length").performScrollTo().assertTextEquals("3")
        open("newMachine")
        compose.onNodeWithTag("dialogText").performTextInput("Brother")
        rotate()
        compose.onNodeWithTag("dialogText").assertTextContains("Brother")
        pressBack() // no machine: back in the setting, nothing lost
        waitForTag("field-stitch_length")
        compose.onNodeWithTag("dialogText").assertTextContains("Hem")
        compose.onNodeWithTag("field-stitch_length").performScrollTo().assertTextEquals("3")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Hem · Juki")
        assertEquals(listOf(juki), runBlocking { c.machines.observeAll().first() }.map { it.id })

        val link = links().single().linkId
        open("remove-$link")
        waitGone("remove-$link")
        assertEquals(0, links().size)
        compose.onNodeWithText("Undo").performClick()
        waitForTag("remove-$link")
        open("addSetup") // picking an existing one
        rotate()
        waitForTag("pickerSearch")
        pressBack()
        waitGone("pickerSearch")
        assertEquals(1, links().size)
    }

    @Test
    fun aLabelIsCreatedRenamedUntickedAndTickedAgain() {
        val id = project()
        fun labels() = runBlocking { c.projects.observeTags(id).first() }.map { it.name }
        fun waitForLabels(vararg names: String) = compose.waitUntil(5_000) { labels() == names.toList() }
        open("addTag")
        compose.onNodeWithTag("pickerSearch").performTextInput("Wintr")
        compose.onNodeWithText("Create “Wintr”").performClick()
        waitForLabels("Wintr")
        waitForTag("edit-Wintr") // the picker stays open
        compose.onNodeWithTag("edit-Wintr").performClick()
        compose.onNodeWithTag("dialogText").performTextReplacement("Winter")
        rotate()
        compose.onNodeWithTag("dialogText").assertTextContains("Winter")
        compose.onNodeWithText("Cancel").performClick() // back to the picker, nothing renamed
        waitForTag("edit-Wintr")
        compose.onNodeWithTag("edit-Wintr").performClick()
        compose.onNodeWithTag("dialogText").performTextReplacement("Winter")
        pressBack() // editing: back saves, and returns to the picker
        waitForLabels("Winter")
        compose.onNodeWithTag("pickerSearch").performTextInput("Wint") // brings a leftover "Wintr" into view
        waitForTag("pick-Winter")
        waitGone("pick-Wintr")
        compose.onNodeWithTag("pick-Winter").performClick()
        waitForLabels()
        rotate()
        // No longer in use, but still listed so it can be ticked again; the search brings it into view.
        compose.onNodeWithTag("pickerSearch").performTextReplacement("Winter")
        waitForTag("pick-Winter")
        compose.onNodeWithTag("pick-Winter").performClick()
        waitForLabels("Winter")
        compose.onNodeWithTag("pickerDone").performClick()
        waitGone("pickerSearch")
        val link = runBlocking { c.projects.observeTags(id).first() }.single().linkId
        open("remove-$link")
        waitForLabels()
        compose.onNodeWithText("Undo").performClick()
        waitForLabels("Winter")
        waitForTag("remove-$link")
    }
}
