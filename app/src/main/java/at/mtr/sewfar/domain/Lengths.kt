package at.mtr.sewfar.domain

/** Amounts and widths of fabrics and notions (SPEC 4.4, 4.5), stored in whole centimetres or pieces. */
object Lengths {
    /** The largest number [parseWhole] reads: 6 digits. */
    const val MaxWhole = 999_999

    /** "1,5" / "1.50" / "2" metres → cm; null if not a length (blank, negative, more than two decimals). */
    fun parseMetres(text: String): Int? = Money.parseCents(text)?.toInt()

    /** An amount typed for a fabric ([kind] null) or notion: whole pieces or metres → cm, whichever its kind counts in. */
    fun parseAmount(text: String, kind: NotionKind?): Int? = if (kind?.inPieces == true) parseWhole(text) else parseMetres(text)

    /** A whole number such as a width in cm or a weight in g/m²; null if blank, negative or not a number. */
    fun parseWhole(text: String): Int? = text.trim().takeIf { it.length <= 6 }?.toIntOrNull()?.takeIf { it >= 0 }
}
