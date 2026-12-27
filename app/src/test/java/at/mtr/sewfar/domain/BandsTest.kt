package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC 11.1 */
class BandsTest {
    @Test
    fun cutLengthIsNecklineTimesPercentPlusTwoSeamAllowances() {
        assertEquals(33.5, Bands.cutLength(42.0, 75.0, 1.0, LengthUnits.METRIC), 0.0)
        assertEquals(29.5, Bands.cutLength(40.0, 70.0, 0.75, LengthUnits.METRIC), 0.0)
        assertEquals(31.5, Bands.cutLength(39.3, 75.0, 1.0, LengthUnits.METRIC), 0.0) // 31.475 rounds to 0.1 cm
    }

    @Test
    fun parseTakesCommaOrDotWithinRange() {
        assertEquals(0.75, Bands.parse("0,75", Bands.SeamAllowanceRange)!!, 0.0)
        assertEquals(42.5, Bands.parse(" 42.5 ", Bands.NecklineRange)!!, 0.0)
        assertNull(Bands.parse("", Bands.NecklineRange))
        assertNull(Bands.parse("abc", Bands.NecklineRange))
        assertNull(Bands.parse("120", Bands.PercentRange))
        assertNull(Bands.parse("6", Bands.SeamAllowanceRange))
    }
}
