package at.mtr.sewfar.domain

import kotlin.math.roundToLong

/** Band calculator (SPEC 11.1): how long to cut a neckband, which is sewn on stretched. */
object Bands {
    const val DefaultPercent = 75.0
    const val DefaultSeamAllowanceCm = 1.0

    /** A number with a comma or a dot, if it lies in [range]; else null. */
    fun parse(text: String, range: ClosedFloatingPointRange<Double>): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in range }

    val NecklineRange = 1.0..300.0
    val PercentRange = 50.0..100.0
    val SeamAllowanceRange = 0.0..5.0

    /** Neckline × percentage + 2 × seam allowance (both ends of the ring), rounded to 0.1 cm. */
    fun cutLength(necklineCm: Double, percent: Double, seamAllowanceCm: Double): Double =
        roundCm(necklineCm * percent / 100 + 2 * seamAllowanceCm)
}

/** Rounded to 0.1 cm, like every result of the tools (SPEC 11). */
internal fun roundCm(cm: Double): Double = (cm * 10).roundToLong() / 10.0
