package at.mtr.sewfar.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** Amounts of fabrics and notions (SPEC 4.4, 4.5), stored in cm or whole pieces, and whole numbers. [LengthUnits] reads and shows lengths. */
object Lengths {
    /** The largest number [parseWhole] reads: 6 digits. */
    const val MaxWhole = 999_999

    /** To 0.01 cm, the finest step of an amount: exact for 1/8 yd, and it removes what a sum of decimals is off by (SPEC 4.4). */
    fun round(cm: Double): Double = (cm * 100).roundToLong() / 100.0

    /**
     * What is left of an amount, [round]ed; up to 0.5 cm more or less than nothing is nothing (SPEC 4.4). 1.5 m shows as 1.64 yd, and using
     * that up leaves 0.04 cm. Whole centimetres and pieces are never that close to 0.
     */
    fun left(cm: Double): Double = round(cm).let { if (abs(it) <= 0.5) 0.0 else it }

    /** "1,5" / "1.50" / "2" metres → cm; null if not a length (blank, negative, more than two decimals). */
    fun parseMetres(text: String): Double? = Money.parseCents(text)?.toDouble()

    /** An amount typed for a fabric ([kind] null) or notion: whole pieces, or a length in [units] → cm, whichever its kind counts in. */
    fun parseAmount(text: String, kind: NotionKind?, units: LengthUnits): Double? =
        if (kind?.inPieces == true) parseWhole(text)?.toDouble() else units.readAmount(text)

    /** A whole number such as a width in cm or a weight in g/m²; null if blank, negative or not a number. */
    fun parseWhole(text: String): Int? = text.trim().takeIf { it.length <= 6 }?.toIntOrNull()?.takeIf { it >= 0 }
}
