package at.mtr.sewfar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import at.mtr.sewfar.ui.common.AddButtonRoom
import at.mtr.sewfar.ui.common.SearchScaffold
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The last hits of a search can be scrolled above the keyboard; at mdpi, so 1 px = 1 dp. */
@RunWith(RobolectricTestRunner::class)
class SearchScaffoldTest {
    @get:Rule val compose = createComposeRule()

    /** How far above the screen's edge a list's last row ends. */
    private fun lastRowAbove(keyboard: Int): Dp {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
            .build()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                Box(Modifier.fillMaxSize().testTag("screen")) {
                    SearchScaffold(topBar = {}, floatingActionButton = {}) { padding ->
                        Box(Modifier.padding(padding).padding(bottom = AddButtonRoom).fillMaxSize().testTag("rows"))
                    }
                }
            }
        }
        return compose.onNodeWithTag("screen").getUnclippedBoundsInRoot().bottom - compose.onNodeWithTag("rows").getUnclippedBoundsInRoot().bottom
    }

    @Test
    fun withoutTheKeyboardItLeavesRoomForAddAboveTheNavigationBar() = assertEquals(48.dp + AddButtonRoom, lastRowAbove(keyboard = 0))

    @Test
    fun theListEndsRightAboveTheKeyboard() = assertEquals(300.dp, lastRowAbove(keyboard = 300))
}
