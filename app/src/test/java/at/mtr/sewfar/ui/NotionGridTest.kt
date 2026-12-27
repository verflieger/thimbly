package at.mtr.sewfar.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.library.FabricGrid
import at.mtr.sewfar.ui.library.FabricItem
import at.mtr.sewfar.ui.library.Stash
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 4.5: the notions list, however it is opened. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class NotionGridTest {
    @get:Rule val compose = createComposeRule()

    private fun notion(id: String, kind: NotionKind, name: String = "", size: String = "", amount: Double? = null, used: Double = 0.0, colour: String = "") =
        FabricItem(FabricWithUse(FabricEntity(id, name, notionKind = kind, size = size, amountCm = amount, colour = colour, createdAt = 1, updatedAt = 1), used, plannedTotalCm = 0.0), null)

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test
    fun labelsFiltersSearchAndUsedUp() {
        var query by mutableStateOf("")
        val notions = listOf(
            notion("1", NotionKind.BUTTONS, "Shell", amount = 12.0, used = 4.0), notion("2", NotionKind.ZIPPER, size = "20 cm", colour = "BLUE,WHITE"),
            notion("3", NotionKind.OTHER), notion("5", NotionKind.OTHER, "Snaps", amount = 6.0), notion("4", NotionKind.TAPE, "Webbing", amount = 100.0, used = 100.0),
        )
        compose.setContent { FabricGrid(Stash.NOTIONS, notions, PaddingValues(), query) {} }
        compose.onNodeWithText("8 pcs left · Buttons").assertExists()
        compose.onNodeWithText("Zipper · 20 cm · Blue/White").assertExists()
        compose.onNodeWithText("Notion").assertExists() // kind Other without anything else
        scrollTo("Snaps")
        compose.onNodeWithText("6 pcs left").assertExists() // beside a name Other says nothing
        compose.onNodeWithText("Webbing").assertDoesNotExist()
        scrollTo("Used up (1)")
        compose.onNodeWithText("Used up (1)").performClick()
        scrollTo("0 m left · Bias tape & ribbon")
        compose.onNodeWithTag("filter-pattern").assertDoesNotExist()
        compose.onNodeWithTag("filter-type").performClick()
        compose.onNodeWithTag("filterItem-BUTTONS").performClick()
        compose.onNodeWithText("Zipper · 20 cm · Blue/White").assertDoesNotExist()
        compose.onNodeWithTag("filter-type").performClick()
        compose.onNodeWithTag("filterItem-all").performClick()
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-WHITE").performClick()
        compose.onNodeWithText("Shell").assertDoesNotExist()
        compose.onNodeWithText("Zipper · 20 cm · Blue/White").assertExists()
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-all").performClick()
        query = "20 cm"
        compose.onNodeWithText("Shell").assertDoesNotExist()
        compose.onNodeWithText("Zipper · 20 cm · Blue/White").assertExists()
    }

    @Test
    fun anEmptyListSaysWhatNotionsAreGoodFor() {
        compose.setContent { FabricGrid(Stash.NOTIONS, emptyList(), PaddingValues(), "") {} }
        compose.onNodeWithText("No notions yet.", substring = true).assertExists()
    }
}
