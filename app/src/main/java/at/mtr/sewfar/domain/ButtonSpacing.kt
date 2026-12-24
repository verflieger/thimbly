package at.mtr.sewfar.domain

/** Button spacing (SPEC 11.3): the gap from the middle of one button to the middle of the next. */
object ButtonSpacing {
    val DistanceRange = 1.0..300.0

    /** A whole number of buttons from 2 to 100; else null. */
    fun parseCount(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 2..100 }

    /** Rounded to 0.1 cm. */
    fun gap(distanceCm: Double, count: Int): Double = roundCm(distanceCm / (count - 1))
}
