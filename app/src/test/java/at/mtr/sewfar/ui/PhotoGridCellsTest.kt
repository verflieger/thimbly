package at.mtr.sewfar.ui

import androidx.compose.ui.unit.Density
import at.mtr.sewfar.ui.common.PhotoGridCells
import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 1: photo grids have two columns on every phone and more on a tablet. */
class PhotoGridCellsTest {
    /** Columns on a screen [width] dp wide with the fabrics list's paddings. */
    private fun columns(width: Int) = with(PhotoGridCells) { Density(1f).calculateCrossAxisCellSizes(width - 32, 12) }.size

    @Test
    fun phonesKeepTwoColumnsAndTabletsGetMore() {
        assertEquals(listOf(2, 2, 2, 2), listOf(320, 360, 411, 480).map(::columns))
        assertEquals(listOf(3, 4, 7), listOf(600, 800, 1280).map(::columns))
    }
}
