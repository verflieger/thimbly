package at.mtr.sewfar.ui.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.Bands
import at.mtr.sewfar.domain.ButtonSpacing
import at.mtr.sewfar.domain.CircleSkirt
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.contentWidth
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.FractionChips
import at.mtr.sewfar.ui.common.LocalUnits
import at.mtr.sewfar.ui.common.formatTool
import at.mtr.sewfar.ui.common.unit
import at.mtr.sewfar.ui.common.numberInput
import java.text.DecimalFormat

/** One tool: its name and, in the list, one line on what it works out (SPEC 11). */
enum class Tool(@param:StringRes val title: Int, @param:StringRes val line: Int) {
    BAND(R.string.band_title, R.string.band_line),
    SKIRT(R.string.skirt_title, R.string.skirt_line),
    BUTTONS(R.string.buttons_title, R.string.buttons_line),
}

/** Tools (SPEC 11): standalone helpers that store nothing, one row per tool; a tap opens its page. */
@Composable
fun ToolsScreen(onBack: () -> Unit, onOpen: (Tool) -> Unit) {
    ToolsScaffold(R.string.tools_title, onBack) { modifier ->
        Column(modifier.padding(bottom = 16.dp)) {
            Tool.entries.forEach { tool ->
                ListItem(
                    headlineContent = { Text(stringResource(tool.title)) },
                    supportingContent = { Text(stringResource(tool.line)) },
                    modifier = Modifier.clickable { onOpen(tool) }.testTag("tool-$tool"),
                )
            }
        }
    }
}

/** The page of one [tool] (SPEC 11). */
@Composable
fun ToolScreen(tool: Tool, onBack: () -> Unit) {
    ToolsScaffold(tool.title, onBack) { modifier ->
        Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (tool) {
                Tool.BAND -> BandCalculator()
                Tool.SKIRT -> CircleSkirtCalculator()
                Tool.BUTTONS -> ButtonSpacingCalculator()
            }
        }
    }
}

/** Title, back and a scrolling page; [content] gets the page's modifier. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsScaffold(@StringRes title: Int, onBack: () -> Unit, content: @Composable (Modifier) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding -> content(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).contentWidth()) }
}

/** SPEC 11.1: neckline × percentage + 2 × seam allowance, updated while typing; nothing is remembered. */
@Composable
private fun BandCalculator() {
    var neckline by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale
    var percent by rememberSaveable { mutableStateOf(numberInput(Bands.DefaultPercent.toBigDecimal(), locale)) }
    val units = LocalUnits.current
    var seam by rememberSaveable {
        mutableStateOf(
            if (units == LengthUnits.INCHES) LengthUnits.fraction(Bands.DefaultSeamAllowanceInches, 8)
            else numberInput(Bands.DefaultSeamAllowanceCm.toBigDecimal(), locale),
        )
    }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val n = units.readTool(neckline, Bands.NecklineRange)
    val p = Bands.parse(percent, Bands.PercentRange)
    val s = units.readTool(seam, Bands.SeamAllowanceRange)
    LengthField(neckline, { neckline = it }, R.string.band_neckline, "bandNeckline", n, R.string.band_neckline_hint)
    Row(verticalAlignment = Alignment.Bottom) {
        LabeledTextField(
            percent, { percent = it }, stringResource(R.string.band_percent), Modifier.weight(1f),
            fieldModifier = Modifier.testTag("bandPercent"), suffix = "%", keyboardOptions = Decimal, isError = p == null,
        )
        IconButton(onClick = { showInfo = true }, modifier = Modifier.testTag("bandInfo")) {
            Icon(Icons.Outlined.Info, stringResource(R.string.band_percent_info_label))
        }
    }
    LengthField(seam, { seam = it }, R.string.band_seam_allowance, "bandSeam", s, keyboardOptions = LastDecimal, mayBeEmpty = false)
    val length = if (n != null && p != null && s != null) Bands.cutLength(n, p, s, units) else null
    Result(R.string.band_result, length, "bandResult") { stringResource(R.string.band_formula, shown(n!!), DecimalFormat("0.##").format(p!!), shown(s!!)) }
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
    val units = LocalUnits.current
    val lengthFocus = remember { FocusRequester() } // "down" would be a chip
    val w = units.readTool(waist, CircleSkirt.WaistRange)
    val l = units.readTool(length, CircleSkirt.LengthRange)
    LengthField(waist, { waist = it }, R.string.skirt_waist, "skirtWaist", w, R.string.skirt_hint, onNext = { lengthFocus.requestFocus() })
    ChipChoice(null, CircleSkirt.entries, circle, { if (it == CircleSkirt.FULL) R.string.skirt_full else R.string.skirt_half }, "skirt") { circle = it }
    LengthField(length, { length = it }, R.string.skirt_length, "skirtLength", l, keyboardOptions = LastDecimal, modifier = Modifier.focusRequester(lengthFocus))
    val radius = w?.let { circle.waistRadius(it, units) }
    val waistLine = SkirtLine(MaterialTheme.colorScheme.primary, dashed = false)
    val hemLine = SkirtLine(MaterialTheme.colorScheme.secondary, dashed = true)
    Result(R.string.skirt_waist_radius, radius, "skirtWaistRadius", waistLine) {
        stringResource(if (circle == CircleSkirt.FULL) R.string.skirt_formula_full else R.string.skirt_formula_half, shown(w!!))
    }
    Result(R.string.skirt_hem_radius, if (w != null && l != null) circle.hemRadius(w, l, units) else null, "skirtHemRadius", hemLine) {
        stringResource(R.string.skirt_formula_hem, shown(radius!!), shown(l!!))
    }
    SkirtDrawing(circle, waistLine, hemLine)
    Text(stringResource(if (circle == CircleSkirt.FULL) R.string.skirt_fold_full else R.string.skirt_fold_half))
}

