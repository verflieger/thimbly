package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC 11.2 */
class CircleSkirtTest {
    @Test
    fun radiiOfAFullAndAHalfCircle() {
        assertEquals(9.5, CircleSkirt.FULL.waistRadius(60.0, LengthUnits.METRIC), 0.0)
        assertEquals(49.5, CircleSkirt.FULL.hemRadius(60.0, 40.0, LengthUnits.METRIC), 0.0)
        assertEquals(19.1, CircleSkirt.HALF.waistRadius(60.0, LengthUnits.METRIC), 0.0)
        assertEquals(59.1, CircleSkirt.HALF.hemRadius(60.0, 40.0, LengthUnits.METRIC), 0.0)
    }

    @Test
    fun limits() {
        listOf("1", "300").forEach { assertNotNull(it, Bands.parse(it, CircleSkirt.WaistRange)) }
        listOf("0,9", "301").forEach { assertNull(it, Bands.parse(it, CircleSkirt.WaistRange)) }
        listOf("1", "200").forEach { assertNotNull(it, Bands.parse(it, CircleSkirt.LengthRange)) }
        listOf("0", "201").forEach { assertNull(it, Bands.parse(it, CircleSkirt.LengthRange)) }
    }
}
