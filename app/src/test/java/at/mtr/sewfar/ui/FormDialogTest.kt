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
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.DateField
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.LabeledTextField
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** SPEC 2: a field's dialog opens on top of its form, which keeps values and scroll position and opens no keyboard after. */
@RunWith(RobolectricTestRunner::class)
class FormDialogTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun Form() {
        var first by rememberSaveable { mutableStateOf("") }
        var second by rememberSaveable { mutableStateOf("") }
        var link by rememberSaveable { mutableStateOf("") }
        var date by rememberSaveable { mutableStateOf(LocalDate.of(2026, 12, 1)) }
        FormDialog("Form", canSave = true, onSave = {}, onDismiss = {}, fullScreen = true) {
            LabeledTextField(first, { first = it }, "First", fieldModifier = Modifier.testTag("first"), autoFocus = true)
            Spacer(Modifier.height(1000.dp))
            LabeledTextField(second, { second = it }, "Second", fieldModifier = Modifier.testTag("second"))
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
}
