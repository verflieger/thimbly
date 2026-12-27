package at.mtr.sewfar.ui

import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.Lengths
import at.mtr.sewfar.domain.Money
import at.mtr.sewfar.ui.common.amountInput
import at.mtr.sewfar.ui.common.measurementInput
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
            for (cm in listOf(0.0, 5.0, 150.0, 1000.0, 123_456.0)) {
                assertEquals(tag, cm, Lengths.parseAmount(amountInput(cm, null, locale, LengthUnits.METRIC), null, LengthUnits.METRIC))
            }
            assertEquals(tag, "18.50", Money.toInput(1850, '.'))
        }
        assertEquals("1,5", amountInput(150.0, null, Locale.GERMAN, LengthUnits.METRIC))
        assertEquals("10", amountInput(1000.0, null, Locale.ENGLISH, LengthUnits.METRIC))
    }

    /** SPEC 4.4: in yards an exact eighth is a fraction, anything else has decimals; both are read back. */
    @Test
    fun anAmountInYardsIsReadBackInEveryLanguage() {
        for (tag in listOf("en", "de", "ar-EG")) {
            val locale = Locale.forLanguageTag(tag)
            for (cm in listOf(0.0, 91.44, 148.59, 11.43)) assertEquals(tag, cm, Lengths.parseAmount(amountInput(cm, null, locale, LengthUnits.INCHES), null, LengthUnits.INCHES))
        }
        assertEquals(listOf("1 5/8", "1,64"), listOf(148.59, 150.0).map { amountInput(it, null, Locale.GERMAN, LengthUnits.INCHES) })
        assertEquals("29 3/8", measurementInput(74.5, Locale.GERMAN, LengthUnits.INCHES))
    }
}
