package at.mtr.sewfar.domain

import kotlin.math.PI

/** Circle skirt (SPEC 11.2): the radii of the waist cut-out and the hem. */
enum class CircleSkirt(private val angle: Double) {
    FULL(2 * PI),
    HALF(PI);

    /** In the unit of [waist], rounded once ([LengthUnits.roundTool]). */
    fun waistRadius(waist: Double, units: LengthUnits): Double = units.roundTool(waist / angle)

    /** Waist radius + length, rounded once. */
    fun hemRadius(waist: Double, length: Double, units: LengthUnits): Double = units.roundTool(waist / angle + length)

    companion object {
        val WaistRange = 1.0..300.0
        val LengthRange = 1.0..200.0
    }
}
