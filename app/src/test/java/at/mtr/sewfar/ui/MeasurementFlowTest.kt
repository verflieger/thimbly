package at.mtr.sewfar.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 4.2: correcting, adding and deleting measurements on the person's page, and the date in "New person". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class MeasurementFlowTest {
    @get:Rule(order = 0) val atNoon = AtNoon()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private val container get() = (compose.activity.application as SewFarApp).container
    private val persons get() = container.persons
    private val today get() = LocalDate.now()
    private val yesterday get() = today.minusDays(1)
    private val may = LocalDate.of(2026, 5, 15)

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForTag(tag: String, count: Int = 1) =
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size == count }
    private fun date(d: LocalDate) = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.ENGLISH).format(d)
    private fun sets(person: String) = runBlocking { persons.observeMeasurements(person).first() }
    private fun waitForSets(person: String, expected: List<Pair<LocalDate, Double?>>) {
        fun now() = sets(person).map { it.measuredOn to it.valuesCm["waist"] }
        runCatching { compose.waitUntil(5_000) { now() == expected } }
        assertEquals(expected, now())
    }

    /** Runs [act] and waits for all it started in the app scope, where a wrong new set would be written. */
    private fun withItsWrites(act: () -> Unit) {
        val jobs = container.appScope.coroutineContext.job.children
        val before = jobs.toSet()
        act()
        compose.waitForIdle()
        compose.waitUntil(5_000) { jobs.all { it in before } }
    }

    /** Lena with these waists, each from another day, her page open. */
    private fun lena(vararg waists: Pair<LocalDate, Double?>): String {
        val id = runBlocking {
            persons.create("Lena").also { id ->
                for ((on, waist) in waists) persons.addMeasurements(id, waist?.let { mapOf("waist" to it) }.orEmpty(), on)
            }
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PEOPLE")
        waitFor("Lena")
        compose.onNodeWithText("Lena").performClick()
        waitForTag("edit-measurements")
        return id
    }
    private fun pick(day: LocalDate) {
        compose.onNodeWithTag("measuredOn").performScrollTo().performClick()
        compose.onNode(dayNode(day)).performSemanticsAction(SemanticsActions.OnClick) // the small test screen covers the first weeks
        compose.onNodeWithText("OK").performClick()
    }
    private fun dayNode(day: LocalDate) = hasText(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH).format(day), substring = true)

    @Test
    fun aTapCorrectsTheNewestSetAndUnchangedStoresNothing() {
        val id = lena(yesterday to 74.25)
        val set = sets(id).single().id
        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithText("Correct measurements").assertExists()
        compose.onNodeWithTag("measure-waist").assertTextContains("74.25") // exact, not rounded
        withItsWrites { compose.onNodeWithTag("dialogSave").performClick() }
        waitForSets(id, listOf(yesterday to 74.25))

        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithTag("measure-waist").performTextClearance()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save: at least one measurement").assertExists() // the trash icon deletes
        compose.onNodeWithTag("measure-waist").performTextInput("75,5")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForSets(id, listOf(yesterday to 75.5))
        assertEquals(set, sets(id).single().id)
        compose.onAllNodesWithTag("earlierMeasurements").assertCountEquals(0)
        compose.onNodeWithText("Earlier measurements", substring = true).assertDoesNotExist()
    }

    @Test
    fun measureAgainAddsASetAndBackWithoutAChangeDoesNot() {
        val id = lena(yesterday to 74.25)
        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        compose.onNodeWithText("Correct measurements").assertDoesNotExist()
        compose.onAllNodesWithTag("delete").assertCountEquals(1) // the page's; the form for new ones has none
        compose.onNodeWithTag("measure-waist").assertTextContains("74.25")
        compose.onNodeWithTag("measure-hips").performTextInput("9")
        compose.onNodeWithTag("measure-hips").performTextClearance() // typed and removed: no change
        compose.waitForIdle()
        withItsWrites { Espresso.pressBack() }
        waitForTag("measure-waist", 0)
        waitForSets(id, listOf(yesterday to 74.25))

        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        compose.onNodeWithTag("dialogSave").performClick() // measured again, nothing changed
        waitForSets(id, listOf(today to 74.25, yesterday to 74.25))
        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performTextReplacement("76")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForSets(id, listOf(today to 76.0, today to 74.25, yesterday to 74.25)) // two on one day
        waitFor("Earlier measurements (2)")
    }

    @Test
    fun anEarlierSetIsCorrectedAndRedatedAndTheFormSurvivesRotation() {
        val id = lena(may to 12.0, yesterday to 57.0)
        compose.onAllNodesWithTag("earlierMeasurements").assertCountEquals(0) // starts collapsed
        compose.onNodeWithText("Earlier measurements (1)").performScrollTo().performClick()
        compose.onNodeWithText(date(may)).performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performTextReplacement("54,5")
        pick(may.withDayOfMonth(10))
        compose.activityRule.scenario.recreate()
        waitForTag("measuredOn")
        compose.onNodeWithText("Correct measurements").assertExists()
        compose.onNodeWithText(date(may.withDayOfMonth(10))).assertExists()
        compose.onNodeWithTag("measure-waist").assertTextContains("54,5")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForSets(id, listOf(yesterday to 57.0, may.withDayOfMonth(10) to 54.5))
    }

    @Test
    fun measureAgainSurvivesRotationAndStaysAnAddition() {
        val id = lena(yesterday to 57.0)
        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performTextReplacement("58")
        compose.activityRule.scenario.recreate()
        waitForTag("measuredOn")
        compose.onNodeWithTag("measure-waist").assertTextContains("58")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForSets(id, listOf(today to 58.0, yesterday to 57.0))
    }

    @Test
    fun measureAgainLeftOpenPastMidnightIsStillUnchanged() {
        val zone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("GMT-12:00"))
            val id = lena(may to 57.0)
            compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
            waitForTag("measuredOn") // open before the day changes
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+14:00")) // 26 hours apart: always another day
            compose.activityRule.scenario.recreate()
            waitForTag("measuredOn")
            compose.waitForIdle()
            withItsWrites { Espresso.pressBack() }
            waitForTag("measuredOn", 0)
            waitForSets(id, listOf(may to 57.0))
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun aDoubleTapOnSaveAddsOneSet() {
        val id = lena(may to 57.0)
        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        val save = compose.onNodeWithTag("dialogSave").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        withItsWrites { compose.runOnUiThread { save(); save() } } // both before the next frame
        waitForTag("measuredOn", 0)
        waitForSets(id, listOf(today to 57.0, may to 57.0))
    }

    @Test
    fun noDayAfterTodayCanBePicked() {
        lena(yesterday to 57.0)
        compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
        compose.onNodeWithTag("measuredOn").performClick()
        compose.onNode(dayNode(today)).assertIsEnabled()
        // On the last day of a month tomorrow isn't on this page of the calendar.
        if (today.plusDays(1).month == today.month) compose.onNode(dayNode(today.plusDays(1))).assertIsNotEnabled()
    }

    @Test
    fun deletingAsksWithTheDateAndUndoBringsItBack() {
        val id = lena(may to 55.0, yesterday to 57.0)
        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onTopDialog("delete").performClick()
        compose.onNodeWithText("Delete “${date(yesterday)}”?").assertExists()
        compose.onNodeWithTag("confirmDelete").performClick()
        waitFor("Measurements deleted")
        waitForSets(id, listOf(may to 55.0))
        compose.onNodeWithTag("measuredOn").assertDoesNotExist() // the form is closed
        waitFor("55 cm")
        compose.onNodeWithText("Undo").performClick()
        waitForSets(id, listOf(yesterday to 57.0, may to 55.0))
        compose.onNodeWithTag("measuredOn").assertDoesNotExist()
    }

    @Test
    fun aSetWithoutValuesOpensAndCanBeDeleted() {
        val id = lena(may to 55.0, yesterday to null)
        waitFor("Measured on ${date(yesterday)}")
        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save: at least one measurement").assertExists()
        compose.waitForIdle()
        Espresso.pressBack() // unchanged: closes
        waitForTag("measuredOn", 0)
        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onTopDialog("delete").performClick()
        compose.onNodeWithTag("confirmDelete").performClick()
        waitForSets(id, listOf(may to 55.0))
    }

    @Test
    fun withoutMeasurementsATapOpensTheEmptyFormForNewOnes() {
        val id = lena()
        waitFor("Not measured yet")
        compose.onAllNodesWithTag("measureAgain").assertCountEquals(0)
        compose.onNodeWithTag("edit-measurements").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save: at least one measurement").assertExists()
        compose.onNodeWithTag("measure-waist").performTextInput("57")
        compose.onNodeWithTag("dialogSave").performClick()
        waitForSets(id, listOf(today to 57.0))
    }

    @Test
    fun newPersonKeepsTheDateAndTheValuesAsADraft() {
        val first = today.withDayOfMonth(1)
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PEOPLE")
        waitForTag("add")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Mia")
        compose.onNodeWithTag("add-measurements").performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performTextInput("50")
        pick(first)
        compose.onTopDialog("dialogSave").performClick()
        waitFor("Measured on ${date(first)}")
        compose.activityRule.scenario.recreate()
        waitFor("Measured on ${date(first)}")
        compose.onNodeWithTag("edit-measurements").performScrollTo().performClick()
        compose.onNodeWithTag("measure-waist").performTextClearance() // the draft may be emptied again
        compose.onNodeWithTag("measure-waist").performTextInput("51")
        compose.onTopDialog("dialogSave").performClick()
        waitForTag("measuredOn", 0)
        compose.onNodeWithTag("dialogSave").performClick()
        waitForTag("measureAgain")
        val mia = runBlocking { persons.observeAll().first().single { it.name == "Mia" }.id }
        waitForSets(mia, listOf(first to 51.0))
    }
}
