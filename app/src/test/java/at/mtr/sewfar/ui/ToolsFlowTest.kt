package at.mtr.sewfar.ui

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.ui.tools.Tool
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 11: the tools update while typing and show "–" for a missing or wrong value. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ToolsFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun open(tool: Tool, tag: String) {
        compose.onNodeWithTag("tools").performClick()
        waitFor("tool-$tool")
        compose.onNodeWithTag("tool-$tool").performClick()
        waitFor(tag)
    }

    private fun waitFor(tag: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    /** SPEC 11: list, tool, back; a typed value is not kept. */
    @Test
    fun backReturnsToTheList() {
        open(Tool.BUTTONS, "buttonsDistance")
        compose.onNodeWithText("Button spacing").assertExists()
        compose.onNodeWithTag("buttonsDistance").performTextInput("40")
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("tool-SKIRT")
        compose.onNodeWithText("Radius for waist and hem").assertExists()
        compose.onNodeWithTag("tool-BUTTONS").performClick()
        waitFor("buttonsDistance")
        compose.onNodeWithText("40").assertDoesNotExist()
    }

    @Test
    fun bandCalculator() {
        open(Tool.BAND, "bandResult")
        compose.onNodeWithTag("bandResult").assertTextEquals("Cut length: –") // neckline still empty
        compose.onNodeWithTag("bandNeckline").performTextInput("42")
        compose.onNodeWithTag("bandResult").assertTextEquals("Cut length: 33.5 cm")
        compose.onNodeWithText("42 cm × 75 % + 2 × 1 cm").assertExists()
        compose.onNodeWithTag("bandSeam").performTextReplacement("0,75")
        compose.onNodeWithTag("bandResult").assertTextEquals("Cut length: 33 cm")
        compose.onNodeWithTag("bandPercent").performTextReplacement("120")
        compose.onNodeWithTag("bandResult").assertTextEquals("Cut length: –")

        compose.onNodeWithTag("bandInfo").performClick()
        compose.onNodeWithText("Rib knit 70–75 %, jersey 80–85 %. Stretchier fabric: lower value.").assertExists()
        compose.onNodeWithText("Close").performClick()
    }

    /** SPEC 11.2: the drawing and the folding follow the choice. */
    @Test
    fun circleSkirt() {
        open(Tool.SKIRT, "skirtWaist")
        compose.onNodeWithTag("skirtWaist").performScrollTo().performTextInput("60")
        compose.onNodeWithTag("skirtWaistRadius").assertTextEquals("Waist radius: 9.5 cm")
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: –") // length still empty
        compose.onNodeWithTag("skirtLength").performScrollTo().performTextInput("40")
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: 49.5 cm")
        compose.onNodeWithText("60 cm ÷ (2 × π)").assertExists()
        compose.onNodeWithText("9.5 cm + 40 cm").assertExists()
        compose.onNodeWithTag("skirtDrawing").assertContentDescriptionContains("where both folds meet", substring = true)
        compose.onNodeWithText("Fold the fabric twice", substring = true).assertExists()
        compose.onNodeWithTag("skirt-HALF").performScrollTo().performClick()
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: 59.1 cm")
        compose.onNodeWithText("60 cm ÷ π").assertExists()
        compose.onNodeWithTag("skirtDrawing").assertContentDescriptionContains("the fold and the open edges", substring = true)
        compose.onNodeWithText("Fold the fabric once", substring = true).assertExists()
    }

    /** SPEC 11.3 */
    @Test
    fun buttonSpacing() {
        open(Tool.BUTTONS, "buttonsDistance")
        compose.onNodeWithTag("buttonsDistance").performScrollTo().performTextInput("40")
        compose.onNodeWithTag("buttonsCount").performScrollTo().performTextInput("5")
        compose.onNodeWithTag("buttonsResult").assertTextEquals("Middle to middle: 10 cm")
        compose.onNodeWithText("40 cm ÷ (5 − 1)").assertExists()
        compose.onNodeWithTag("buttonsCount").performTextReplacement("1")
        compose.onNodeWithTag("buttonsResult").assertTextEquals("Middle to middle: –")
    }

    /** SPEC 11: Next goes from field to field, past the skirt's chips; the last one has Done. */
    @Test
    fun nextGoesThroughTheFields() {
        for ((tool, fields) in listOf(
            Tool.BAND to listOf("bandNeckline", "bandPercent", "bandSeam"),
            Tool.SKIRT to listOf("skirtWaist", "skirtLength"),
            Tool.BUTTONS to listOf("buttonsDistance", "buttonsCount"),
        )) {
            if (tool == Tool.BAND) open(tool, fields[0]) else {
                compose.onNodeWithContentDescription("Back").performClick()
                waitFor("tool-$tool")
                compose.onNodeWithTag("tool-$tool").performClick()
                waitFor(fields[0])
            }
            compose.onNodeWithTag(fields[0]).performScrollTo().performClick()
            for (field in fields.dropLast(1)) compose.onNodeWithTag(field).assertIsFocused().assert(hasImeAction(ImeAction.Next)).performImeAction()
            compose.onNodeWithTag(fields.last()).assertIsFocused().assert(hasImeAction(ImeAction.Done))
        }
    }

    /** SPEC 2: the filled-in percentage and seam allowance have plain digits, so they can be read on any phone. */
    @Test
    @Config(qualifiers = "ar-rEG")
    fun bandCalculatorStartsWithPlainDigits() {
        open(Tool.BAND, "bandResult")
        compose.onNodeWithTag("bandPercent").assertTextContains("75")
        compose.onNodeWithTag("bandSeam").assertTextContains("1")
    }
}
