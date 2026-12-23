package at.mtr.sewfar.ui

import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.domain.NotionKind
import androidx.compose.ui.test.getBoundsInRoot
import at.mtr.sewfar.ui.library.LibraryTab
import at.mtr.sewfar.ui.library.LibraryViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.hasTestTag
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate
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
import androidx.compose.ui.test.performScrollTo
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
    @get:Rule(order = 0) val atNoon = AtNoon()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    /** SPEC 2: the Sewing room overview lists the types with a line each; a row opens its list, back returns. */
    @Test
    fun sewingRoomOverviewOpensEachListAndBack() {
        compose.waitFor("No projects yet.")
        val c = (compose.activity.application as SewFarApp).container
        val year = c.time.today().year
        runBlocking {
            c.settings.setCurrency("EUR")
            c.patterns.create("Raglan")
            c.fabrics.create(NewFabric("Jersey blue", amountCm = 250))
            c.fabrics.create(NewFabric("Ribbing"))
            c.fabrics.create(NewFabric("Soft elastic", notionKind = NotionKind.ELASTIC, amountCm = 500)) // no fabric: not counted
            val juki = c.machines.create("Juki", MachineType.COVERSTITCH)
            c.machines.create("Bernina", MachineType.SEWING_MACHINE)
            c.machines.createSetup(juki, "Hem")
            c.purchases.create("Jersey", PurchaseCategory.FABRIC, 1850, LocalDate.of(year, 1, 2))
            c.purchases.create("Old scissors", PurchaseCategory.TOOLS, 999, LocalDate.of(year - 1, 12, 31)) // last year: not counted
        }
        compose.onNodeWithTag("library").performClick()
        compose.waitFor("1 pattern")
        compose.onNodeWithText("2 fabrics · 2.5 m").assertExists() // only the fabric with an amount adds metres
        compose.onNodeWithText("1 notion").assertExists()
        compose.onNodeWithText("None yet").assertExists() // no people
        compose.onNodeWithText("2 machines · 1 setting").assertExists()
        compose.waitFor("$year: €18.50") // the currency is loaded on its own
        compose.onNodeWithText("$year: €18.50").performScrollTo().assertExists()
        for ((tab, text) in listOf("PATTERNS" to "Raglan", "FABRICS" to "Jersey blue", "NOTIONS" to "Soft elastic", "PEOPLE" to "No people yet.", "MACHINES" to "Juki", "PURCHASES" to "Jersey")) {
            compose.openRoomList(tab)
            compose.waitFor(text)
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("room-$tab")).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("No projects yet.")
    }

    /** A machine's number of settings is a number of its own, not its second line as text. */
    @Test
    fun aMachineShowsItsNumberOfSettings() {
        compose.waitFor("No projects yet.")
        val c = (compose.activity.application as SewFarApp).container
        runBlocking {
            val juki = c.machines.create("Juki")
            c.machines.createSetup(juki, "Hem")
            c.machines.createSetup(juki, "Seam")
        }
        val viewModel = LibraryViewModel(c)
        val collecting = c.appScope.launch { viewModel.items.collect {} }
        // The items are put together on the main thread: runBlocking would block it, waitForIdle lets it run.
        compose.waitUntil(5_000) { compose.waitForIdle(); viewModel.items.value?.get(LibraryTab.MACHINES).orEmpty().isNotEmpty() }
        collecting.cancel()
        val row = viewModel.items.value!!.getValue(LibraryTab.MACHINES).single()
        assertEquals("" to 2, row.subtitle to row.settingCount)
        compose.onNodeWithTag("library").performClick()
        compose.waitFor("1 machine · 2 settings")
        compose.openRoomList("MACHINES")
        compose.waitFor("Juki")
        compose.onNodeWithText("2 settings").assertExists()
    }

    /** SPEC 2: a project opens with only home below it; a record already on the way back is returned to. */
    @Test
    fun linksKeepTheWayBackShort() {
        compose.waitFor("No projects yet.")
        val c = (compose.activity.application as SewFarApp).container
        runBlocking {
            val fabric = c.fabrics.create(NewFabric("Linen", amountCm = 150))
            c.fabrics.setBought(fabric, "Linen expense", 990, "", c.time.today())
            c.projects.addFabric(c.projects.create("Shirt"), fabric)
            c.projects.addFabric(c.projects.create("Dress"), fabric)
        }
        val back = { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } }
        val atHome = { compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("library")).fetchSemanticsNodes().isNotEmpty() } }
        // Expenses → expense → fabric → project: one back is home.
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PURCHASES")
        compose.waitFor("Linen expense")
        compose.onNodeWithText("Linen expense").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("purchaseFabric")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("purchaseFabric").performScrollTo().performClick()
        compose.waitFor("€9.90")
        compose.waitFor("Shirt") // "Used in" is loaded apart from the fabric
        compose.onNodeWithText("Shirt").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("€9.90", substring = true)).fetchSemanticsNodes().isEmpty() }
        back()
        atHome()
        // Project → fabric → the same project: back to it, so one back is home again.
        compose.onNodeWithText("Shirt").performClick()
        compose.waitFor("Linen")
        compose.onNodeWithText("Linen").performScrollTo().performClick() // the "used" dialog links to the fabric
        compose.onNodeWithTag("openFabric").performClick()
        compose.waitFor("€9.90")
        compose.waitFor("Shirt") // "Used in" is loaded apart from the fabric
        compose.onNodeWithText("Shirt").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("€9.90", substring = true)).fetchSemanticsNodes().isEmpty() }
        back()
        atHome()
        // Shirt → fabric → Dress opens Dress, not the Shirt page on the way back.
        compose.onNodeWithText("Shirt").performClick()
        compose.waitFor("Linen")
        compose.onNodeWithText("Linen").performScrollTo().performClick()
        compose.onNodeWithTag("openFabric").performClick()
        compose.waitFor("€9.90")
        compose.waitFor("Dress")
        compose.onNodeWithText("Dress").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("€9.90", substring = true)).fetchSemanticsNodes().isEmpty() }
        compose.waitFor("Dress")
        compose.onNodeWithText("Shirt").assertDoesNotExist()
    }

    /** SPEC 2: empty types say "None yet"; machines without settings and a year without expenses. */
    @Test
    fun sewingRoomOverviewEmptyAndZeroCases() {
        compose.waitFor("No projects yet.")
        compose.onNodeWithTag("library").performClick()
        compose.waitFor("None yet")
        assertEquals(6, compose.onAllNodes(hasText("None yet")).fetchSemanticsNodes().size)
        compose.onNodeWithTag("add").assertDoesNotExist() // no "+" and no search on the overview
        compose.onNodeWithTag("librarySearch").assertDoesNotExist()
        val c = (compose.activity.application as SewFarApp).container
        val year = c.time.today().year
        runBlocking {
            c.settings.setCurrency("EUR")
            c.machines.create("Juki", MachineType.COVERSTITCH)
            c.machines.create("Bernina", MachineType.SEWING_MACHINE)
            c.purchases.create("Old scissors", PurchaseCategory.TOOLS, 999, LocalDate.of(year - 1, 12, 31))
        }
        compose.waitFor("2 machines")
        compose.onNodeWithText("2 machines").assertExists() // no "· 0 settings"
        compose.waitFor("$year: €0.00")
        compose.onNodeWithText("$year: €0.00").performScrollTo().assertExists()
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
        runBlocking { repeat(12) { c.database.projectDao().touch(c.projects.create("Project $it"), it.toLong()) } }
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
