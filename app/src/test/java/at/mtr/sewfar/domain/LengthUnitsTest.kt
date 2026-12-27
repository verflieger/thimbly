package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC 9: inches and yards are read, shown and calculated here, and always stored in cm. */
class LengthUnitsTest {
    private val inches = LengthUnits.INCHES

    @Test
    fun theRegionDecidesUntilUnitsAreChosen() {
        assertEquals(List(2) { inches }, listOf("US", "LR").map { LengthUnits.of(null, it) })
        assertEquals(List(4) { LengthUnits.METRIC }, listOf("AT", "GB", "CA", "").map { LengthUnits.of(null, it) })
        assertEquals(LengthUnits.METRIC, LengthUnits.of(LengthUnits.METRIC, "US"))
        assertEquals(inches, LengthUnits.of(inches, "AT"))
    }

    @Test
    fun readsFractionsAndDecimals() {
        for (text in listOf("1 5/8", " 1  5/8 ", "1.625", "1,625", "1⅝", "1 ⅝", "1 10/16")) assertEquals(text, 1.625, LengthUnits.readInches(text)!!, 0.0)
        assertEquals(listOf(0.625, 0.625, 0.5, 2.0, 0.0), listOf("5/8", "⅝", "0 1/2", "2", "0").map(LengthUnits::readInches))
        for (bad in listOf("", " ", "1-5/8", "15/8", "8/8", "0/8", "1/0", "1 5/", "/8", "1/8/8", "1.5 5/8", "1.5⅝", "-1", "1.6255", "x", "1⅝⅝", "٣")) {
            assertNull(bad, LengthUnits.readInches(bad))
        }
    }

    @Test
    fun everyEighthOfAYardAndWholeInchComesBackExactly() {
        for (eighths in 1..8 * 200) {
            val text = LengthUnits.fraction(eighths / 8.0, 8)
            assertEquals(text, LengthUnits.exactFraction(inches.readAmount(text)!! / LengthUnits.CmPerYard, 8))
            if (eighths / 8.0 in 1.0..118.0) assertEquals(text, LengthUnits.fraction(inches.readMeasurement(text)!! / LengthUnits.CmPerInch, 8))
        }
        for (width in 0..999) assertEquals(width, inches.width(inches.readWidth("$width")!!))
        assertEquals(148.59, inches.readAmount("1 5/8")!!, 0.0) // 1.625 × 91.44
        assertNull(inches.readWidth("44 1/2"))
    }

    /** SPEC 4.4: only what is an eighth to two decimals is shown as one. */
    @Test
    fun anAmountThatIsNoEighthIsNoFraction() {
        assertEquals("1 5/8", LengthUnits.exactFraction(1.6251, 8))
        assertNull(LengthUnits.exactFraction(150 / LengthUnits.CmPerYard, 8)) // 1.64
        assertEquals("1 5/8", LengthUnits.fraction(150 / LengthUnits.CmPerYard, 8))
        assertEquals(listOf("0", "1/2", "2", "3 1/16"), listOf(0.0, 0.5, 1.99, 3.0625).map { LengthUnits.fraction(it, 16) })
    }

    @Test
    fun measurementsHaveLimits() {
        assertEquals(listOf(2.54, 299.72, null, null), listOf("1", "118", "7/8", "118 1/8").map(inches::readMeasurement))
        assertEquals(listOf(300.0, null), listOf("300", "300,5").map(LengthUnits.METRIC::readMeasurement))
    }

    /** SPEC 2: another chip replaces the fraction or the decimals, the same one removes it. */
    @Test
    fun aTappedEighthReplacesTheFraction() {
        for ((text, expected) in listOf(
            "" to "5/8", "0" to "5/8", "1" to "1 5/8", "1 " to "1 5/8", "1 1/2" to "1 5/8", "1/2" to "5/8", "1.6" to "1 5/8", "1," to "1 5/8", "1½" to "1 5/8",
            "1 5/" to "1 5/8", "12 3" to "12 5/8", "1 5/8" to "1", "1.625" to "1", "5/8" to "", "1⅝" to "1", "x" to "5/8",
        )) assertEquals(text, expected, LengthUnits.tapEighth(text, "5/8"))
        assertEquals("1 1/4", LengthUnits.tapEighth("1 1/8", "1/4"))
        assertEquals(listOf("5/8", "1/4", null, null, null), listOf("1.625", "1 2/8", "1", "1.6", "").map(LengthUnits::eighthIn))
        assertEquals(listOf("1/8", "1/4", "3/8", "1/2", "5/8", "3/4", "7/8"), LengthUnits.Eighths)
    }

    /** SPEC 11: the tools calculate in inches and round once, to 1/16. */
    @Test
    fun theToolsCalculateInInches() {
        assertEquals(13.125, Bands.cutLength(16.5, 75.0, 0.375, inches), 0.0) // 12.375 + 0.75
        assertEquals(4.4375, CircleSkirt.FULL.waistRadius(28.0, inches), 0.0) // 4.456
        assertEquals(24.4375, CircleSkirt.FULL.hemRadius(28.0, 20.0, inches), 0.0)
        assertEquals(3.8125, ButtonSpacing.gap(19.0, 6, inches), 0.0) // 3.8
        assertEquals(listOf(118.0, null), listOf("118", "118 1/8").map { inches.readTool(it, Bands.NecklineRange) })
        assertEquals(listOf(0.0, 2.0, null), listOf("0", "2", "2 1/8").map { inches.readTool(it, Bands.SeamAllowanceRange) })
    }
}
