package at.mtr.sewfar.domain

import kotlin.math.PI

/** Circle skirt (SPEC 11.2): the radii of the waist cut-out and the hem. */
enum class CircleSkirt(private val angle: Double) {
    FULL(2 * PI),
    HALF(PI);

    /** Rounded to 0.1 cm. */
    fun waistRadius(waistCm: Double): Double = roundCm(waistCm / angle)

    /** Waist radius + length, rounded to 0.1 cm. */
    fun hemRadius(waistCm: Double, lengthCm: Double): Double = roundCm(waistCm / angle + lengthCm)

    companion object {
        val WaistRange = 1.0..300.0
        val LengthRange = 1.0..200.0
    }
}
