package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.ui.projects.BackupReminderSnoozeMillis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 8.2: the "Back up automatically?" card on home. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class BackupReminderTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    // The app's DataStore outlives a test in Robolectric's process, so each test starts from a known state.
    @Before @After fun resetSettings() = runBlocking {
        c.settings.setAutoBackupFolder(null)
        c.settings.setBackupReminderOff(false)
        c.settings.snoozeBackupReminder(0)
    }

    private fun projects(n: Int) = runBlocking { repeat(n) { c.projects.create("Project $it") } }
    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun cardShown() = compose.onAllNodes(hasTestTag("backupReminder")).fetchSemanticsNodes().isNotEmpty()
    private fun waitForCard(shown: Boolean) = compose.waitUntil(5_000) { cardShown() == shown }

    @Test
    fun showsFromTheThirdProjectUntilAFolderIsChosen() {
        projects(2)
        waitFor("Project 1")
        assertTrue(!cardShown())
        projects(1)
        waitForCard(true)
        // Not while searching.
        compose.onNodeWithTag("search").assertDoesNotExist()
        compose.onNode(hasContentDescription("Search")).performClick()
        waitForCard(false)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForCard(true)
        runBlocking { c.settings.setAutoBackupFolder("content://folder") }
        waitForCard(false)
    }

    @Test
    fun notNowHidesItFor30Days() {
        projects(3)
        waitForCard(true)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("backupReminderLater").performClick()
        waitForCard(false)
        val until = runBlocking { c.settings.backupReminderSnoozedUntil.first() }
        assertTrue(until >= before + BackupReminderSnoozeMillis && until <= System.currentTimeMillis() + BackupReminderSnoozeMillis)
        // Once the 30 days are over it comes back.
        runBlocking { c.settings.snoozeBackupReminder(0) }
        waitForCard(true)
    }

    @Test
    fun dontAskAgainHidesItForGood() {
        projects(3)
        waitForCard(true)
        compose.onNodeWithTag("backupReminderNever").assertIsDisplayed().performClick()
        waitForCard(false)
        assertTrue(runBlocking { c.settings.backupReminderOff.first() })
    }
}
