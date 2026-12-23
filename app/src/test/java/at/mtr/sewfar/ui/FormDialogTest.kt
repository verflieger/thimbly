package at.mtr.sewfar.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import at.mtr.sewfar.R
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.DateField
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.FormChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.FormField
import at.mtr.sewfar.ui.common.rememberField
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** SPEC 2: what every form does by itself, on a small one; and a field's dialog on top of its form. */
@RunWith(RobolectricTestRunner::class)
class FormDialogTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun Form() {
        val first = rememberField("")
        val second = rememberField("")
        var link by rememberSaveable { mutableStateOf("") }
        var date by rememberSaveable { mutableStateOf(LocalDate.of(2026, 12, 1)) }
        FormDialog("Form", listOf(first, second), onSave = {}, onDismiss = {}, fullScreen = true) {
            FormField(first, "First", "first", autoFocus = true)
            Spacer(Modifier.height(1000.dp))
            FormField(second, "Second", "second")
            DateField("Day", date, "day") { date = it }
            val adds = mutableListOf<@Composable () -> Unit>()
            EditableText("Link", link, "link", adds, singleLine = true) { link = it }
            AddDetails(adds)
        }
    }

    @Test
    fun `a field's dialog returns to the form as it was, without focus`() {
        compose.setContent { Form() }
        compose.onNodeWithTag("first").assertIsFocused()
        compose.onNodeWithTag("second").performScrollTo().performClick().performTextInput("typed")
        compose.onNodeWithTag("day").performScrollTo().performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("day").assertIsDisplayed()
        compose.onNodeWithTag("first").assertIsNotFocused()
        compose.onNodeWithTag("second").assertIsNotFocused().assertTextContains("typed")

        // The same from an add chip, and from the row it becomes once filled.
        compose.onNodeWithTag("first").performScrollTo().performClick().assertIsFocused()
        compose.onNodeWithTag("add-link").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("example.org")
        compose.onNodeWithTag("dialogText").assertTextContains("example.org")
        compose.onNodeWithTag("first").assertIsNotFocused()
        compose.onAllNodesWithTag("dialogSave").onLast().performClick()
        compose.onNodeWithTag("first").performScrollTo().performClick().assertIsFocused()
        compose.onNodeWithTag("edit-link").performScrollTo().performClick()
        compose.onAllNodesWithText("Cancel").onLast().performClick()
        compose.onNodeWithTag("edit-link").assertIsDisplayed()
        compose.onNodeWithTag("first").assertIsNotFocused()
    }

    private enum class Size { S, M }

    private var saves = 0
    private var dismissed = 0
    private val restoration = StateRestorationTester(compose)

    /** A required name, a number that may stay empty and, far below, a required choice and a last text. */
    private fun rules(backSaves: Boolean = false, name: String = "", choice: Size? = null, waiting: Boolean = false) = restoration.setContent {
        val nameField = rememberField(name, required = true)
        val number = rememberField("", wrong = { "1 to 9" }, read = { it.toIntOrNull()?.takeIf { n -> n in 1..9 } })
        val size = rememberField(choice, required = true)
        val last = rememberField("")
        FormDialog(
            "Form", listOf(nameField, number, size, last), onSave = { saves++ }, onDismiss = { dismissed++ },
            backSaves = backSaves, waiting = waiting, fullScreen = true,
        ) {
            FormField(nameField, "Name", "name", autoFocus = true)
            FormField(number, "Number", "number")
            Spacer(Modifier.height(1000.dp))
            FormChoice(size) { ChipChoice("Size", Size.entries, size.value, { R.string.unit_m }, "size") { size.value = it } }
            FormField(last, "Last", "last")
        }
    }

    private val needed get() = compose.onNodeWithText("Needed to save")
    private fun save() = compose.onNodeWithTag("dialogSave").performClick()

    @Test
    fun `Save shows the first field that is missing or wrong and says why`() {
        rules()
        needed.assertDoesNotExist()
        compose.onNodeWithTag("last").performScrollTo().performClick()
        save()
        needed.assertIsDisplayed()
        compose.onNodeWithTag("name").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithTag("name").performTextInput("Hem")
        needed.assertDoesNotExist()

        compose.onNodeWithTag("number").performTextInput("12")
        compose.onNodeWithText("1 to 9").assertIsDisplayed() // at once, without Save
        compose.onNodeWithTag("last").performScrollTo().performClick()
        save()
        compose.onNodeWithTag("number").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithTag("number").performTextClearance() // may be empty
        compose.onNodeWithText("1 to 9").assertDoesNotExist()

        save() // the choice, below the screen's edge
        needed.assertIsDisplayed()
        compose.onNodeWithTag("size-M").assertIsDisplayed()
        compose.onNodeWithTag("number").assertIsNotFocused()
        restoration.emulateSavedInstanceStateRestore()
        needed.assertExists()
        assertEquals(0, saves)
        compose.onNodeWithTag("size-M").performScrollTo().performClick()
        needed.assertDoesNotExist()
        save()
        assertEquals(1, saves)
    }

    @Test
    fun `a form saves once, however often it is asked`() {
        rules(name = "Hem", choice = Size.S)
        compose.onNodeWithTag("last").performScrollTo().performClick()
        repeat(2) { save() }
        compose.onNodeWithTag("last").performImeAction()
        compose.onNodeWithTag("dialogCancel").performClick() // too late to discard
        assertEquals(1 to 0, saves to dismissed)
    }

    @Test
    fun `Next goes from text to text and Done on the last one saves`() {
        rules(name = "Hem", choice = Size.S)
        compose.onNodeWithTag("name").performImeAction()
        compose.onNodeWithTag("number").assertIsFocused().performImeAction()
        compose.onNodeWithTag("last").assertIsFocused()
        assertEquals(0, saves)
        compose.onNodeWithTag("last").performImeAction()
        assertEquals(1, saves)
    }

    @Test
    fun `back saves what was changed, stays while it can't and closes an unchanged form`() {
        rules(backSaves = true, choice = Size.S) // the name is missing, but nothing was changed
        Espresso.pressBack()
        assertEquals(0 to 1, saves to dismissed)
        compose.onNodeWithTag("number").performTextInput("3")
        Espresso.pressBack()
        needed.assertIsDisplayed()
        compose.onNodeWithTag("dialogCancel").performClick() // discards all the same
        assertEquals(0 to 2, saves to dismissed)
        compose.onNodeWithTag("name").performTextInput("Hem")
        Espresso.pressBack()
        assertEquals(1 to 2, saves to dismissed)
    }

    @Test
    fun `back in a new record's form discards`() {
        rules(name = "Hem", choice = Size.S)
        compose.onNodeWithTag("number").performTextInput("3")
        Espresso.pressBack()
        assertEquals(0 to 1, saves to dismissed)
    }

    @Test
    fun `nothing is saved while Save waits`() {
        rules(name = "Hem", choice = Size.S, waiting = true)
        compose.onNodeWithTag("dialogSave").assertIsNotEnabled()
        compose.onNodeWithTag("last").performScrollTo().performClick().performImeAction()
        assertEquals(0, saves)
    }

    @Test
    fun `Done in a full-screen form does not save while a date or choice comes after`() {
        compose.setContent {
            val text = rememberField("Hem")
            val date = rememberField(LocalDate.of(2026, 12, 1))
            FormDialog("Form", listOf(text, date), onSave = { saves++ }, onDismiss = {}, fullScreen = true) {
                FormField(text, "Text", "text", autoFocus = true)
                DateField("Day", date.value, "day") { date.value = it }
            }
        }
        compose.onNodeWithTag("text").assertIsFocused().performImeAction()
        assertEquals(0, saves)
        save()
        assertEquals(1, saves)
    }

    @Test
    fun `only a space typed is no change`() {
        rules(backSaves = true, choice = Size.S)
        compose.onNodeWithTag("number").performTextInput(" ")
        Espresso.pressBack()
        assertEquals(0 to 1, saves to dismissed)
    }
}
