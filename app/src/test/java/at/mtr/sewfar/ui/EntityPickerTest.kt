package at.mtr.sewfar.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import at.mtr.sewfar.ui.common.EntityPicker
import at.mtr.sewfar.ui.common.PickerItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 2, 3.2: linked records aren't listed, their names offer no duplicate, and the empty text fits the case. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class EntityPickerTest {
    @get:Rule val compose = createComposeRule()

    private fun picker(items: List<PickerItem>, linked: Set<String>) = compose.setContent {
        EntityPicker("Pattern", items, onPick = {}, onCreate = {}, onDismiss = {}, linked = linked, emptyText = "No patterns yet")
    }

    @Test
    fun linkedItemIsHiddenAndItsNameTaken() {
        picker(listOf(PickerItem("a", "Raglan"), PickerItem("b", "Dress")), linked = setOf("a"))
        compose.onNodeWithTag("pick-a").assertDoesNotExist()
        compose.onNodeWithTag("pick-b").assertExists()
        compose.onNodeWithTag("pickerSearch").performTextInput("Ragla")
        compose.onNodeWithText("Create “Ragla”").assertExists()
        compose.onNodeWithTag("pickerSearch").performTextInput("n")
        compose.onNodeWithText("Create", substring = true).assertDoesNotExist()
    }

    @Test
    fun everythingLinkedShowsTheGeneralText() {
        picker(listOf(PickerItem("a", "Raglan")), linked = setOf("a"))
        compose.onNodeWithText("No patterns yet").assertDoesNotExist()
        compose.onNodeWithText("None yet – type a name above.").assertExists()
    }

    @Test
    fun noneAtAllShowsTheOwnText() {
        picker(emptyList(), linked = emptySet())
        compose.onNodeWithText("No patterns yet").assertExists()
    }
}
