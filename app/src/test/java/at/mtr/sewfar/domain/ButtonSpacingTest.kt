package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC 11.3 */
class ButtonSpacingTest {
    @Test
    fun gapIsDistanceByOneLessThanTheButtons() {
        assertEquals(10.0, ButtonSpacing.gap(40.0, 5, LengthUnits.METRIC), 0.0)
        assertEquals(40.0, ButtonSpacing.gap(40.0, 2, LengthUnits.METRIC), 0.0)
        assertEquals(14.3, ButtonSpacing.gap(100.0, 8, LengthUnits.METRIC), 0.0)
    }

    @Test
    fun limits() {
        listOf("1", "300").forEach { assertNotNull(it, Bands.parse(it, ButtonSpacing.DistanceRange)) }
        listOf("0", "301").forEach { assertNull(it, Bands.parse(it, ButtonSpacing.DistanceRange)) }
        assertEquals(2, ButtonSpacing.parseCount(" 2 "))
        assertEquals(100, ButtonSpacing.parseCount("100"))
        listOf("", "1", "101", "4,5").forEach { assertNull(it, ButtonSpacing.parseCount(it)) }
    }
}
