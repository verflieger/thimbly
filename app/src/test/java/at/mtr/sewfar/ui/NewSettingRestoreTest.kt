package at.mtr.sewfar.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.Messages
import at.mtr.sewfar.ui.library.MachineScreen
import at.mtr.sewfar.ui.library.MachineViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 2: "New setting" on a machine's page keeps its text when Android closes the app, which also drops the ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class NewSettingRestoreTest {
    @get:Rule val compose = createComposeRule()

    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theOpenFormIsRestored() {
        val container = ApplicationProvider.getApplicationContext<SewFarApp>().container
        val id = runBlocking { container.machines.create("Juki", MachineType.COVERSTITCH) }
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalMessages provides Messages(SnackbarHostState(), container.appScope, "Undo", {})) {
                MachineScreen(remember { MachineViewModel(container, id) }, onBack = {}, onOpenSetup = {})
            }
        }
        waitForTag("newSetup")
        compose.onNodeWithTag("newSetup").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Hem")
        compose.onNodeWithTag("field-looper_tension_lever").performScrollTo().performTextInput("TIGHT")
        restoration.emulateSavedInstanceStateRestore()
        waitForTag("dialogText")
        compose.onNodeWithTag("dialogText").assertTextContains("Hem")
        compose.onNodeWithTag("field-looper_tension_lever").assertTextContains("TIGHT")
    }
}
