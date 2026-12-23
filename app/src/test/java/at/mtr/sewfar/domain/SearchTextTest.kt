package at.mtr.sewfar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test fun ignoresCaseAndAccents() {
        assertTrue(SearchText.matches("nah", listOf("Nähkurs")))
        assertTrue(SearchText.matches("STRASSE", listOf("Straße")))
        assertTrue(SearchText.matches("hoodie", listOf("Mein HOODIE")))
    }

    @Test fun everyWordMustMatchSomewhere() {
        assertTrue(SearchText.matches("josi hoodie", listOf("Hoodie", "Josi")))
        assertFalse(SearchText.matches("josi dress", listOf("Hoodie", "Josi")))
    }

    /** SPEC 4.4: hits where every typed word begins a word come first, each group in its old order; nothing is lost. */
    @Test fun wordBeginningsComeFirst() {
        fun order(query: String, vararg names: String) = SearchText.search(query, names.toList()) { listOf(it) }
        for (typed in listOf("w", "Wol", "Wolle")) assertEquals(
            listOf("Wolle", "Blaue Wolle", "Baumwolle", "Merinowolle"), order(typed, "Baumwolle", "Wolle", "Merinowolle", "Blaue Wolle"),
        )
        assertEquals(listOf("Jersey", "Baumwolljersey"), order("jersey", "Baumwolljersey", "Jersey", "Leinen"))
        assertEquals(listOf("Red", "Fred's shirt"), order("red", "Fred's shirt", "Red"))
        assertEquals(listOf("12 mm", "Burda 122", "112"), order("12", "112", "12 mm", "Burda 122"))
        assertEquals(listOf("15 mm", "115"), order("15", "115", "15 mm"))
        assertEquals(listOf("M6634"), order("663", "M6634"))
        // Several colours are separate words; an umlaut is a letter, so nothing begins after it.
        assertEquals(listOf("Blue/White", "Offwhite"), order("white", "Offwhite", "Blue/White"))
        assertEquals(listOf("Rot", "Kürot"), order("rot", "Kürot", "Rot"))
        assertEquals(listOf("Blaue Wolle", "Blaue Baumwolle"), order("wolle blau", "Blaue Baumwolle", "Blaue Wolle"))
        assertEquals(listOf("(b", "a(b"), order("(b", "a(b", "(b"))
        assertEquals(listOf("Baumwolle", "Wolle"), order(" ", "Baumwolle", "Wolle"))
    }

    @Test fun blankMatchesAll() = assertTrue(SearchText.matches("  ", emptyList()))
}
