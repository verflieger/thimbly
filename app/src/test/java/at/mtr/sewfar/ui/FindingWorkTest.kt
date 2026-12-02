package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 2, 3.1, 3.2 (2026-11-28): Library search, Done as a gallery, the cover on top of the project page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en")
class FindingWorkTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun sewingRoomSearchFiltersItsListAndThePurchaseTotals() {
        runBlocking {
            c.settings.setCurrency("EUR")
            val raglan = c.patterns.create("Raglan", GarmentType.T_SHIRT)
            c.patterns.edit(raglan) { it.copy(designer = "Ottobre") }
            c.patterns.create("Wrap", GarmentType.DRESS)
            c.purchases.create("Jersey 2 m", PurchaseCategory.FABRIC, 1850, LocalDate.of(2026, 3, 1))
            c.purchases.create("Scissors", PurchaseCategory.TOOLS, 2490, LocalDate.of(2026, 3, 2))
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PATTERNS")
        waitFor("Raglan")
        compose.onNodeWithTag("librarySearch").performClick()
        // By type label and by designer.
        compose.onNodeWithTag("search").performTextInput("dress")
        compose.onNodeWithText("Wrap").assertExists()
        compose.onNodeWithText("Raglan").assertDoesNotExist()
        compose.onNodeWithTag("search").performTextReplacement("ottobre")
        compose.onNodeWithText("Raglan").assertExists()
        compose.onNodeWithText("Wrap").assertDoesNotExist()
        compose.onNodeWithTag("search").performTextReplacement("xyz")
        compose.onNodeWithText("Nothing found.").assertExists()

        // Back closes the search, then returns to the overview; the expenses list has its own search.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("search").assertDoesNotExist()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.openRoomList("PURCHASES")
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("total")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("librarySearch").performClick()
        compose.onNodeWithTag("search").performTextInput("jersey")
        // The totals follow the search.
        compose.onNodeWithTag("total").assertTextEquals("€18.50")
        compose.onNodeWithText("Scissors").assertDoesNotExist()

        // Back closes the search, not the list.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("search").assertDoesNotExist()
        compose.onNodeWithTag("total").assertTextEquals("€43.40")
    }

    @Test
    fun doneProjectsShowAsTilesWithPersonAndMonth() {
        runBlocking {
            val anna = c.persons.create("Anna")
            val project = c.projects.create("Linen skirt")
            c.projects.edit(project) { it.copy(personId = anna) }
            c.projects.setStatus(project, ProjectStatus.DONE)
        }
        waitFor("Done (1)")
        compose.onNodeWithText("Done (1)").performClick() // starts collapsed
        waitFor("Linen skirt")
        waitFor("Anna · ")
        compose.onNodeWithText("Linen skirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("status-DONE")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun coverShowsOnTopOnceTheProjectHasAPhotoAndOpensTheViewer() {
        runBlocking {
            c.projects.create("Plain")
            val shirt = c.projects.create("Shirt")
            c.photos.add(PhotoOwner.PROJECT, shirt) { TestDb.jpeg(60, 40).inputStream() }
        }
        waitFor("Plain")
        compose.onNodeWithText("Plain").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("status-DONE")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("cover").assertDoesNotExist()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        waitFor("Shirt")
        compose.onNodeWithText("Shirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("cover")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("cover").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("photoDelete")).fetchSemanticsNodes().isNotEmpty() }
    }
}
