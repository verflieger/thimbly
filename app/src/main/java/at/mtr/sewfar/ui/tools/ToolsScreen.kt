package at.mtr.sewfar.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).contentWidth().padding(16.dp)) {
            BandCalculator()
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
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.band_title), style = MaterialTheme.typography.titleMedium)
            LabeledTextField(
                neckline, { neckline = it }, stringResource(R.string.band_neckline),
                fieldModifier = Modifier.testTag("bandNeckline"), suffix = cm, keyboardOptions = decimal,
                supportingText = stringResource(R.string.band_neckline_hint),
                // Empty is not wrong yet, only unfinished.
                isError = neckline.isNotBlank() && n == null,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                LabeledTextField(
                    percent, { percent = it }, stringResource(R.string.band_percent), Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("bandPercent"), suffix = "%", keyboardOptions = decimal, isError = p == null,
                )
                IconButton(onClick = { showInfo = true }, modifier = Modifier.testTag("bandInfo")) {
                    Icon(Icons.Outlined.Info, stringResource(R.string.band_percent_info_label))
                }
            }
            LabeledTextField(
                seam, { seam = it }, stringResource(R.string.band_seam_allowance),
                fieldModifier = Modifier.testTag("bandSeam"), suffix = cm, keyboardOptions = decimal, isError = s == null,
            )
            val length = if (n != null && p != null && s != null) Bands.cutLength(n, p, s) else null
            Text(
                stringResource(R.string.band_result, length?.let { "${formatCm(it)} $cm" } ?: "–"),
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("bandResult"),
            )
            if (length != null) {
                Text(
                    stringResource(R.string.band_formula, input(n!!), input(p!!), input(s!!)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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

/** An entered value as typed: up to two decimals, so a 0.75 cm seam allowance stays 0.75 (not 0.8 like [formatCm]). */
private fun input(value: Double): String = DecimalFormat("0.##").format(value)
