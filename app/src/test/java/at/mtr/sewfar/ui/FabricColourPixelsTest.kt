package at.mtr.sewfar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.domain.NotionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.2, 4.4, 4.5: without a photo, tiles, the page's swatch and both pickers show every colour. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FabricColourPixelsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun assertShowsRedAndGreen(tag: String) {
        waitForTag(tag)
        assertShowsRedAndGreen(tag, compose.onNodeWithTag(tag))
    }

    private fun assertShowsRedAndGreen(place: String, node: SemanticsNodeInteraction) {
        val pixels = node.captureToImage().toPixelMap()
        val found = buildSet { for (y in 0 until pixels.height) for (x in 0 until pixels.width) add(pixels[x, y]) }
        for (shade in listOf(Color(0xFFD63A3A), Color(0xFF3E9B4F))) assertTrue("$place $shade", shade in found)
    }

    @Test
    fun everyPlaceShowsAllColours() {
        val (fabric, notion) = runBlocking {
            c.projects.create("Shirt")
            c.fabrics.create(NewFabric("Dino", colour = "RED,GREEN")) to c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS, colour = "RED,GREEN"))
        }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Shirt").assertExists() }.isSuccess }
        compose.onNodeWithText("Shirt").performClick()
        for ((add, id) in listOf("addFabric" to fabric, "addNotion" to notion)) {
            waitForTag(add)
            compose.onNodeWithTag(add).performScrollTo().performClick()
            assertShowsRedAndGreen("pick-$id")
            compose.onNodeWithText("Cancel").performClick()
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForTag("library")
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        assertShowsRedAndGreen("fabric-$fabric")
        compose.onNodeWithTag("fabric-$fabric").performClick()
        waitForTag("edit-colour")
        assertShowsRedAndGreen("colours page", compose.onNodeWithText("Red/Green").performScrollTo())
    }
}
