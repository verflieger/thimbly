package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 4.4: lengths typed in metres (comma or dot, two decimals) and whole numbers, stored in cm. */
class LengthsTest {
    @Test
    fun parsesMetresToCentimetres() {
        assertEquals(150, Lengths.parseMetres("1,5"))
        assertEquals(125, Lengths.parseMetres("1.25"))
        assertEquals(300, Lengths.parseMetres(" 3 "))
        assertEquals(0, Lengths.parseMetres("0"))
        for (bad in listOf("", "abc", "-1", "1,255", "1.5 m")) assertEquals(bad, null, Lengths.parseMetres(bad))
    }

    /** SPEC 4.5: the kind sets the unit; a fabric has none. */
    @Test
    fun parsesAmountsInTheKindsUnit() {
        assertEquals(8, Lengths.parseAmount("8", NotionKind.BUTTONS))
        assertEquals(null, Lengths.parseAmount("1,5", NotionKind.BUTTONS))
        assertEquals(150, Lengths.parseAmount("1,5", NotionKind.ELASTIC))
        assertEquals(800, Lengths.parseAmount("8", null))
    }

    @Test
    fun parsesWholeNumbers() {
        assertEquals(150, Lengths.parseWhole("150"))
        assertEquals(220, Lengths.parseWhole(" 220 "))
        for (bad in listOf("", "1,5", "-3", "abc", "9999999")) assertEquals(bad, null, Lengths.parseWhole(bad))
    }
}
