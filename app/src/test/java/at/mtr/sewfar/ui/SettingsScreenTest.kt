package at.mtr.sewfar.ui

import android.annotation.SuppressLint
import android.net.Uri
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.impl.WorkManagerImpl
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.SettingsRepository
import at.mtr.sewfar.data.backup.AutoBackup
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.settings.SettingsScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 9. */
@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val container = ApplicationProvider.getApplicationContext<SewFarApp>().container

    // The app's DataStore outlives a test in Robolectric's process.
    @After fun tearDown() = runBlocking { container.settings.setTrackTime(true) }

    @Test
    fun aSwitchTappedJustBeforeLeavingIsSaved() {
        runBlocking { container.settings.setTrackTime(true) }
        // Another write is still running, so the switch's own is not done when the screen goes.
        @Suppress("UNCHECKED_CAST")
        val store = SettingsRepository::class.java.getDeclaredField("store").apply { isAccessible = true }.get(container.settings) as DataStore<Preferences>
        val writing = CompletableDeferred<Unit>()
        val left = CompletableDeferred<Unit>()
        container.appScope.launch { store.edit { writing.complete(Unit); left.await() } }
        runBlocking { writing.await() }

        var open by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalMessages provides container.messages) {
                if (open) SettingsScreen(container, onBack = {})
            }
        }
        compose.onNodeWithTag("trackTime").performScrollTo().performClick()
        open = false
        compose.onNodeWithTag("trackTime").assertDoesNotExist()
        left.complete(Unit)

        assertEquals(false, runBlocking { withTimeoutOrNull(3_000) { container.settings.trackTime.first { !it } } })
    }

    /** SPEC 8.2: the automatic backup's error names a full storage, with the same words as the other backup jobs. */
    @Test
    @Config(qualifiers = "en")
    fun anAutomaticBackupThatFailedOnAFullStorageSaysSo() {
        runBlocking { container.settings.recordAutoBackup(success = false, error = AutoBackup.ERROR_STORAGE_FULL, at = 0) }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalMessages provides container.messages) {
                    SettingsScreen(container, onBack = {})
                }
            }
            val text = "Last attempt failed: Not enough storage space. Free some up and try again."
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            runBlocking { container.settings.recordAutoBackup(success = true, error = null, at = 0) }
        }
    }

    /** SPEC 8.2: the weekly schedule goes on, so without this the new folder could stay empty for a week. */
    @SuppressLint("RestrictedApi")
    @Test
    fun choosingTheBackupFolderAgainBacksUpAtOnce() {
        val work = WorkManagerImpl(ApplicationProvider.getApplicationContext(), Configuration.Builder().setExecutor { }.build()) // stores jobs, runs none
        WorkManagerImpl.setDelegate(work)
        val folder = Uri.parse("content://folder/tree/1")
        fun jobs() = work.getWorkInfosForUniqueWork("auto-backup-now").get().size
        try {
            runBlocking {
                assertTrue(container.useAutoBackupFolder(folder))
                assertEquals("the weekly job itself starts at once", 0, jobs())
                assertTrue(container.useAutoBackupFolder(folder))
                assertEquals(1, jobs())
            }
        } finally {
            WorkManagerImpl.setDelegate(null)
            work.closeDatabase()
            runBlocking { container.settings.setAutoBackupFolder(null) }
        }
    }

    /** SPEC 8.2: on a full storage WorkManager can't even store the job. */
    @SuppressLint("RestrictedApi")
    @Test
    @Config(qualifiers = "en")
    fun backUpNowSaysSoWhenItsJobCannotBeStored() {
        val work = WorkManagerImpl(ApplicationProvider.getApplicationContext(), Configuration.Builder().build())
        // A new row needs more pages than the database may get.
        work.workDatabase.openHelper.writableDatabase.apply {
            execSQL("CREATE TABLE filler (x)")
            execSQL("CREATE TRIGGER full BEFORE INSERT ON workspec BEGIN INSERT INTO filler VALUES (zeroblob(1000000)); END")
            // In a transaction, so the limit is set on the connection that writes.
            beginTransaction()
            query("PRAGMA max_page_count = 1").use { it.moveToFirst() }
            endTransaction()
        }
        WorkManagerImpl.setDelegate(work)
        runBlocking { container.settings.setAutoBackupFolder("content://folder") }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalMessages provides container.messages) {
                    SettingsScreen(container, onBack = {})
                    SnackbarHost(container.messages.host)
                }
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Back up now").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Back up now").performScrollTo().performClick()
            val text = "Not enough storage space. Free some up and try again."
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            WorkManagerImpl.setDelegate(null)
            work.closeDatabase()
            runBlocking { container.settings.setAutoBackupFolder(null) }
        }
    }
}
