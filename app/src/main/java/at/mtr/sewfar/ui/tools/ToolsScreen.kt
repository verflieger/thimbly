package at.mtr.sewfar.ui.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.Bands
import at.mtr.sewfar.domain.ButtonSpacing
import at.mtr.sewfar.domain.CircleSkirt
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.contentWidth
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatCm
import at.mtr.sewfar.ui.common.numberInput
import java.text.DecimalFormat

/** Tools (SPEC 11): standalone helpers that store nothing, one card per tool. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tools_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).contentWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BandCalculator()
            CircleSkirtCalculator()
            ButtonSpacingCalculator()
        }
    }
}

/** SPEC 11.1: neckline × percentage + 2 × seam allowance, updated while typing; nothing is remembered. */
@Composable
private fun BandCalculator() {
    var neckline by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale
    var percent by rememberSaveable { mutableStateOf(numberInput(Bands.DefaultPercent.toBigDecimal(), locale)) }
    var seam by rememberSaveable { mutableStateOf(numberInput(Bands.DefaultSeamAllowanceCm.toBigDecimal(), locale)) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val n = Bands.parse(neckline, Bands.NecklineRange)
    val p = Bands.parse(percent, Bands.PercentRange)
    val s = Bands.parse(seam, Bands.SeamAllowanceRange)
    val cm = stringResource(R.string.unit_cm)
    ToolCard(R.string.band_title) {
        CmField(neckline, { neckline = it }, R.string.band_neckline, "bandNeckline", n, R.string.band_neckline_hint)
        Row(verticalAlignment = Alignment.Bottom) {
            LabeledTextField(
                percent, { percent = it }, stringResource(R.string.band_percent), Modifier.weight(1f),
                fieldModifier = Modifier.testTag("bandPercent"), suffix = "%", keyboardOptions = Decimal, isError = p == null,
            )
            IconButton(onClick = { showInfo = true }, modifier = Modifier.testTag("bandInfo")) {
                Icon(Icons.Outlined.Info, stringResource(R.string.band_percent_info_label))
            }
        }
        LabeledTextField(
            seam, { seam = it }, stringResource(R.string.band_seam_allowance),
            fieldModifier = Modifier.testTag("bandSeam"), suffix = cm, keyboardOptions = Decimal, isError = s == null,
        )
        val length = if (n != null && p != null && s != null) Bands.cutLength(n, p, s) else null
        Result(R.string.band_result, length, "bandResult") { stringResource(R.string.band_formula, input(n!!), input(p!!), input(s!!)) }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.band_percent)) },
            text = { Text(stringResource(R.string.band_percent_info)) },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

/** SPEC 11.2: the radii of the waist cut-out and the hem. */
@Composable
private fun CircleSkirtCalculator() {
    var waist by rememberSaveable { mutableStateOf("") }
    var circle by rememberSaveable { mutableStateOf(CircleSkirt.FULL) }
    var length by rememberSaveable { mutableStateOf("") }
    val w = Bands.parse(waist, CircleSkirt.WaistRange)
    val l = Bands.parse(length, CircleSkirt.LengthRange)
    ToolCard(R.string.skirt_title) {
        CmField(waist, { waist = it }, R.string.skirt_waist, "skirtWaist", w, R.string.skirt_hint)
        ChipChoice(null, CircleSkirt.entries, circle, { if (it == CircleSkirt.FULL) R.string.skirt_full else R.string.skirt_half }, "skirt") { circle = it }
        CmField(length, { length = it }, R.string.skirt_length, "skirtLength", l)
        val radius = w?.let(circle::waistRadius)
        Result(R.string.skirt_waist_radius, radius, "skirtWaistRadius") {
            stringResource(if (circle == CircleSkirt.FULL) R.string.skirt_formula_full else R.string.skirt_formula_half, input(w!!))
        }
        Result(R.string.skirt_hem_radius, if (w != null && l != null) circle.hemRadius(w, l) else null, "skirtHemRadius") {
            stringResource(R.string.skirt_formula_hem, input(radius!!), input(l!!))
        }
    }
}

/** SPEC 11.3: the gap between the middles of two buttons. */
@Composable
private fun ButtonSpacingCalculator() {
    var distance by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    val d = Bands.parse(distance, ButtonSpacing.DistanceRange)
    val c = ButtonSpacing.parseCount(count)
    ToolCard(R.string.buttons_title) {
        CmField(distance, { distance = it }, R.string.buttons_distance, "buttonsDistance", d, R.string.buttons_hint)
        LabeledTextField(
            count, { count = it }, stringResource(R.string.buttons_count), fieldModifier = Modifier.testTag("buttonsCount"),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = count.isNotBlank() && c == null,
        )
        Result(R.string.buttons_result, if (d != null && c != null) ButtonSpacing.gap(d, c) else null, "buttonsResult") {
            stringResource(R.string.buttons_formula, input(d!!), c!!)
        }
    }
}

private val Decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

@Composable
private fun ToolCard(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** A length that starts empty; [parsed] is [value] read, null = not a number in range. */
@Composable
private fun CmField(value: String, onChange: (String) -> Unit, @StringRes label: Int, tag: String, parsed: Double?, @StringRes hint: Int? = null) {
    LabeledTextField(
        value, onChange, stringResource(label),
        fieldModifier = Modifier.testTag(tag), suffix = stringResource(R.string.unit_cm), keyboardOptions = Decimal,
        supportingText = hint?.let { stringResource(it) },
        // Empty is not wrong yet, only unfinished.
        isError = value.isNotBlank() && parsed == null,
    )
}

/** "Cut length: 33.5 cm" with its [formula] below, or "–" while a value is missing or wrong. */
@Composable
private fun Result(@StringRes text: Int, cm: Double?, tag: String, formula: @Composable () -> String) {
    Column {
        Text(
            stringResource(text, cm?.let { "${formatCm(it)} ${stringResource(R.string.unit_cm)}" } ?: "–"),
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag(tag),
        )
        if (cm != null) Text(formula(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** An entered value as typed: up to two decimals, so a 0.75 cm seam allowance stays 0.75 (not 0.8 like [formatCm]). */
private fun input(value: Double): String = DecimalFormat("0.##").format(value)
