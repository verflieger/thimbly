package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import at.mtr.sewfar.MainActivity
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

    @Test
    fun bandCalculator() {
        compose.onNodeWithTag("tools").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("bandResult")).fetchSemanticsNodes().isNotEmpty() }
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

    /** SPEC 11.2, 11.3 */
    @Test
    fun cardsBelowTheBandCalculator() {
        compose.onNodeWithTag("tools").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("skirtWaist")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("skirtWaist").performScrollTo().performTextInput("60")
        compose.onNodeWithTag("skirtWaistRadius").assertTextEquals("Waist radius: 9.5 cm")
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: –") // length still empty
        compose.onNodeWithTag("skirtLength").performScrollTo().performTextInput("40")
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: 49.5 cm")
        compose.onNodeWithText("60 cm ÷ (2 × π)").assertExists()
        compose.onNodeWithText("9.5 cm + 40 cm").assertExists()
        compose.onNodeWithTag("skirt-HALF").performScrollTo().performClick()
        compose.onNodeWithTag("skirtHemRadius").assertTextEquals("Hem radius: 59.1 cm")
        compose.onNodeWithText("60 cm ÷ π").assertExists()

        compose.onNodeWithTag("buttonsDistance").performScrollTo().performTextInput("40")
        compose.onNodeWithTag("buttonsCount").performScrollTo().performTextInput("5")
        compose.onNodeWithTag("buttonsResult").assertTextEquals("Middle to middle: 10 cm")
        compose.onNodeWithText("40 cm ÷ (5 − 1)").assertExists()
        compose.onNodeWithTag("buttonsCount").performTextReplacement("1")
        compose.onNodeWithTag("buttonsResult").assertTextEquals("Middle to middle: –")
    }

    /** SPEC 2: the filled-in percentage and seam allowance have plain digits, so they can be read on any phone. */
    @Test
    @Config(qualifiers = "ar-rEG")
    fun bandCalculatorStartsWithPlainDigits() {
        compose.onNodeWithTag("tools").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("bandResult")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("bandPercent").assertTextContains("75")
        compose.onNodeWithTag("bandSeam").assertTextContains("1")
    }
}
