package at.mtr.sewfar.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.SettingsRepository
import at.mtr.sewfar.data.backup.AutoBackup
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.Messages
import at.mtr.sewfar.ui.settings.SettingsScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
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
            CompositionLocalProvider(LocalMessages provides Messages(SnackbarHostState(), container.appScope, "Undo", {})) {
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
                CompositionLocalProvider(LocalMessages provides Messages(SnackbarHostState(), container.appScope, "Undo", {})) {
                    SettingsScreen(container, onBack = {})
                }
            }
            val text = "Last attempt failed: Not enough storage space. Free some up and try again."
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            runBlocking { container.settings.recordAutoBackup(success = true, error = null, at = 0) }
        }
    }
}
