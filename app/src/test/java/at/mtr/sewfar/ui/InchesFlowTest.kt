package at.mtr.sewfar.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.ProjectStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 9: the app in inches and yards, and that showing them never changes what is stored. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class InchesFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    @Before fun setUp() = units(LengthUnits.INCHES)

    // The app's DataStore outlives a test in Robolectric's process.
    @After fun tearDown() = units(null)

    private fun units(units: LengthUnits?) = runBlocking { c.settings.setUnits(units) }
    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
    private fun save() = compose.onNodeWithTag("dialogSave").performClick()

    @Test
    fun theSettingSwitchesTheUnits() {
        units(null)
        compose.onNodeWithTag("settings").performClick()
        waitForTag("units")
        compose.onNodeWithTag("units").performScrollTo().assertTextContains("Metric (m, cm)") // no US region
        compose.onNodeWithTag("units").performClick()
        compose.onNodeWithTag("type-INCHES").performClick()
        compose.waitUntil(5_000) { runBlocking { c.settings.units.first() == LengthUnits.INCHES } }
        waitFor("Inches and yards")
    }

    /** SPEC 2, 4.4: chips only below the field being typed in; amounts in yards, the width in inches. */
    @Test
    fun aNewFabricIsTypedWithFractions() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Linen")
        compose.onAllNodesWithTag("fraction-5/8").assertCountEquals(0)
        tap("field-amount")
        compose.onNodeWithTag("field-amount").performTextInput("1")
        tap("fraction-1/2")
        compose.onNodeWithTag("field-amount").assertTextContains("1 1/2")
        tap("fraction-5/8")
        compose.onNodeWithTag("field-amount").assertTextContains("1 5/8")
        compose.onNodeWithTag("fraction-5/8").assertIsSelected()
        compose.onNodeWithTag("fraction-1/2").assertIsNotSelected()
        tap("field-width")
        compose.onAllNodesWithTag("fraction-5/8").assertCountEquals(0) // widths are whole
        compose.onNodeWithTag("field-width").performTextInput("44")
        save()
        waitFor("1 5/8 yd left")
        waitFor("44 in")
        assertEquals(148.59 to 112, runBlocking { c.fabrics.observeAll().first().single().fabric.let { it.amountCm to it.widthCm } })
    }

    /** SPEC 9: a dialog opened by the very tap before a rotation fills in its number in the chosen units, not the region's. */
    @Test
    @Config(qualifiers = "en-rUS")
    fun aDialogOpenedWhileRotatingHasTheChosenUnits() {
        units(LengthUnits.METRIC)
        runBlocking { c.fabrics.create(NewFabric("Linen", amountCm = 150.0)) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("1.5 m left")
        compose.onNodeWithText("Linen").performClick()
        waitForTag("amount")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("amount").performClick()
        compose.activityRule.scenario.recreate()
        compose.mainClock.autoAdvance = true
        waitForTag("field-amount")
        compose.onNodeWithTag("field-amount").assertTextContains("1.5")
        compose.onNodeWithTag("field-amount").assertTextContains("m")
    }

    /** SPEC 9: Save on an untouched field, in either unit, keeps 1.5 m and 141 cm, which inches show rounded. */
    @Test
    fun untouchedFieldsKeepWhatIsStored() {
        val (project, fabric) = runBlocking {
            val fabric = c.fabrics.create(NewFabric("Linen", amountCm = 270.0, widthCm = 141))
            val project = c.projects.create("Dress")
            c.projects.addFabric(project, fabric)
            c.projects.setFabricUsed(c.projects.observeFabrics(project).first().single().linkId, 120.0)
            c.projects.setStatus(project, ProjectStatus.DONE)
            project to fabric
        }
        fun stored() = runBlocking { c.fabrics.observe(fabric).first()!!.let { listOf(it.fabric.amountCm, it.remainingCm, it.fabric.widthCm) } + c.projects.observeFabrics(project).first().single().usedCm }
        val before = stored()
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("1.64 yd left")
        compose.onNodeWithText("Linen").performClick()
        waitForTag("edit-amount")
        tap("edit-amount")
        compose.onNodeWithTag("field-amount").assertTextContains("1.64")
        save()
        compose.onNodeWithText("56 in").performScrollTo().performClick()
        compose.onNodeWithTag("field-width").assertTextContains("56")
        save()
        compose.waitForIdle()
        assertEquals(before, stored())
        units(LengthUnits.METRIC)
        waitFor("1.5 m left")
        waitFor("141 cm")
        units(LengthUnits.INCHES)
        waitFor("1.64 yd left")
        assertEquals(before, stored())
    }

    /** SPEC 4.2: one value corrected leaves the others as stored, also one over the limit in inches (300 cm is 118 1/8 in). */
    @Test
    fun correctingOneMeasurementKeepsTheOthers() {
        val id = runBlocking { c.persons.create("Lena").also { c.persons.addMeasurements(it, mapOf("waist" to 74.25, "hips" to 300.0, "bust" to 92.0), c.time.today()) } }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PEOPLE")
        waitFor("Lena")
        compose.onNodeWithText("Lena").performClick()
        waitFor("118 1/8 in")
        tap("edit-measurements")
        compose.onNodeWithTag("measure-waist").assertTextContains("29 1/4")
        tap("measure-bust")
        compose.onNodeWithTag("measure-bust").performTextReplacement("36")
        tap("fraction-1/2")
        save()
        fun values() = runBlocking { c.persons.observeMeasurements(id).first().single().valuesCm }
        val expected = mapOf("waist" to 74.25, "hips" to 300.0, "bust" to 92.71)
        runCatching { compose.waitUntil(5_000) { values() == expected } }
        assertEquals(expected, values())
    }

    /** SPEC 11: the tools start, calculate and answer in inches. */
    @Test
    fun theToolsAreInInches() {
        fun open(tool: String, tag: String) { waitForTag("tool-$tool"); compose.onNodeWithTag("tool-$tool").performClick(); waitForTag(tag) }
        compose.onNodeWithTag("tools").performClick()
        open("BAND", "bandNeckline")
        compose.onNodeWithTag("bandSeam").performScrollTo().assertTextContains("3/8")
        tap("bandNeckline")
        compose.onNodeWithTag("bandNeckline").performTextInput("16")
        tap("fraction-1/2")
        compose.onNodeWithTag("bandResult").assertTextEquals("Cut length: 13 1/8 in")
        compose.onNodeWithText("16 1/2 in × 75 % + 2 × 3/8 in").assertExists()
        // Next and a keyboard's Tab go past the chips, which vanish with the focus.
        compose.onNodeWithTag("bandNeckline").performImeAction()
        compose.onNodeWithTag("bandPercent").assertIsFocused()
        tap("bandNeckline")
        compose.onNodeWithTag("bandNeckline").performKeyInput { pressKey(Key.Tab) }
        compose.onNodeWithTag("bandPercent").assertIsFocused()
        compose.onNodeWithContentDescription("Back").performClick()
        open("BUTTONS", "buttonsDistance")
        compose.onNodeWithTag("buttonsDistance").performScrollTo().performTextInput("19")
        compose.onNodeWithTag("buttonsCount").performScrollTo().performTextInput("6")
        compose.onNodeWithTag("buttonsResult").assertTextEquals("Middle to middle: 3 13/16 in")
    }
}
