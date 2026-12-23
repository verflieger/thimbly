package at.mtr.sewfar.ui

import androidx.test.espresso.Espresso
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 3.3: time entries can be corrected, and a long-running timer asks whether its time is right. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class TimeFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun setDuration(text: String) {
        compose.onNodeWithTag("duration").performTextClearance()
        compose.onNodeWithTag("duration").performTextInput(text)
        compose.onNodeWithTag("dialogSave").performClick()
    }

    @Test
    fun entryIsCorrectedByTapAndALongTimerAsks() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Shirt")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("addTime")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithTag("addTime").performClick()
        // Rotating while the date picker is open keeps the picker; Cancel returns to the time dialog.
        compose.onNodeWithTag("timeDate").performClick()
        compose.activityRule.scenario.recreate()
        waitFor("Select date")
        compose.assertNoDayAfterToday()
        compose.onAllNodesWithText("Cancel").onLast().performClick()
        setDuration("1:30")
        waitFor("1 h 30 min")

        // Tap the entry: the dialog opens with its duration, saving replaces it.
        compose.onNodeWithText("Show entries (1)").performScrollTo().performClick()
        val projects = (compose.activity.application as SewFarApp).container.projects
        val projectId = runBlocking { projects.observeAll().first().single().id }
        val entry = runBlocking { projects.observeTime(projectId).first().single() }
        compose.onNodeWithTag("timeEntry-${entry.id}").performScrollTo().performClick()
        compose.onNodeWithTag("duration").assertTextContains("1:30")
        compose.onNodeWithTag("duration").performTextClearance()
        compose.onNodeWithTag("duration").performTextInput("45")
        compose.onNodeWithTag("duration").performImeAction() // SPEC 3.3: Done saves, the day is in view
        waitFor("45 min")
        // SPEC 3.3: back saves a correction, like every edit dialog (SPEC 2).
        compose.onNodeWithTag("timeEntry-${entry.id}").performScrollTo().performClick()
        compose.onNodeWithTag("duration").performTextClearance()
        compose.onNodeWithTag("duration").performTextInput("40")
        compose.waitForIdle()
        Espresso.pressBack()
        waitFor("40 min")

        // A timer stopped after a long run (here: stored directly) asks on whatever screen is open.
        val settings = (compose.activity.application as SewFarApp).container.settings
        runBlocking { settings.addPendingLongStops(listOf(entry.id)) }
        waitFor("Shirt – really 40 min?")
        // Rotating the phone (activity recreated) keeps the question.
        compose.activityRule.scenario.recreate()
        waitFor("Shirt – really 40 min?")
        setDuration("0:30")
        waitFor("30 min")
        compose.waitUntil(5_000) { runBlocking { settings.pendingLongStops.first().isEmpty() } } // answered: not asked again
    }

    /** SPEC 3.3: a long stop from the notification is stored, then asked about once the app is open. */
    @Test
    fun aLongStopFromTheNotificationIsAskedInTheApp() {
        val container = (compose.activity.application as SewFarApp).container
        runBlocking {
            val id = container.projects.create("Coat")
            container.projects.addTime(id, java.time.LocalDate.now(), 300)
            // An entry that is running again (restored from a backup) is skipped, not asked about.
            val running = container.projects.create("Running").also { container.projects.startTimer(it) }
            container.settings.addPendingLongStops(listOf(container.projects.observeTime(running).first().single().id))
            container.settings.addPendingLongStops(listOf(container.projects.observeTime(id).first().single().id))
        }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Coat – really 5 h", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        // Stored until answered, so it is asked again if Android closes Thimbly while the question shows.
        runBlocking { assertEquals(2, container.settings.pendingLongStops.first().size) }
        compose.onNodeWithText("Cancel").performClick()
        compose.waitUntil(5_000) { runBlocking { container.settings.pendingLongStops.first().size == 1 } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Coat – really 5 h", substring = true)).fetchSemanticsNodes().isEmpty() }
    }
}
