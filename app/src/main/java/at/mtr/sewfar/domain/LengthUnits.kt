package at.mtr.sewfar.domain

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * How lengths are shown and typed (SPEC 9); they are always stored in cm. Everything that depends on the unit is decided here,
 * its texts in `ui/common/Formatting.kt`. Stored by name in the settings and the backup.
 */
enum class LengthUnits {
    /** Amounts in m, everything else in cm. */
    METRIC,

    /** Amounts in yards, everything else in inches. */
    INCHES;

    /** A typed amount → cm; null if it is none. */
    fun readAmount(text: String): Double? = when (this) {
        METRIC -> Lengths.parseMetres(text)
        INCHES -> readInches(text)?.let { Lengths.round(it * CmPerYard) }
    }

    /** A typed body measurement → cm; null if it is none or not within 1 to 300 cm or 118 in (SPEC 4.2). */
    fun readMeasurement(text: String): Double? = when (this) {
        METRIC -> parseCm(text)
        INCHES -> readInches(text)?.takeIf { it in 1.0..118.0 }?.let { Lengths.round(it * CmPerInch) }
    }

    /** A typed width → whole cm; null if it is no whole number. Every whole inch comes back exactly. */
    fun readWidth(text: String): Int? = Lengths.parseWhole(text)?.let { if (this == INCHES) (it * CmPerInch).roundToInt() else it }

    /** A stored width in whole cm or inches. */
    fun width(cm: Int): Int = if (this == INCHES) (cm / CmPerInch).roundToInt() else cm

    /** A length typed in a tool, in this unit (SPEC 11): the tools never convert. [rangeCm] ends at a whole inch: 300 cm = 118 in. */
    fun readTool(text: String, rangeCm: ClosedFloatingPointRange<Double>): Double? =
        if (this == INCHES) readInches(text)?.takeIf { it in rangeCm.start..(rangeCm.endInclusive / CmPerInch).roundToInt().toDouble() } else Bands.parse(text, rangeCm)

    /** A tool's result, rounded once: to 0.1 cm or 1/16 in (SPEC 11). */
    fun roundTool(length: Double): Double = if (this == INCHES) (length * 16).roundToLong() / 16.0 else roundCm(length)

    companion object {
        const val CmPerInch = 2.54
        const val CmPerYard = 91.44

        /** Unicode's data (CLDR) lists only these regions with US units. */
        private val InchRegions = setOf("US", "LR")

        /** The [chosen] units, else those of the phone's [region] (SPEC 9). */
        fun of(chosen: LengthUnits?, region: String): LengthUnits = chosen ?: if (region in InchRegions) INCHES else METRIC

        private val Number = Regex("""(\d{1,7})(?:[.,](\d{1,3}))?""")
        private val Fraction = Regex("""(?:(\d{1,7})\s+)?(\d{1,2})/(\d{1,2})""")

        /** Keyboards offer these on a held digit: "1⅝" is read as "1 5/8". */
        private val Signs = mapOf('⅛' to "1/8", '¼' to "1/4", '⅜' to "3/8", '½' to "1/2", '⅝' to "5/8", '¾' to "3/4", '⅞' to "7/8")

        private fun plain(text: String) = Signs.entries.fold(text) { t, (sign, fraction) -> t.replace(sign.toString(), " $fraction") }.trim()

        /**
         * "1 5/8", "5/8", "1⅝", "1.625" or "1,625" (up to three decimals); null if it is none. A fraction must be below 1, so a
         * forgotten space ("15/8") is not taken for 1 7/8.
         */
        fun readInches(text: String): Double? {
            val t = plain(text)
            Number.matchEntire(t)?.let { return t.replace(',', '.').toDouble() }
            val (whole, top, bottom) = (Fraction.matchEntire(t) ?: return null).destructured
            val (n, d) = top.toInt() to bottom.toInt()
            return if (n in 1 until d) (whole.toIntOrNull() ?: 0) + n.toDouble() / d else null
        }

        /** "1 5/8", "5/8" or "2": [value] to the nearest 1/[steps] (a power of two), in lowest terms. */
        fun fraction(value: Double, steps: Int): String {
            val total = (value * steps).roundToLong()
            var n = total % steps
            var d = steps
            while (n != 0L && n % 2 == 0L) { n /= 2; d /= 2 }
            val whole = total / steps
            return if (n == 0L) "$whole" else if (whole == 0L) "$n/$d" else "$whole $n/$d"
        }

        /** [fraction], but null if [value] is not one to two decimals, so that a metric amount isn't shown as more or less than it is. */
        fun exactFraction(value: Double, steps: Int): String? =
            fraction(value, steps).takeIf { abs(value - (value * steps).roundToLong() / steps.toDouble()) < 0.005 }

        /** The fractions to tap below a field (SPEC 2). */
        val Eighths = (1..7).map { fraction(it / 8.0, 8) }

        /** The one of [Eighths] in [text], typed as a fraction or as decimals; null without one. */
        fun eighthIn(text: String): String? = readInches(text)?.let { fraction(it % 1, 8).takeIf { f -> f in Eighths && it % 1 * 8 % 1 == 0.0 } }

        /** [text] after a tap on [eighth]: it replaces the fraction or decimals, a tap on the one already there removes it. */
        fun tapEighth(text: String, eighth: String): String {
            // Digits before a "/" belong to a fraction.
            val whole = Regex("""^\d+(?![\d/])""").find(plain(text))?.value?.takeIf { it.trimStart('0').isNotEmpty() }.orEmpty()
            return if (eighthIn(text) == eighth) whole else "$whole $eighth".trim()
        }
    }
}
