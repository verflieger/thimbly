package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import at.mtr.sewfar.ui.common.EntityPicker
import at.mtr.sewfar.ui.common.PickerItem
import org.junit.Assert.assertTrue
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
        compose.onNodeWithText("Nothing found.").assertDoesNotExist()
        compose.onNodeWithTag("pickerSearch").performTextInput("n")
        compose.onNodeWithText("Create", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Nothing found.").assertExists()
    }

    private fun top(id: String) = compose.onNodeWithTag("pick-$id").getUnclippedBoundsInRoot().top

    /** SPEC 2, 4.4: hits where the typed word begins a word come first, and the list starts at the top to show them. */
    @Test
    fun wordBeginningsComeFirst() {
        picker((1..30).map { PickerItem("$it", "Fabric $it", keywords = listOf("Baumwolle")) } + PickerItem("wool", "Scarf", keywords = listOf("Wolle")), linked = emptySet())
        compose.onNodeWithTag("pickerSearch").performTextInput("wol")
        compose.onNodeWithTag("pick-wool").assertIsDisplayed()
        assertTrue(top("wool") < top("1"))
        assertTrue(top("1") < top("2"))
    }

    /** SPEC 3.2: ticked labels stay above the line, also while searching. */
    @Test
    fun tickedLabelsStayOnTop() {
        compose.setContent { EntityPicker("Labels", listOf("Baumwolle", "Wolle").map { PickerItem(it, it) }, onPick = {}, onCreate = {}, onDismiss = {}, selected = setOf("Baumwolle")) }
        compose.onNodeWithTag("pickerSearch").performTextInput("wol")
        assertTrue(top("Baumwolle") < top("Wolle"))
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
