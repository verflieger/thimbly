package at.mtr.sewfar.domain

/** Fabric lengths and widths (SPEC 4.4), stored in whole centimetres. */
object Lengths {
    /** "1,5" / "1.50" / "2" metres → cm; null if not a length (blank, negative, more than two decimals). */
    fun parseMetres(text: String): Int? = Money.parseCents(text)?.toInt()

    /** A whole number such as a width in cm or a weight in g/m²; null if blank, negative or not a number. */
    fun parseWhole(text: String): Int? = text.trim().takeIf { it.length <= 6 }?.toIntOrNull()?.takeIf { it >= 0 }
}
