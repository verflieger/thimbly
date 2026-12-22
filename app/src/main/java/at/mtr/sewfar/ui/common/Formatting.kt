package at.mtr.sewfar.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.R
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

/** A length stored in cm shown in metres with up to two decimals (SPEC 4.4): "1.5 m" / "1,5 m". */
fun formatMetres(cm: Int, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(cm / 100.0) + " m"

/** An amount of a fabric ([kind] null) or notion in its unit (SPEC 4.5): "1.5 m" or "8 pcs". The only place that decides it. */
fun formatAmount(res: Resources, amount: Int, kind: NotionKind?): String =
    if (kind?.inPieces == true) res.getQuantityString(R.plurals.amount_pieces, amount, amount) else formatMetres(amount, res.configuration.locales[0])

@Composable
fun formatAmount(amount: Int, kind: NotionKind?): String = formatAmount(LocalResources.current, amount, kind)

/** The editable form of [formatAmount], which [at.mtr.sewfar.domain.Lengths.parseAmount] reads back. */
fun amountInput(amount: Int, kind: NotionKind?, locale: Locale): String = if (kind?.inPieces == true) amount.toString() else metresInput(amount, locale)

/** The editable form of a length in cm: "1.5" / "1,5", so [at.mtr.sewfar.domain.Lengths] reads it back. */
private fun metresInput(cm: Int, locale: Locale): String = numberInput(BigDecimal.valueOf(cm.toLong(), 2), locale)

/** The exact [value] for a form field (SPEC 2): plain digits even where the phone writes others, as the parsers read only those. */
fun numberInput(value: BigDecimal, locale: Locale): String =
    value.stripTrailingZeros().toPlainString().replace('.', inputSeparator(locale))

/** The decimal separator of a form field: the locale's if it is a comma, else a dot. */
fun inputSeparator(locale: Locale): Char = if (DecimalFormatSymbols.getInstance(locale).decimalSeparator == ',') ',' else '.'
