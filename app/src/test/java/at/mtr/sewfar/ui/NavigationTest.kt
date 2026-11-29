package at.mtr.sewfar.ui

import androidx.compose.ui.test.getBoundsInRoot
import kotlinx.coroutines.runBlocking
import at.mtr.sewfar.SewFarApp
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import at.mtr.sewfar.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.waitFor(text: String) =
    waitUntil(5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

/** SPEC 2: opens on the project list; Library and Settings from the menu; back returns. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun libraryTabsAndBack() {
        compose.waitFor("No projects yet.")
        compose.onNodeWithTag("library").performClick()
        compose.waitFor("No patterns yet. Add a pattern") // Patterns is the first tab; empty lists explain (SPEC 2)
        compose.onNodeWithTag("tab-PEOPLE").performClick()
        compose.waitFor("No people yet.")
        compose.onNodeWithTag("tab-MACHINES").performClick()
        compose.waitFor("No machines yet.")
        compose.onNodeWithTag("tab-PURCHASES").performClick()
        compose.waitFor("No expenses yet.")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("No projects yet.")
    }

    @Test
    fun sewingRoomIconOnTopNewProjectBottomRight() {
        // SPEC 2: the Sewing room is a named top-bar icon, "New project" the one button at the bottom right.
        val sewingRoom = compose.onNodeWithContentDescription("Sewing room").getBoundsInRoot()
        val newProject = compose.onNodeWithTag("newProject").getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(sewingRoom.bottom < root.bottom / 4)
        assertEquals(root.right.value - 16f, newProject.right.value, 1f)
        assertTrue(newProject.left > root.right / 3)
    }

    @Test
    fun collapsedNewProjectButtonKeepsItsLabel() {
        // SPEC 2, 10: scrolled down, "New project" shrinks to "+", which TalkBack still reads as "New project".
        val c = (compose.activity.application as SewFarApp).container
        runBlocking { repeat(12) { c.projects.create("Project $it") } }
        compose.waitFor("Project 11") // newest first
        compose.onNode(hasScrollAction()).performScrollToIndex(8)
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("New project").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun settingsFromHome() {
        compose.onNodeWithTag("settings").performClick()
        compose.waitFor("Wallpaper colours")
    }
}

/** The German UI uses the German strings. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class GermanNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsGermanTexts() {
        compose.waitFor("Noch keine Projekte.")
        compose.onNodeWithTag("newProject").performClick()
        compose.waitFor("Neues Projekt")
        compose.waitFor("Speichern")
    }
}
