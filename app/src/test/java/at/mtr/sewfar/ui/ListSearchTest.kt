package at.mtr.sewfar.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.width
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 2: searching works the same in every list (fabrics and notions: [FabricGridTest], pickers: [EntityPickerTest]). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ListSearchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** The names on screen that contain [part], from the top. */
    private fun shown(part: String) =
        compose.onAllNodes(hasText(part, substring = true, ignoreCase = true) and SemanticsMatcher.keyNotDefined(SemanticsActions.SetText))
            .fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.config[SemanticsProperties.Text].first().text }

    @Test
    fun patternsShowTheBestMatchFirstFromTheTopAndKeepTheirPlace() {
        runBlocking {
            for (i in 10..39) c.patterns.create("Miniskirt $i")
            c.patterns.create("Pencil skirt")
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PATTERNS")
        waitFor("Miniskirt 10")
        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Miniskirt 30"))
        val unsearched = shown("skirt")
        compose.onNodeWithTag("openSearch").performClick()
        assertEquals(unsearched, shown("skirt"))

        compose.onNodeWithTag("search").performTextInput("skirt")
        assertEquals(listOf("Pencil skirt", "Miniskirt 10"), shown("skirt").take(2))

        // Coming back from a record or turning the phone keeps the place in the hits.
        list.performScrollToNode(hasText("Miniskirt 30"))
        val before = shown("skirt")
        compose.onNodeWithText("Miniskirt 30").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("openSearch") or hasTestTag("search")).fetchSemanticsNodes().isEmpty() }
        back()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("search")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(before, shown("skirt"))
        compose.activityRule.scenario.recreate()
        waitFor(before.last())
        assertEquals(before, shown("skirt"))

        // Without the search, by name again.
        back()
        assertEquals("Miniskirt 10", shown("skirt").first())
    }

    /** Home gets its hits a moment after the typing; the wider search must still start at its first section. */
    @Test
    fun projectsStartAtTheTopButStayByActivity() {
        runBlocking {
            c.projects.setStatus(c.projects.create("Bag"), ProjectStatus.IN_PROGRESS)
            c.projects.create("Apron")
            // Times of their own: two created in the same millisecond have no order.
            val now = System.currentTimeMillis()
            for (i in 10..29) c.database.projectDao().touch(c.projects.create("Big apron $i"), now + i)
        }
        waitFor("Bag")
        compose.onNodeWithTag("openSearch").performClick()
        compose.onNodeWithTag("search").performTextInput("apron")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Bag")).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Big apron 15"))
        compose.onNodeWithTag("search").performTextReplacement("a")
        waitFor("In progress (1)")
        compose.onNodeWithText("Bag").assertIsDisplayed()
        // "Apron" begins with the word, but the newest activity stays first.
        assertEquals("Big apron 29", shown("apron").first())
    }

    @Test
    fun expensesShowTheEmptyPictureAndStartAtTheTopByDate() {
        runBlocking {
            c.settings.setCurrency("EUR")
            for (day in 1..28) c.purchases.create("Baumwolle $day", PurchaseCategory.FABRIC, 100, LocalDate.of(2026, 3, day))
            c.purchases.create("Wolle", PurchaseCategory.FABRIC, 100, LocalDate.of(2026, 2, 1))
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PURCHASES")
        waitFor("Baumwolle 28")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Wolle"))
        compose.onNodeWithTag("openSearch").performClick()
        compose.onNodeWithTag("search").performTextInput("wolle")
        compose.onNodeWithTag("total").assertIsDisplayed()
        assertEquals("Baumwolle 28", shown("wolle").first())

        compose.onNodeWithTag("search").performTextReplacement("xyz")
        compose.onNodeWithTag("total").assertTextEquals("€0.00")
        // Centred, as in the other lists.
        val text = compose.onNodeWithText("Nothing found.").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(compose.onRoot().getUnclippedBoundsInRoot().width.value / 2, (text.left + text.right).value / 2, 1f)
    }
}
