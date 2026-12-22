package at.mtr.sewfar.ui

import at.mtr.sewfar.domain.Lengths
import at.mtr.sewfar.domain.Money
import at.mtr.sewfar.ui.common.amountInput
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 2: a pre-filled number has plain digits and a dot or comma, whatever the phone's digits are. */
class NumberInputTest {
    private val default = Locale.getDefault()

    @After fun tearDown() = Locale.setDefault(default)

    @Test
    fun aSavedNumberIsReadBackInEveryLanguage() {
        for (tag in listOf("en", "de", "ar-EG", "fa", "mr")) {
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            for (cm in listOf(0, 5, 150, 1000, 123_456)) {
                assertEquals(tag, cm, Lengths.parseAmount(amountInput(cm, null, locale), null))
            }
            assertEquals(tag, "18.50", Money.toInput(1850, '.'))
        }
        assertEquals("1,5", amountInput(150, null, Locale.GERMAN))
        assertEquals("10", amountInput(1000, null, Locale.ENGLISH))
    }
}
