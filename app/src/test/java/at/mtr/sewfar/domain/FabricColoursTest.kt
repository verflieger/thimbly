package at.mtr.sewfar.domain

import at.mtr.sewfar.domain.FabricColour.BLUE
import at.mtr.sewfar.domain.FabricColour.MULTICOLOUR
import at.mtr.sewfar.domain.FabricColour.RED
import at.mtr.sewfar.domain.FabricColour.WHITE
import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 4.4: any number of colours in one text, in the order tapped. */
class FabricColoursTest {
    @Test
    fun readsTheStoredNames() {
        assertEquals(emptyList<FabricColour>(), coloursOf(""))
        assertEquals(listOf(BLUE), coloursOf("BLUE")) // from before there could be several
        assertEquals(listOf(WHITE, BLUE), coloursOf("WHITE,BLUE"))
        assertEquals("unknown names", listOf(BLUE), coloursOf("TEAL,BLUE,dark red"))
        assertEquals(emptyList<FabricColour>(), coloursOf("TEAL"))
        assertEquals("never twice", listOf(BLUE, RED), coloursOf("BLUE,RED,BLUE"))
    }

    @Test
    fun aTapAddsLastOrRemovesAndLeavesTheOthers() {
        assertEquals("BLUE", toggleColour("", BLUE))
        assertEquals("BLUE,WHITE", toggleColour("BLUE", WHITE))
        assertEquals("BLUE,WHITE,RED", toggleColour("BLUE,WHITE", RED))
        assertEquals("BLUE,RED", toggleColour("BLUE,WHITE,RED", WHITE))
        assertEquals("", toggleColour("BLUE", BLUE))
        assertEquals("BLUE,MULTICOLOUR", toggleColour("BLUE", MULTICOLOUR))
        assertEquals("RED", toggleColour("TEAL", RED))
        assertEquals("every colour", FabricColour.entries, coloursOf(FabricColour.entries.fold("", ::toggleColour)))
    }
}
