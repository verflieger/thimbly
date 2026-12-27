package at.mtr.sewfar.ui

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.library.FabricGrid
import at.mtr.sewfar.ui.library.FabricItem
import at.mtr.sewfar.ui.library.Stash
import at.mtr.sewfar.ui.library.fabricWords
import at.mtr.sewfar.ui.library.linkedFabricTitle
import at.mtr.sewfar.ui.library.linkedFabricWords
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 4.4: what a fabric is called with a type, a material, both or neither, and how the list finds it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class FabricGridTest {
    @get:Rule val compose = createComposeRule()

    private fun fabric(id: String, name: String = "", type: FabricType? = null, material: FabricMaterial? = null, amount: Double? = null, colour: String = "", print: String = "") =
        FabricItem(FabricWithUse(FabricEntity(id, name, type, material = material, amountCm = amount, colour = colour, print = print, createdAt = 1, updatedAt = 1), 0.0, 0.0), null)

    private fun title(name: String, type: FabricType? = null, material: FabricMaterial? = null, kind: NotionKind? = null, colour: String = "BLUE") = linkedFabricTitle(
        ApplicationProvider.getApplicationContext<Context>().resources,
        FabricEntity("f", name, type, material = material, colour = colour, notionKind = kind, createdAt = 1, updatedAt = 1),
    )

    /** SPEC 3.2, 3.6: a project's row and its PDF. */
    @Test
    fun aLinkedFabricSaysTypeAndMaterial() {
        val both = FabricType.JERSEY to FabricMaterial.COTTON
        assertEquals("Dino · Jersey · Cotton", title("Dino", both.first, both.second))
        assertEquals("Dino · Jersey", title("Dino", both.first))
        assertEquals("Dino · Cotton", title("Dino", null, both.second))
        assertEquals("Dino", title("Dino"))
        assertEquals("Jersey · Cotton · Blue", title("", both.first, both.second))
        assertEquals("Cotton · Blue", title("", null, both.second))
        assertEquals("Blue", title(""))
        assertEquals("Dino · Buttons", title("Dino", kind = NotionKind.BUTTONS))
        assertEquals("Snaps", title("Snaps", kind = NotionKind.OTHER))
        // Several colours in the order tapped, also beside multicolour; a name the app doesn't know is skipped (SPEC 4.4).
        assertEquals("Jersey · Blue/White/Red", title("", both.first, colour = "BLUE,WHITE,RED"))
        assertEquals("Grey/Multicolour", title("", colour = "GREY,MULTICOLOUR"))
        assertEquals("Buttons · Red/Blue", title("", kind = NotionKind.BUTTONS, colour = "RED,TEAL,BLUE"))
        assertEquals("Fabric", title("", colour = "TEAL"))
    }

    @Test
    @Config(qualifiers = "de")
    fun severalColoursInGerman() = assertEquals("Webware · Leinen · Blau/Weiß/Rot", title("", FabricType.WOVEN, FabricMaterial.LINEN, colour = "BLUE,WHITE,RED"))

    /** SPEC 3.1, 4.4: home finds a project by its fabric's words, but only the stash and the pickers by composition and location. */
    @Test
    fun homeLeavesOutCompositionAndLocation() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        val f = FabricEntity(
            "f", "Dino", FabricType.JERSEY, "95% cotton", colour = "BLUE,RED", print = "DOTS", location = "Box 3", notes = "Prewashed",
            size = "20 cm", material = FabricMaterial.WOOL, createdAt = 1, updatedAt = 1,
        )
        val home = setOf("Dino", "Jersey", "Wool", "Blue", "Red", "Dots", "20 cm")
        assertEquals(home, linkedFabricWords(res::getString, f).toSet())
        assertEquals(home + "95% cotton" + "Box 3", fabricWords(res, f).toSet())
    }

    /** SPEC 4.4, 4.5: the filter and the search find a fabric or notion by each of its colours. */
    @Test
    fun everyColourIsFound() {
        var query by mutableStateOf("")
        var fabrics by mutableStateOf(listOf(fabric("1", "Dino", colour = "BLUE"), fabric("2", "Meadow", colour = "BLUE,WHITE"), fabric("3", "Stars", colour = "RED,WHITE"), fabric("4", "Old", colour = "TEAL")))
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), query) {} }
        fun shown(vararg names: String) = listOf("Dino", "Meadow", "Stars", "Old").forEach {
            compose.onNodeWithText(it).run { if (it in names) assertExists() else assertDoesNotExist() }
        }
        query = "white"
        shown("Meadow", "Stars")
        query = "blue white"
        shown("Meadow")
        query = ""
        compose.onNodeWithTag("filter-colour").performClick()
        for (c in listOf("BLUE", "WHITE", "RED")) compose.onNodeWithTag("filterItem-$c").assertExists()
        compose.onNodeWithTag("filterItem-GREEN").assertDoesNotExist()
        compose.onNodeWithTag("filterItem-WHITE").performClick()
        shown("Meadow", "Stars")
        // Once nobody has the chosen colour any more, it stops filtering.
        fabrics = listOf(fabric("1", "Dino", colour = "BLUE"), fabric("2", "Meadow", colour = "BLUE"))
        shown("Dino", "Meadow")
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-WHITE").assertDoesNotExist()
    }

    @Test
    fun tilesSayTypeAndMaterial() {
        val fabrics = listOf(
            fabric("1", "Dino", FabricType.JERSEY, FabricMaterial.COTTON, amount = 150.0), fabric("2", type = FabricType.WOVEN, material = FabricMaterial.LINEN, amount = 200.0, colour = "RED", print = "PLAIN"),
            fabric("3", "Dots", material = FabricMaterial.SILK), fabric("4"),
        )
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), "") {} }
        compose.onNodeWithText("1.5 m left · Jersey · Cotton").assertExists()
        compose.onNodeWithText("Woven · Linen · Red").assertExists() // plain is left out
        compose.onNodeWithText("2 m left").assertExists() // the label says the rest already
        compose.onNodeWithText("Silk").assertExists()
        compose.onNodeWithText("Fabric").assertExists()
    }

    /** SPEC 4.4: no filter for the material, the search finds it, also together with a type. */
    @Test
    fun theSearchFindsTheMaterial() {
        var query by mutableStateOf("linen")
        val fabrics = listOf(fabric("1", "Dino", FabricType.JERSEY, FabricMaterial.COTTON), fabric("2", "Meadow", FabricType.WOVEN, FabricMaterial.LINEN), fabric("3", "Stars", FabricType.WOVEN, FabricMaterial.COTTON))
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), query) {} }
        compose.onNodeWithText("Meadow").assertExists()
        compose.onNodeWithText("Dino").assertDoesNotExist()
        query = "cotton jersey"
        compose.onNodeWithText("Dino").assertExists()
        compose.onNodeWithText("Meadow").assertDoesNotExist()
        compose.onNodeWithText("Stars").assertDoesNotExist()
    }

    /** SPEC 4.4: used-up fabrics are shown while searching or filtering, else a hit among them looks like none. */
    @Test
    fun usedUpFabricsShowWhileSearchingOrFiltering() {
        var query by mutableStateOf("")
        val fabrics = listOf(
            fabric("1", "Dino", FabricType.JERSEY, amount = 0.0, colour = "BLUE", print = "DOTS"),
            fabric("2", "Meadow", FabricType.WOVEN, amount = 100.0, colour = "RED", print = "STARS"),
        )
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), query) {} }
        compose.onNodeWithText("Used up (1)").assertExists()
        compose.onNodeWithText("Dino").assertDoesNotExist()
        query = "dino"
        compose.onNodeWithText("Dino").assertExists()
        query = ""
        compose.onNodeWithText("Dino").assertDoesNotExist()
        for ((filter, value) in listOf("type" to "JERSEY", "colour" to "BLUE", "pattern" to "DOTS")) {
            compose.onNodeWithTag("filter-$filter").performClick()
            compose.onNodeWithTag("filterItem-$value").performClick()
            compose.onNodeWithText("Dino").assertExists()
            compose.onNodeWithTag("filter-$filter").performClick()
            compose.onNodeWithTag("filterItem-all").performClick()
            compose.onNodeWithText("Dino").assertDoesNotExist()
        }
    }

    /** The tiles on screen, in reading order. */
    private fun order() = compose.onAllNodes(SemanticsMatcher("a tile") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fabric-") == true })
        .fetchSemanticsNodes().sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
        .map { it.config[SemanticsProperties.TestTag].removePrefix("fabric-") }

    /** SPEC 4.4: "Wolle" shows wool before cotton, but a used-up one stays last. */
    @Test
    @Config(qualifiers = "de")
    fun wordBeginningsComeFirst() {
        var query by mutableStateOf("")
        var fabrics by mutableStateOf(listOf(fabric("cotton", material = FabricMaterial.COTTON), fabric("jersey", "Baumwolljersey"), fabric("wool", "Schal", material = FabricMaterial.WOOL)))
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), query) {} }
        assertEquals(listOf("cotton", "jersey", "wool"), order())
        query = "wol"
        assertEquals(listOf("wool", "cotton", "jersey"), order())
        fabrics = listOf(fabric("cotton", material = FabricMaterial.COTTON), fabric("wool", material = FabricMaterial.WOOL, amount = 0.0))
        assertEquals(listOf("cotton", "wool"), order())
    }

    private val cottonsThenWools = (1..30).map { fabric("$it", material = FabricMaterial.COTTON) } + (1..6).map { fabric("wool$it", material = FabricMaterial.WOOL) }

    /** The better hits must not end up above the visible part. */
    @Test
    @Config(qualifiers = "de")
    fun aNewSearchStartsAtTheTop() {
        var query by mutableStateOf("")
        compose.setContent { FabricGrid(Stash.FABRICS, cottonsThenWools, PaddingValues(), query) {} }
        query = "wolle"
        assertEquals("wool1", order().first())
    }

    @Test
    @Config(qualifiers = "de")
    fun comingBackToASearchKeepsItsPlace() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FabricGrid(Stash.FABRICS, cottonsThenWools, PaddingValues(), "wolle") {} }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("fabric-20"))
        val before = order()
        restoration.emulateSavedInstanceStateRestore()
        assertEquals(before, order())
    }

    /** SPEC 4.4: a type that no fabric has any more, e.g. after clearing it, stops filtering. */
    @Test
    fun aFilterWhoseTypeIsGoneShowsAll() {
        var fabrics by mutableStateOf(listOf(fabric("1", "Dino", FabricType.JERSEY), fabric("2", "Meadow", FabricType.WOVEN)))
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), "") {} }
        compose.onNodeWithTag("filter-type").performClick()
        compose.onNodeWithTag("filterItem-WOVEN").performClick()
        compose.onNodeWithText("Dino").assertDoesNotExist()
        fabrics = listOf(fabric("1", "Dino", FabricType.JERSEY), fabric("2", "Meadow", material = FabricMaterial.LINEN))
        compose.onNodeWithText("Dino").assertExists()
        compose.onNodeWithText("Meadow").assertExists()
        fabrics = listOf(fabric("1", "Dino"))
        compose.onNodeWithText("Dino").assertExists()
        compose.onNodeWithTag("filter-type").assertDoesNotExist()
    }
}
