package at.mtr.sewfar.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.NotionKind

/** The app's current locale (follows the phone or the per-app language setting). */
val currentLocale: Locale
    @Composable @ReadOnlyComposable
    get() = LocalConfiguration.current.locales[0]

/** Localized medium date, e.g. "23 Nov 2026" / "23.11.2026". Never use fixed patterns (SPEC 1). */
@Composable
@ReadOnlyComposable
fun LocalDate.format(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(currentLocale))

/**
 * The purchases' currency (SPEC 4.3): the chosen [code], else the phone's region's (the system locale: the app's own
 * language "de"/"en" has no region), else EUR.
 */
fun currencyOf(code: String?): Currency =
    code?.let { runCatching { Currency.getInstance(it) }.getOrNull() }
        ?: runCatching { Currency.getInstance(Resources.getSystem().configuration.locales[0]) }.getOrNull()
        ?: Currency.getInstance("EUR")

/** "18,50 €" / "€18.50": hundredths of [currency] in the locale's format; never rounded to whole yen etc. */
fun formatMoney(cents: Long, currency: Currency, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply { this.currency = currency; maximumFractionDigits = 2 }.format(BigDecimal.valueOf(cents, 2))

/** The units lengths are shown and typed in (SPEC 9); provided once, around the whole app. */
val LocalUnits = staticCompositionLocalOf { LengthUnits.METRIC }

/** The [chosen] units, else the phone's region's (SPEC 9), like [currencyOf]. */
fun unitsOf(chosen: LengthUnits?): LengthUnits = LengthUnits.of(chosen, Resources.getSystem().configuration.locales[0].country)

/** The unit of an amount that is a length: "m" or "yd". */
@get:StringRes
val LengthUnits.amountUnit: Int get() = if (this == LengthUnits.INCHES) R.string.unit_yd else R.string.unit_m

/** The unit of every other length: "cm" or "in". */
@get:StringRes
val LengthUnits.unit: Int get() = if (this == LengthUnits.INCHES) R.string.unit_in else R.string.unit_cm

/** A length stored in cm shown with up to two decimals (SPEC 4.4), "1.5 m" / "1,5 m", or in yards as a fraction if it is an exact eighth: "1 5/8 yd". */
fun formatLength(res: Resources, cm: Double, units: LengthUnits): String {
    val number = NumberFormat.getNumberInstance(res.configuration.locales[0]).apply { maximumFractionDigits = 2; isGroupingUsed = false }
    val text = if (units == LengthUnits.INCHES) yards(cm).let { LengthUnits.exactFraction(it, 8) ?: number.format(it) } else number.format(cm / 100.0)
    return "$text ${res.getString(units.amountUnit)}"
}

private fun yards(cm: Double) = cm / LengthUnits.CmPerYard

/** An amount of a fabric ([kind] null) or notion in its unit (SPEC 4.5): "1.5 m" or "8 pcs". The only place that decides it. */
fun formatAmount(res: Resources, amount: Double, kind: NotionKind?, units: LengthUnits): String =
    if (kind?.inPieces == true) amount.toInt().let { res.getQuantityString(R.plurals.amount_pieces, it, it) } else formatLength(res, amount, units)

@Composable
fun formatAmount(amount: Double, kind: NotionKind?): String = formatAmount(LocalResources.current, amount, kind, LocalUnits.current)

/** The editable form of [formatAmount], which [at.mtr.sewfar.domain.Lengths.parseAmount] reads. An untouched field keeps the stored amount, as this may be rounded. */
fun amountInput(amount: Double, kind: NotionKind?, locale: Locale, units: LengthUnits): String = when {
    kind?.inPieces == true -> amount.toInt().toString()
    units == LengthUnits.INCHES -> yards(amount).let { LengthUnits.exactFraction(it, 8) ?: decimalInput(it, locale) }
    else -> decimalInput(amount / 100, locale)
}

private fun decimalInput(value: Double, locale: Locale) = numberInput(value.toBigDecimal().setScale(2, RoundingMode.HALF_EVEN), locale)

/** A fabric's width: "150 cm" or, to the nearest inch, "59 in" (SPEC 4.4). */
fun formatWidth(res: Resources, cm: Int, units: LengthUnits): String = "${units.width(cm)} ${res.getString(units.unit)}"

/** "74,5" / "74.5" by locale, no trailing ",0", or to the nearest 1/8 in: "29 3/8" (SPEC 4.2). */
fun formatMeasurement(cm: Double, units: LengthUnits): String =
    if (units == LengthUnits.INCHES) LengthUnits.fraction(cm / LengthUnits.CmPerInch, 8) else DecimalFormat("0.#").format(cm)

/** The editable form of a body measurement: exact in cm; in inches as shown, so only an untouched field keeps the stored value. */
fun measurementInput(cm: Double, locale: Locale, units: LengthUnits): String =
    if (units == LengthUnits.INCHES) formatMeasurement(cm, units) else numberInput(cm.toBigDecimal(), locale)

/** A length of a tool as typed or worked out, in [units] (SPEC 11): up to two decimals, so a 0.75 cm seam allowance stays 0.75, or a fraction. */
fun formatTool(res: Resources, length: Double, units: LengthUnits): String =
    (if (units == LengthUnits.INCHES) LengthUnits.exactFraction(length, 16) else null).let { it ?: DecimalFormat("0.##").format(length) } + " " + res.getString(units.unit)

/** The exact [value] for a form field (SPEC 2): plain digits even where the phone writes others, as the parsers read only those. */
fun numberInput(value: BigDecimal, locale: Locale): String =
    value.stripTrailingZeros().toPlainString().replace('.', inputSeparator(locale))

/** The decimal separator of a form field: the locale's if it is a comma, else a dot. */
fun inputSeparator(locale: Locale): Char = if (DecimalFormatSymbols.getInstance(locale).decimalSeparator == ',') ',' else '.'
