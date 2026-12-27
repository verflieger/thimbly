package at.mtr.sewfar.domain

import kotlin.math.roundToLong

/** Band calculator (SPEC 11.1): how long to cut a neckband, which is sewn on stretched. */
object Bands {
    const val DefaultPercent = 75.0
    const val DefaultSeamAllowanceCm = 1.0
    const val DefaultSeamAllowanceInches = 0.375

    /** A number with a comma or a dot, if it lies in [range]; else null. */
    fun parse(text: String, range: ClosedFloatingPointRange<Double>): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in range }

    // In cm; LengthUnits.readTool turns them into inches.
    val NecklineRange = 1.0..300.0
    val PercentRange = 50.0..100.0
    val SeamAllowanceRange = 0.0..5.0

    /** Neckline × percentage + 2 × seam allowance (both ends of the ring), in their unit, rounded once ([LengthUnits.roundTool]). */
    fun cutLength(neckline: Double, percent: Double, seamAllowance: Double, units: LengthUnits): Double =
        units.roundTool(neckline * percent / 100 + 2 * seamAllowance)
}

/** Rounded to 0.1 cm, like every metric result of the tools (SPEC 11). */
internal fun roundCm(cm: Double): Double = (cm * 10).roundToLong() / 10.0
