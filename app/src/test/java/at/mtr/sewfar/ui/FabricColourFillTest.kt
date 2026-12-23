package at.mtr.sewfar.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricColour.BLUE
import at.mtr.sewfar.domain.FabricColour.MULTICOLOUR
import at.mtr.sewfar.domain.FabricColour.RED
import at.mtr.sewfar.domain.FabricColour.WHITE
import at.mtr.sewfar.ui.library.coloursFill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** SPEC 4.4: what a swatch or a tile without a photo shows for the colours. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FabricColourFillTest {
    /** The middle row of a 60 px square filled with [colours]. */
    private fun row(colours: List<FabricColour>): List<Color> {
        val image = ImageBitmap(60, 60)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(60f, 60f)) { coloursFill(colours)!!() }
        return image.toPixelMap().let { map -> List(60) { map[it, 30] } }
    }

    @Test
    fun coloursAreEqualStripesInTheirOrder() {
        val (blue, white, red) = listOf(BLUE, WHITE, RED).map { row(listOf(it)).first() }
        assertEquals(3, setOf(blue, white, red).size)
        assertEquals(List(60) { blue }, row(listOf(BLUE)))
        val stripes = row(listOf(BLUE, WHITE, RED))
        assertEquals(List(20) { blue } + List(20) { white } + List(20) { red }, stripes)
        // Hard edges without a gap, also where the width doesn't divide evenly: every pixel has exactly a stripe's colour.
        val seven = FabricColour.entries.filter { it != MULTICOLOUR }.take(7)
        assertEquals(seven.map { row(listOf(it)).first() }, row(seven).distinct())
    }

    @Test
    fun multicolourAmongThemIsTheRainbow() {
        val rainbow = row(listOf(MULTICOLOUR))
        assertTrue(rainbow.toSet().size > 10)
        assertEquals(rainbow, row(listOf(BLUE, MULTICOLOUR)))
    }

    @Test
    fun noColourKeepsTheIcon() = assertNull(coloursFill(emptyList()))
}