/** How a radius is drawn, in the drawing and in front of its result; the dashes tell the two apart without colour. */
private class SkirtLine(private val color: Color, private val dashed: Boolean) {
    fun draw(scope: DrawScope, from: Offset, to: Offset) = with(scope) {
        val dashes = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
        drawLine(color, from, to, strokeWidth = 3.dp.toPx(), pathEffect = dashes)
    }
}

/**
 * SPEC 11.2: the folded fabric with the quarter ring to cut and both radii from its corner, in fixed proportions. The
 * top edge is always a fold, the left edge only for the full circle.
 */
@Composable
private fun SkirtDrawing(circle: CircleSkirt, waistLine: SkirtLine, hemLine: SkirtLine) {
    val full = circle == CircleSkirt.FULL
    val description = stringResource(if (full) R.string.skirt_drawing_full else R.string.skirt_drawing_half)
    val colors = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.labelLarge
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("skirtDrawing")
            .clearAndSetSemantics { contentDescription = description; role = Role.Image },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.skirt_edge_fold), style = label)
        Box {
            Canvas(Modifier.size(170.dp)) {
                val thin = 2.dp.toPx()
                val fold = 6.dp.toPx()
                val corner = Offset.Zero
                val outer = size.width * 0.92f
                val inner = outer / 3
                drawRect(colors.surfaceContainerLow)
                clipRect {
                    drawCircle(colors.surfaceContainerHighest, outer, corner)
                    drawCircle(colors.surfaceContainerLow, inner, corner)
                    for (radius in listOf(inner, outer)) drawCircle(colors.outline, radius, corner, style = Stroke(thin))
                }
                drawRect(colors.outline, style = Stroke(thin))
                drawLine(colors.onSurfaceVariant, corner, Offset(size.width, 0f), fold)
                if (full) drawLine(colors.onSurfaceVariant, corner, Offset(0f, size.height), fold)
                // 65° and 35° below the top edge, well away from both edges and from each other.
                waistLine.draw(this, corner, Offset(0.423f, 0.906f) * inner)
                hemLine.draw(this, corner, Offset(0.819f, 0.574f) * outer)
                // Wider than a fold, so it stands out where two of them meet.
                drawCircle(colors.onSurface, 7.dp.toPx(), corner)
            }
            // Reads upwards, left of the edge; it takes no width, so the square stays in the middle.
            Text(
                stringResource(if (full) R.string.skirt_edge_fold else R.string.skirt_edge_open), style = label,
                modifier = Modifier.align(AbsoluteAlignment.CenterLeft).layout { text, _ ->
                    val placed = text.measure(Constraints())
                    layout(0, placed.width) {
                        placed.place(-(placed.width + placed.height) / 2 - 8.dp.roundToPx(), (placed.width - placed.height) / 2)
                    }
                }.rotate(-90f),
            )
        }
    }
}

/** SPEC 11.3: the gap between the middles of two buttons. */
@Composable
private fun ButtonSpacingCalculator() {
    var distance by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    val units = LocalUnits.current
    val d = units.readTool(distance, ButtonSpacing.DistanceRange)
    val c = ButtonSpacing.parseCount(count)
    LengthField(distance, { distance = it }, R.string.buttons_distance, "buttonsDistance", d, R.string.buttons_hint)
    LabeledTextField(
        count, { count = it }, stringResource(R.string.buttons_count), fieldModifier = Modifier.testTag("buttonsCount"),
        keyboardOptions = LastDecimal.copy(keyboardType = KeyboardType.Number), isError = count.isNotBlank() && c == null,
    )
    Result(R.string.buttons_result, if (d != null && c != null) ButtonSpacing.gap(d, c, units) else null, "buttonsResult") {
        stringResource(R.string.buttons_formula, shown(d!!), c!!)
    }
}

/** SPEC 11: Next goes to the field below, Done on a tool's last field closes the keyboard. */
private val Decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
private val LastDecimal = Decimal.copy(imeAction = ImeAction.Done)

/** A length in cm or inches; [parsed] is [value] read, null = not a number in range. */
@Composable
private fun LengthField(
    value: String, onChange: (String) -> Unit, @StringRes label: Int, tag: String, parsed: Double?, @StringRes hint: Int? = null,
    keyboardOptions: KeyboardOptions = Decimal, modifier: Modifier = Modifier, onNext: (() -> Unit)? = null,
    /** Empty is not wrong yet, only unfinished. */
    mayBeEmpty: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    LabeledTextField(
        value, onChange, stringResource(label),
        fieldModifier = modifier.onFocusChanged { focused = it.isFocused }.testTag(tag), suffix = stringResource(LocalUnits.current.unit), keyboardOptions = keyboardOptions,
        supportingText = hint?.let { stringResource(it) },
        isError = parsed == null && !(mayBeEmpty && value.isBlank()),
        onNext = onNext,
    )
    if (focused) FractionChips(value, onChange)
}

/** "Cut length: 33.5 cm" with its [formula] below, or "–" while a value is missing or wrong; [line] = its line in the drawing. */
@Composable
private fun Result(@StringRes text: Int, length: Double?, tag: String, line: SkirtLine? = null, formula: @Composable () -> String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (line != null) Canvas(Modifier.size(26.dp, 3.dp)) { line.draw(this, Offset(0f, center.y), Offset(size.width, center.y)) }
        Column {
            Text(
                stringResource(text, length?.let { shown(it) } ?: "–"),
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag(tag),
            )
            if (length != null) Text(formula(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An entered or worked-out length with its unit. */
@Composable
private fun shown(length: Double): String = formatTool(LocalResources.current, length, LocalUnits.current)
