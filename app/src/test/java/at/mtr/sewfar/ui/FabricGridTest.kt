package at.mtr.sewfar.ui

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.library.FabricGrid
import at.mtr.sewfar.ui.library.FabricItem
import at.mtr.sewfar.ui.library.Stash
import at.mtr.sewfar.ui.library.linkedFabricTitle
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

    private fun fabric(id: String, name: String = "", type: FabricType? = null, material: FabricMaterial? = null, amount: Int? = null, colour: String = "") =
        FabricItem(FabricWithUse(FabricEntity(id, name, type, material = material, amountCm = amount, colour = colour, createdAt = 1, updatedAt = 1), 0, 0), null)

    private fun title(name: String, type: FabricType? = null, material: FabricMaterial? = null, kind: NotionKind? = null) = linkedFabricTitle(
        ApplicationProvider.getApplicationContext<Context>().resources,
        LinkedFabric("l", "f", name, type, material, "BLUE", "", null, false, null, 0, 0, notionKind = kind),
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
    }

    @Test
    fun tilesSayTypeAndMaterial() {
        val fabrics = listOf(
            fabric("1", "Dino", FabricType.JERSEY, FabricMaterial.COTTON, amount = 150), fabric("2", type = FabricType.WOVEN, material = FabricMaterial.LINEN, amount = 200),
            fabric("3", "Dots", material = FabricMaterial.SILK), fabric("4"),
        )
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), "") {} }
        compose.onNodeWithText("1.5 m left · Jersey · Cotton").assertExists()
        compose.onNodeWithText("Woven · Linen").assertExists()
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

    @Test
    @Config(qualifiers = "de")
    fun theSearchFindsTheMaterialInGerman() {
        val fabrics = listOf(fabric("1", "Dino", FabricType.JERSEY, FabricMaterial.COTTON), fabric("2", type = FabricType.WOVEN, material = FabricMaterial.LINEN))
        compose.setContent { FabricGrid(Stash.FABRICS, fabrics, PaddingValues(), "leinen") {} }
        compose.onNodeWithText("Webware · Leinen").assertExists()
        compose.onNodeWithText("Dino").assertDoesNotExist()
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
