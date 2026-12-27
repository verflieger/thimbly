package at.mtr.sewfar.ui.library

import android.content.res.Resources
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.ui.common.AddButtonRoom
import at.mtr.sewfar.ui.common.PhotoGridCells
import at.mtr.sewfar.ui.common.DateField
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.formatMoney
import at.mtr.sewfar.ui.common.currencyOf
import at.mtr.sewfar.ui.photos.OwnerPhotos
import at.mtr.sewfar.ui.projects.NewProjectDialog
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Currency
import java.time.LocalDate
import at.mtr.sewfar.data.db.PurchaseEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.data.NewFabric
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Texture
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.res.pluralStringResource
import at.mtr.sewfar.ui.photos.SeveralPhotos
import at.mtr.sewfar.ui.photos.StagedThumbnail
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.coloursOf
import at.mtr.sewfar.domain.toggleColour
import at.mtr.sewfar.domain.enumOrNull
import at.mtr.sewfar.ui.common.EditButton
import at.mtr.sewfar.ui.common.EditableRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import kotlin.math.round
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.material.icons.Icons
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.Lengths
import at.mtr.sewfar.domain.Money
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.SearchText
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.ChoiceDialog
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.EditableValue
import at.mtr.sewfar.ui.common.EmptyState
import at.mtr.sewfar.ui.common.NothingFound
import at.mtr.sewfar.ui.common.rememberSearchGridState
import at.mtr.sewfar.ui.common.Field
import at.mtr.sewfar.ui.common.Form
import at.mtr.sewfar.ui.common.FormChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.FormField
import at.mtr.sewfar.ui.common.rememberField
import at.mtr.sewfar.ui.common.wrongNumber
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.PhotoTile
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatAmount
import at.mtr.sewfar.ui.common.formatWidth
import at.mtr.sewfar.ui.common.FractionChips
import at.mtr.sewfar.ui.common.LocalUnits
import at.mtr.sewfar.ui.common.amountUnit
import at.mtr.sewfar.ui.common.unit
import at.mtr.sewfar.ui.common.hint
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.amountInput
import at.mtr.sewfar.ui.photos.StagedPhotoField
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.ui.photos.PhotoNotes
import at.mtr.sewfar.ui.photos.rememberFormPhotos
import at.mtr.sewfar.ui.photos.PhotoStrip
import at.mtr.sewfar.ui.projects.typedLabel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

// ---- Stash of fabrics and notions (SPEC 4.4, 4.5) ----

/** The two halves of the stash and the texts that differ: a notion is a fabric with a kind (SPEC 4.5). */
enum class Stash(
    val icon: ImageVector,
    /** One record, and its section on a project. */
    @param:StringRes val one: Int, @param:StringRes val section: Int,
    @param:StringRes val new: Int, @param:StringRes val deleted: Int, @param:StringRes val empty: Int,
    /** The picker and the "Used" dialog on a project (SPEC 3.2). */
    @param:StringRes val choose: Int, @param:StringRes val pickerEmpty: Int, @param:StringRes val open: Int,
    /** Several photos at once in the "New …" form (SPEC 4.4). */
    @param:StringRes val batchHint: Int, @param:PluralsRes val batchTitle: Int, @param:StringRes val batchType: Int,
    @param:PluralsRes val batchDiscard: Int, @param:PluralsRes val batchAdded: Int,
) {
    FABRICS(
        Icons.Outlined.Texture, R.string.project_add_fabric, R.string.project_fabrics, R.string.fabric_new, R.string.fabric_deleted,
        R.string.fabrics_empty, R.string.picker_choose_fabric, R.string.picker_empty_fabric, R.string.fabric_link_open,
        R.string.fabrics_batch_hint, R.plurals.fabrics_batch_title, R.string.fabrics_batch_type, R.plurals.fabrics_batch_discard, R.plurals.fabrics_batch_added,
    ),
    NOTIONS(
        Icons.Outlined.Category, R.string.notion, R.string.notions, R.string.notion_new, R.string.notion_deleted,
        R.string.notions_empty, R.string.picker_choose_notion, R.string.picker_empty_notion, R.string.notion_open,
        R.string.notions_batch_hint, R.plurals.notions_batch_title, R.string.notions_batch_kind, R.plurals.notions_batch_discard, R.plurals.notions_batch_added,
    );

    companion object {
        fun of(kind: NotionKind?): Stash = if (kind == null) FABRICS else NOTIONS
    }
}

/** A fabric of the list: its cover (SPEC 3.5, oldest photo unless pinned) and what is left. */
data class FabricItem(val fabric: FabricWithUse, val coverPhotoId: String?)

/** How a fabric is made and of what, "Jersey · Cotton", or a notion's kind (Other says nothing); empty with none set (SPEC 4.4, 4.5). */
private fun kindWords(res: Resources, type: FabricType?, material: FabricMaterial?, kind: NotionKind?): String =
    listOfNotNull(type?.label, material?.label, kind?.takeIf { it != NotionKind.OTHER }?.label).joinToString(" · ", transform = res::getString)

/** "Blue/White/Red" from a stored `fabric.colour`, in the order tapped; empty with none (SPEC 4.4). */
fun colourWords(res: Resources, stored: String): String = coloursOf(stored).joinToString("/") { res.getString(it.label) }

/**
 * How a fabric is shown wherever a name would be (SPEC 4.4): its name, else "type · material · colours · pattern" from what
 * is set (plain and other leave the pattern out), else "Fabric". A notion ([kind], SPEC 4.5): "kind · size · colours" (other
 * left out), else "Notion". [colour] and [print] hold the stored names.
 */
fun fabricLabel(
    res: Resources, name: String, type: FabricType?, material: FabricMaterial?, colour: String, print: String, kind: NotionKind?, size: String,
): String = name.ifBlank {
    listOfNotNull(
        kindWords(res, type, material, kind).ifEmpty { null },
        size.ifBlank { null },
        colourWords(res, colour).ifEmpty { null },
        // "Plain" and "Other" say nothing a reader would miss.
        enumOrNull<FabricPattern>(print)?.takeIf { it != FabricPattern.PLAIN && it != FabricPattern.OTHER }?.let { res.getString(it.label) },
    ).joinToString(" · ").ifBlank { res.getString(Stash.of(kind).one) }
}

fun fabricLabel(res: Resources, f: FabricEntity): String =
    fabricLabel(res, f.name, f.type, f.material, f.colour, f.print, f.notionKind, f.size)

/** "1.8 m left" or "8 pcs left" (SPEC 4.4, 4.5), never below 0; null while no amount is known. */
fun leftLabel(res: Resources, remainingCm: Double?, kind: NotionKind?, units: LengthUnits): String? =
    remainingCm?.let { res.getString(R.string.fabric_left, formatAmount(res, maxOf(it, 0.0), kind, units)) }

/** What the search on home finds a project's fabric or notion by (SPEC 3.1); [string] reads a text in the app's language. */
fun linkedFabricWords(string: (Int) -> String, f: FabricEntity): List<String> = listOfNotNull(
    f.type?.label, f.material?.label, f.notionKind?.label, enumOrNull<FabricPattern>(f.print)?.label,
).plus(coloursOf(f.colour).map { it.label }).map(string) + listOf(f.name, f.size)

/** What the search of the stash and of a project's picker finds a fabric or notion by (SPEC 2, 4.4, 4.5). */
fun fabricWords(res: Resources, f: FabricEntity): List<String> = linkedFabricWords(res::getString, f) + listOf(f.composition, f.location)

/** A linked fabric or notion on a project (SPEC 3.2, 3.6): named "Name · Type · Material" or "Name · Kind", else its label, which says it already. */
fun linkedFabricTitle(res: Resources, f: FabricEntity): String =
    if (f.name.isBlank()) fabricLabel(res, f)
    else typedLabel(f.name, kindWords(res, f.type, f.material, f.notionKind))

/** What a swatch or tile shows for a fabric's colours (SPEC 4.4): equal vertical stripes, or the rainbow with multicolour among them; null = none. */
internal fun coloursFill(colours: List<FabricColour>): (DrawScope.() -> Unit)? = when {
    colours.isEmpty() -> null
    FabricColour.MULTICOLOUR in colours -> { { drawRect(Rainbow) } }
    // Plain rectangles, no gradient: a hard-edged one crashed the emulator's default renderer while scrolling. Each reaches to the
    // right edge under the next and starts on a whole pixel, so there is no gap or blurred edge.
    else -> { { colours.forEachIndexed { i, c -> drawRect(c.shade, Offset(round(size.width * i / colours.size), 0f)) } } }
}

private val Rainbow = Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))

private val FabricColour.shade: Color get() = when (this) {
    FabricColour.WHITE -> Color(0xFFFFFFFF)
    FabricColour.BEIGE -> Color(0xFFE8D9B5)
    FabricColour.BROWN -> Color(0xFF7B5236)
    FabricColour.GREY -> Color(0xFF9E9E9E)
    FabricColour.BLACK -> Color(0xFF212121)
    FabricColour.BLUE -> Color(0xFF2F6FD6)
    FabricColour.GREEN -> Color(0xFF3E9B4F)
    FabricColour.YELLOW -> Color(0xFFF5CF2E)
    FabricColour.ORANGE -> Color(0xFFF08A24)
    FabricColour.RED -> Color(0xFFD63A3A)
    FabricColour.PINK -> Color(0xFFF2A1C2)
    FabricColour.PURPLE -> Color(0xFF8A4FBF)
    FabricColour.MULTICOLOUR -> Color.Unspecified // drawn as the rainbow
}

/** A round swatch of one or more [colours] with an outline, so white shows on a light background; [selected] is for a single one. */
@Composable
private fun Swatch(colours: List<FabricColour>, size: Dp, selected: Boolean = false) {
    Box(
        Modifier.size(size).clip(CircleShape).drawBehind(coloursFill(colours) ?: {})
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(size / 2), tint = if (colours.first() in DarkSwatches) Color.White else Color.Black)
    }
}

private val DarkSwatches = setOf(FabricColour.BROWN, FabricColour.BLACK, FabricColour.BLUE, FabricColour.GREEN, FabricColour.RED, FabricColour.PURPLE)

/** A heading inside the kind menu (SPEC 4.5). */
@Composable
private fun MenuHeading(@StringRes text: Int) {
    Text(
        stringResource(text), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp).semantics { heading() },
    )
}

/** In a half-width field or its menu a word that doesn't fit at a large font breaks at a syllable, like `SectionLabel`. */
@Composable
private fun syllables() = LocalTextStyle.current.copy(hyphens = Hyphens.Auto)

/** One choice of a type, material or kind menu (SPEC 4.4, 4.5), with an optional [hint]; the chosen one has a check. */
@Composable
private fun MenuChoice(@StringRes label: Int, chosen: Boolean, tag: String, @StringRes hint: Int? = null, onPick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column {
                Text(stringResource(label), style = syllables())
                hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        trailingIcon = if (chosen) ({ Icon(Icons.Outlined.Check, null) }) else null,
        onClick = onPick,
        modifier = Modifier.semantics { selected = chosen }.testTag(tag),
    )
}

/** The type menu's items (SPEC 4.4): knits, wovens and the rest, split by dividers; a tap on the chosen one clears it. */
@Composable
private fun FabricTypeItems(selected: FabricType?, onPick: (FabricType?) -> Unit) {
    FabricType.entries.forEach { t ->
        if (t == FabricType.WOVEN || t == FabricType.INTERFACING) HorizontalDivider()
        MenuChoice(t.label, t == selected, "fabricTypeItem-${t.name}") { onPick(t.takeIf { it != selected }) }
    }
}

/** The material menu's items (SPEC 4.4); a tap on the chosen one clears it. */
@Composable
private fun FabricMaterialItems(selected: FabricMaterial?, onPick: (FabricMaterial?) -> Unit) {
    FabricMaterial.entries.forEach { m -> MenuChoice(m.label, m == selected, "materialItem-${m.name}") { onPick(m.takeIf { it != selected }) } }
}

/** "By the piece", "By the metre" or "By the yard" over the kinds counted so (SPEC 4.5). */
@StringRes
@Composable
private fun unitHeading(inPieces: Boolean): Int =
    if (inPieces) R.string.notion_by_piece else if (LocalUnits.current == LengthUnits.INCHES) R.string.notion_by_yard else R.string.notion_by_metre

/** The kind menu's items (SPEC 4.5), grouped by unit, some with a hint. */
@Composable
private fun NotionKindItems(selected: NotionKind?, onPick: (NotionKind) -> Unit) {
    listOf(true, false).forEach { inPieces ->
        if (!inPieces) HorizontalDivider()
        MenuHeading(unitHeading(inPieces))
        NotionKind.entries.filter { it.inPieces == inPieces }.forEach { k -> MenuChoice(k.label, k == selected, "notionKindItem-${k.name}", k.hint) { onPick(k) } }
    }
}

/**
 * "Fabric type", "Material" or "Kind" in the "New …" form (SPEC 4.4, 4.5): a field that opens the menu with [items]. A long value
 * wraps in a half-width field; what a [field] of the form needs stands below. TalkBack reads the label as the field's description, like `LabeledTextField`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuField(
    label: String, field: Field<*, *>?, @StringRes value: Int?, tag: String, modifier: Modifier = Modifier, items: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val menu = @Composable {
        SectionLabel(label, Modifier.clearAndSetSemantics {})
        ExposedDropdownMenuBox(open, { open = it }) {
            OutlinedTextField(
                value = value?.let { stringResource(it) }.orEmpty(), onValueChange = {}, readOnly = true,
                textStyle = syllables(),
                placeholder = { Text(stringResource(R.string.fabric_choose), style = syllables()) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth().semantics { contentDescription = label }.testTag(tag),
            )
            // Capped, so it opens below the field instead of covering it (it scrolls).
            ExposedDropdownMenu(open, { open = false }, Modifier.heightIn(max = 280.dp)) { items { open = false } }
        }
    }
    if (field != null) FormChoice(field, modifier, menu)
    else Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) { menu() }
}

/** The colours as swatches with their names (SPEC 4.4); [onTap] adds or removes one, any number may be ticked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSwatches(selected: List<FabricColour>, onTap: (FabricColour) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FabricColour.entries.forEach { c ->
            Column(
                Modifier.width(64.dp).clip(RoundedCornerShape(8.dp))
                    .toggleable(c in selected, role = Role.Checkbox) { onTap(c) }
                    .padding(vertical = 4.dp).testTag("colour-${c.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Swatch(listOf(c), 36.dp, c in selected)
                Text(stringResource(c.label), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** [ColourSwatches] in a dialog (SPEC 2): every tap is saved at once, so it stays open until Done and has no Cancel. */
@Composable
private fun ColourDialog(selected: List<FabricColour>, onTap: (FabricColour) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fabric_colour_question)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ColourSwatches(selected, onTap) } },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("coloursDone")) { Text(stringResource(R.string.action_done)) } },
    )
}

/** Changes a notion's kind (SPEC 4.5): chips grouped by unit like the form's menu, or only those of its own unit. */
@Composable
private fun KindDialog(selected: NotionKind, sameUnitOnly: Boolean, onPick: (NotionKind) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notion_kind)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NotionKind.entries.groupBy { it.inPieces }.filterKeys { !sameUnitOnly || it == selected.inPieces }.forEach { (inPieces, kinds) ->
                    ChipChoice(stringResource(unitHeading(inPieces)), kinds, selected, { it.label }, "type", onPick)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun fabricLabel(f: FabricEntity): String = fabricLabel(LocalResources.current, f)

/** "1.5 m left" while an amount is known, then type and material, or the kind, beside a name (an unnamed one's label already says them): a tile's line. */
@Composable
private fun tileLine(f: FabricWithUse): String = listOfNotNull(
    leftLabel(LocalResources.current, f.remainingCm, f.fabric.notionKind, LocalUnits.current),
    kindWords(LocalResources.current, f.fabric.type, f.fabric.material, f.fabric.notionKind).takeIf { it.isNotEmpty() && f.fabric.name.isNotBlank() },
).joinToString(" · ")

/** An amount read as [kind] counts it, metres, yards or pieces (SPEC 4.4, 4.5), stored as in [Lengths]; blank = not known. */
@Composable
fun rememberAmountField(amountCm: Double?, kind: NotionKind?): Field<String, Double> {
    val locale = currentLocale
    val units = LocalUnits.current
    return rememberField(
        amountCm?.let { amountInput(it, kind, locale, units) }.orEmpty(),
        wrong = if (kind?.inPieces == true) wrongNumber(Lengths.MaxWhole, stringResource(R.string.wrong_whole))
        else wrongNumber(Money.MaxWhole, stringResource(if (units == LengthUnits.INCHES) R.string.wrong_fraction else R.string.wrong_decimals)),
        stored = amountCm,
    ) { Lengths.parseAmount(it, kind, units) }
}

/** The input of a [rememberAmountField] with the unit of its [kind]. Put [AmountFractions] below it, or below its row. */
@Composable
fun Form.AmountField(
    amount: Field<String, Double>, label: String, kind: NotionKind?, tag: String, modifier: Modifier = Modifier.fillMaxWidth(),
    showLabel: Boolean = true, autoFocus: Boolean = false,
) = FormField(
    amount, label, tag, modifier, suffix = stringResource(if (kind?.inPieces == true) R.string.unit_pcs else LocalUnits.current.amountUnit),
    keyboardType = if (kind?.inPieces == true) KeyboardType.Number else KeyboardType.Decimal, showLabel = showLabel, autoFocus = autoFocus,
)

/** The fractions for an [AmountField] that is a length. */
@Composable
fun AmountFractions(amount: Field<String, Double>, kind: NotionKind?) { if (kind?.inPieces != true) FractionChips(amount) }

/** A whole number (weight in g/m²); blank = not known. */
@Composable
private fun rememberWholeField(value: Int?, shown: (Int) -> Int = { it }, read: (String) -> Int? = Lengths::parseWhole): Field<String, Int> =
    rememberField(value?.let(shown)?.toString().orEmpty(), wrong = wrongNumber(Lengths.MaxWhole, stringResource(R.string.wrong_whole)), stored = value, read = read)

/** A width in whole cm or inches (SPEC 4.4); blank = not known. */
@Composable
private fun rememberWidthField(widthCm: Int?): Field<String, Int> = LocalUnits.current.let { rememberWholeField(widthCm, it::width, it::readWidth) }

/** The most photos one batch takes (SPEC 4.4). */
private const val MaxBatch = 30

/**
 * "New fabric" (SPEC 4.4), full screen: photo, type, material, colours and pattern by tap, then amount and width, the name last,
 * then price, composition, weight, location and notes under "Add details" as on the page; all optional, but Save needs a photo, a type, a material or a name. Nothing is focused, so the keyboard waits for a tap. [prepare] is PhotoIntake.prepare; [onSave]
 * gets the prepared photo's path (null without photo). For [Stash.NOTIONS] it is "New notion" (SPEC 4.5): kind (all Save needs), size and
 * amount instead of the fields only a fabric has. With [onSaveSeveral] (not in a project's picker) several gallery photos turn it
 * into the batch form: one type or kind for all, a row with its amount per photo, the other entries hidden until one photo is left; it gets a record per photo.
 */
@Composable
fun NewFabricDialog(
    stash: Stash,
    initialName: String = "",
    currency: Currency,
    today: LocalDate,
    prepare: suspend (PickedPhoto) -> String,
    onSave: (NewFabric, photoPath: String?) -> Unit,
    onDismiss: () -> Unit,
    onSaveSeveral: ((List<Pair<NewFabric, String>>) -> Unit)? = null,
) {
    val notion = stash == Stash.NOTIONS
    val photos = rememberFormPhotos(prepare)
    val ready = photos.result.ready
    val count = photos.count
    val several = count > 1
    val name = rememberField(initialName)
    var material by rememberSaveable { mutableStateOf<FabricMaterial?>(null) }
    // Something to recognise it by, so no empty tile lands in the stash (SPEC 4.4); the type asks for it.
    val type = rememberField<FabricType?>(
        null, required = !notion && ready.isEmpty() && material == null && name.value.isBlank(), needed = stringResource(R.string.fabric_needed),
    )
    val kindField = rememberField<NotionKind?>(null, required = notion)
    val kind = kindField.value
    val size = rememberField("")
    var colour by rememberSaveable { mutableStateOf("") } // as stored, see coloursOf
    var pattern by rememberSaveable { mutableStateOf<FabricPattern?>(null) }
    val amount = rememberAmountField(null, kind)
    val width = rememberWidthField(null)
    var priceCents by rememberSaveable { mutableStateOf<Long?>(null) }
    var shop by rememberSaveable { mutableStateOf("") }
    var boughtOn by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var editingBought by rememberSaveable { mutableStateOf(false) }
    var weight by rememberSaveable { mutableStateOf<Int?>(null) }
    var editingWeight by rememberSaveable { mutableStateOf(false) }
    var texts by rememberSaveable { mutableStateOf(mapOf<String, String>()) } // by FabricText key
    // The batch: the amount beside each photo, by its path.
    val amounts = ready.associateWith { path -> key(path) { rememberAmountField(null, kind) } }
    var discarding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(several, photos.preparing) {
        if (several || photos.preparing) return@LaunchedEffect
        // The only photo left goes into the normal form, with its amount.
        amounts.values.singleOrNull()?.takeIf { it.value.isNotBlank() }?.let { amount.value = it.value; it.value = "" }
        discarding = false
    }
    fun pickKind(new: NotionKind) {
        // A number typed as pieces is no length, and the other way round.
        if (kind != null && kind.inPieces != new.inPieces) (amounts.values + amount).forEach { it.value = "" }
        kindField.value = new
    }
    fun discard() {
        photos.clear()
        onDismiss()
    }
    val res = LocalResources.current
    fun labelWith(name: String) =
        // Before a kind is chosen a notion would be taken for a fabric; Other adds nothing to the label.
        fabricLabel(res, name, type.value, material, colour, pattern?.name.orEmpty(), kind ?: NotionKind.OTHER.takeIf { notion }, size.value.trim())
    FormDialog(
        if (several) pluralStringResource(stash.batchTitle, count, count) else stringResource(stash.new),
        when {
            several -> listOf(if (notion) kindField else type) + if (notion && kind == null) emptyList() else amounts.values
            notion -> listOfNotNull(kindField, size, amount.takeIf { kind != null }, name)
            else -> listOf(type, amount, width, name)
        },
        onSave = {
            if (several) onSaveSeveral?.invoke(amounts.map { (path, amount) -> NewFabric(type = type.value, notionKind = kind, amountCm = amount.read) to path })
            else onSave(
                NewFabric(
                    name.value.trim(), type.value, material, colour, pattern?.name.orEmpty(), amount.read, width.read,
                    priceCents = priceCents, shop = shop, boughtOn = boughtOn, expenseName = labelWith(name.value.trim()),
                    composition = texts["composition"].orEmpty(), weightGsm = weight, location = texts["location"].orEmpty(), notes = texts["notes"].orEmpty(),
                    notionKind = kind, size = size.value.trim(),
                ),
                ready.firstOrNull(),
            )
        },
        // Many photos and amounts are too much to lose to one tap (SPEC 2).
        onDismiss = { if (several) discarding = true else discard() },
        waiting = photos.preparing,
        fullScreen = true,
    ) {
        if (several) {
            val label = stringResource(stash.batchType, count)
            if (notion) MenuField(label, kindField, kind?.label, "notionKindField") { close -> NotionKindItems(kind) { pickKind(it); close() } }
            else MenuField(label, type, type.value?.label, "fabricTypeField") { close -> FabricTypeItems(type.value) { type.value = it; close() } }
            val unused = listOf(name, size, amount, width).any { it.value.isNotBlank() } || colour.isNotEmpty() || material != null || pattern != null || priceCents != null || weight != null || texts.values.any { it.isNotBlank() }
            PhotoNotes(photos, if (unused) stringResource(R.string.batch_unused) else null)
            ready.forEachIndexed { i, path ->
                key(path) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        StagedThumbnail(path)
                        if (notion && kind == null) Spacer(Modifier.weight(1f))
                        else AmountField(amounts.getValue(path), stringResource(R.string.batch_amount), kind, "batchAmount-$i", Modifier.weight(1f))
                        IconButton(onClick = { photos.remove(path) }, modifier = Modifier.testTag("batchRemove-$i")) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.action_remove))
                        }
                    }
                    AmountFractions(amounts.getValue(path), kind)
                }
            }
            return@FormDialog
        }
        StagedPhotoField(photos, onSaveSeveral?.let { SeveralPhotos(MaxBatch, stringResource(stash.batchHint)) })
        if (notion) {
            MenuField(stringResource(R.string.notion_kind), kindField, kind?.label, "notionKindField") { close -> NotionKindItems(kind) { pickKind(it); close() } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(size, stringResource(R.string.project_size), "field-size", Modifier.weight(1f))
                // The amount needs the kind's unit; until then its place stays empty, so nothing moves.
                if (kind != null) AmountField(amount, stringResource(R.string.fabric_amount), kind, "field-amount", Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
            }
            AmountFractions(amount, kind)
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuField(stringResource(R.string.fabric_type), type, type.value?.label, "fabricTypeField", Modifier.weight(1f)) { close -> FabricTypeItems(type.value) { type.value = it; close() } }
            MenuField(stringResource(R.string.fabric_material), null, material?.label, "materialField", Modifier.weight(1f)) { close -> FabricMaterialItems(material) { material = it; close() } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(stringResource(R.string.fabric_colour))
            ColourSwatches(coloursOf(colour)) { colour = toggleColour(colour, it) }
        }
        if (!notion) {
            ChipChoice(stringResource(R.string.fabric_print), FabricPattern.entries, pattern, { it.label }, "pattern") { pattern = if (pattern == it) null else it }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(amount, stringResource(R.string.fabric_amount), null, "field-amount", Modifier.weight(1f))
                FormField(width, stringResource(R.string.fabric_width), "field-width", Modifier.weight(1f), suffix = stringResource(LocalUnits.current.unit), keyboardType = KeyboardType.Number)
            }
            AmountFractions(amount, null)
        }
        val adds = mutableListOf<@Composable () -> Unit>()
        val cents = priceCents
        if (cents == null) adds += { AddChip(stringResource(R.string.fabric_price), "add-price") { editingBought = true } }
        else EditableValue(stringResource(R.string.fabric_bought), "bought", boughtLine(cents, shop, boughtOn ?: today, currency)) { editingBought = true }
        // The auto label as placeholder shows that a name isn't needed (SPEC 4.4).
        FormField(
            name, stringResource(R.string.fabric_name_optional), "dialogText",
            placeholder = labelWith("").takeIf { type.value != null || material != null || kind != null || size.value.isNotBlank() || colour.isNotEmpty() || pattern != null },
        )
        if (!notion) {
            val composition = FabricTexts.first()
            EditableText(stringResource(composition.label), texts[composition.key].orEmpty(), composition.key, adds, composition.singleLine) { texts = texts + (composition.key to it) }
            val w = weight
            if (w != null) EditableValue(stringResource(R.string.fabric_weight), "weight", "$w ${stringResource(R.string.unit_gsm)}") { editingWeight = true }
            else adds += { AddChip(stringResource(R.string.fabric_weight), "add-weight") { editingWeight = true } }
        }
        FabricTexts.drop(1).forEach { t -> EditableText(stringResource(t.label), texts[t.key].orEmpty(), t.key, adds, t.singleLine) { texts = texts + (t.key to it) } }
        AddDetails(adds)
    }
    if (discarding && several) {
        AlertDialog(
            onDismissRequest = { discarding = false },
            title = { Text(pluralStringResource(stash.batchDiscard, count, count)) },
            text = { Text(stringResource(R.string.batch_discard_text)) },
            confirmButton = {
                TextButton(onClick = ::discard, modifier = Modifier.testTag("discardBatch")) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = { TextButton(onClick = { discarding = false }) { Text(stringResource(R.string.action_keep_editing)) } },
        )
    }
    if (editingBought) {
        // The same "Bought" form as on the page; it creates the fabric's expense (SPEC 4.4).
        BoughtDialog(
            priceCents, shop, boughtOn ?: today, currency,
            onSave = { c, s, d -> priceCents = c; shop = s; boughtOn = d; editingBought = false },
            onRemove = { priceCents = null; shop = ""; boughtOn = null; editingBought = false }.takeIf { priceCents != null },
            onDismiss = { editingBought = false },
        )
    }
    if (editingWeight) WholeDialog(R.string.fabric_weight, R.string.unit_gsm, "field-weight", rememberWholeField(weight), onSave = { weight = it; editingWeight = false }, onDismiss = { editingWeight = false })
}

/**
 * The list of fabrics or, for [Stash.NOTIONS], notions (SPEC 4.4, 4.5): filter chips, a photo grid newest first, used-up
 * ones last under a heading collapsed on every visit, but open while searching or filtering. [fabrics] holds only those of [stash]; [query] is the list's search.
 */
@Composable
fun FabricGrid(stash: Stash, fabrics: List<FabricItem>, padding: PaddingValues, query: String, onOpen: (String) -> Unit) {
    if (fabrics.isEmpty()) {
        EmptyState(stringResource(stash.empty), padding, stash.icon)
        return
    }
    // A fabric's type or a notion's kind, by its stored name.
    fun typeOf(f: FabricEntity): String? = f.type?.name ?: f.notionKind?.name
    var typeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var colourFilter by rememberSaveable { mutableStateOf<FabricColour?>(null) }
    var patternFilter by rememberSaveable { mutableStateOf<FabricPattern?>(null) }
    var usedUpOpen by rememberSaveable { mutableStateOf(false) }
    val typeLabels = (if (stash == Stash.NOTIONS) NotionKind.entries.associate { it.name to it.label } else FabricType.entries.associate { it.name to it.label })
        .mapValues { stringResource(it.value) }
    val colourLabels = FabricColour.entries.associateWith { stringResource(it.label) }
    val patternLabels = FabricPattern.entries.associateWith { stringResource(it.label) }
    val res = LocalResources.current
    val all = fabrics.map { it.fabric.fabric }
    // Each menu offers only the values in use, so a filter whose last fabric is gone no longer applies.
    val types = typeLabels.keys.filter { t -> all.any { typeOf(it) == t } }
    val colours = FabricColour.entries.filter { c -> all.any { c in coloursOf(it.colour) } }
    val patterns = FabricPattern.entries.filter { p -> all.any { enumOrNull<FabricPattern>(it.print) == p } }
    val type = typeFilter?.takeIf { it in types }
    val colour = colourFilter?.takeIf { it in colours }
    val pattern = patternFilter?.takeIf { it in patterns }
    val filtered = fabrics.filter { item ->
        val f = item.fabric.fabric
        val p = enumOrNull<FabricPattern>(f.print)
        (type == null || typeOf(f) == type) && (colour == null || colour in coloursOf(f.colour)) && (pattern == null || p == pattern)
    }
    val shown = SearchText.search(query, filtered) { fabricWords(res, it.fabric.fabric) }
    val (usedUp, onShelf) = shown.partition { it.fabric.usedUp }
    val gridState = rememberSearchGridState(query)
    // Open while something is looked for, like the sections on home: a hit among them must not look like none (SPEC 4.4).
    val showUsedUp = usedUpOpen || query.isNotBlank() || type != null || colour != null || pattern != null
    Column(Modifier.padding(padding)) {
        // "Stoffart ▾ Farbe ▾ Muster ▾", like Gmail's search filters (SPEC 4.4).
        if (types.isNotEmpty() || colours.isNotEmpty() || patterns.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (types.isNotEmpty()) MenuFilterChip(stringResource(if (stash == Stash.NOTIONS) R.string.notion_kind else R.string.fabric_type), type?.let(typeLabels::getValue), "filter-type", { typeFilter = null }) { close ->
                    types.forEach { t -> DropdownMenuItem(text = { Text(typeLabels.getValue(t)) }, onClick = { typeFilter = t; close() }, modifier = Modifier.testTag("filterItem-$t")) }
                }
                if (colours.isNotEmpty()) MenuFilterChip(stringResource(R.string.fabric_colour), colour?.let(colourLabels::getValue), "filter-colour", { colourFilter = null }) { close ->
                    colours.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(colourLabels.getValue(c)) }, leadingIcon = { Swatch(listOf(c), 20.dp) },
                            onClick = { colourFilter = c; close() }, modifier = Modifier.testTag("filterItem-${c.name}"),
                        )
                    }
                }
                if (patterns.isNotEmpty()) MenuFilterChip(stringResource(R.string.fabric_print), pattern?.let(patternLabels::getValue), "filter-pattern", { patternFilter = null }) { close ->
                    patterns.forEach { p -> DropdownMenuItem(text = { Text(patternLabels.getValue(p)) }, onClick = { patternFilter = p; close() }, modifier = Modifier.testTag("filterItem-${p.name}")) }
                }
            }
        }
        if (shown.isEmpty()) {
            NothingFound()
            return@Column
        }
        LazyVerticalGrid(
            PhotoGridCells, Modifier.fillMaxSize(), gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = AddButtonRoom),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(onShelf, key = { it.fabric.fabric.id }) { FabricTile(it, onOpen) }
            if (usedUp.isNotEmpty()) {
                item(key = "usedUp", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.testTag("usedUpHeader")) {
                        GroupHeader(stringResource(R.string.fabric_used_up), usedUp.size, !showUsedUp) { usedUpOpen = !usedUpOpen }
                    }
                }
                if (showUsedUp) items(usedUp, key = { it.fabric.fabric.id }) { FabricTile(it, onOpen) }
            }
        }
    }
}

/**
 * A filter chip that opens a menu of [items] (SPEC 4.4): shows [label], or the chosen [value] selected; while one is
 * chosen, "All" at the top of the menu removes it (one 48 dp target, unlike a tiny ✕ inside the chip).
 */
@Composable
private fun MenuFilterChip(label: String, value: String?, tag: String, onClear: () -> Unit, items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = value != null, onClick = { open = true },
            label = { Text(value ?: label) },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp)) },
            modifier = Modifier.testTag(tag).semantics { role = Role.DropdownList },
        )
        DropdownMenu(open, { open = false }) {
            if (value != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.fabric_filter_all)) }, onClick = { onClear(); open = false }, modifier = Modifier.testTag("filterItem-all"))
                HorizontalDivider()
            }
            items { open = false }
        }
    }
}

@Composable
private fun FabricTile(item: FabricItem, onOpen: (String) -> Unit) {
    val f = item.fabric.fabric
    PhotoTile(
        item.coverPhotoId, Stash.of(f.notionKind).icon, fabricLabel(f), tileLine(item.fabric),
        Modifier.testTag("fabric-${f.id}"),
        // Without a photo the tile takes the fabric's colours, so the grid stays easy to tell apart (SPEC 4.4).
        placeholderFill = coloursFill(coloursOf(f.colour)),
        titleLines = 3,
    ) { onOpen(f.id) }
}

class FabricViewModel(container: AppContainer, private val id: String) : RecordViewModel<FabricWithUse>(container) {
    private val repo = container.fabrics
    override val record = repo.observe(id)
    override val projectsFlow = repo.observeProjects(id)
    val photos = OwnerPhotos(container, PhotoOwner.FABRIC, id, viewModelScope)

    override suspend fun deleteRecord() = repo.delete(id)

    fun edit(change: (FabricEntity) -> FabricEntity) = write { repo.edit(id, change) }

    /** A tap on a colour (SPEC 4.4). */
    fun tapColour(colour: FabricColour) = write { repo.edit(id) { it.copy(colour = toggleColour(it.colour, colour)) } }

    fun setLeft(leftCm: Double?) = write { repo.setLeft(id, leftCm) }

    /** The fabric's expense: price, where bought and date (SPEC 4.4). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val purchase: StateFlow<PurchaseEntity?> = record.flatMapLatest { it?.fabric?.purchaseId?.let(container.purchases::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val currency: StateFlow<String?> = container.settings.currency.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** True until known, so the kind dialog never offers another unit by mistake (SPEC 4.5). */
    val hasUsed: StateFlow<Boolean> = repo.observeHasUsed(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun today(): LocalDate = container.time.today()

    /** A new project with this fabric (SPEC 4.4): gives its ID, null if it could not be stored. */
    fun createProject(name: String): Deferred<String?> = container.saving.save { container.projects.create(name, id) }

    fun setBought(expenseName: String, priceCents: Long, shop: String, boughtOn: LocalDate) = write {
        repo.setBought(id, expenseName, priceCents, shop, boughtOn)
    }

    /** Deletes the fabric's expense (Undo, SPEC 6). */
    fun removePrice() {
        container.saving.delete(R.string.fabric_price_removed) { purchase.value?.let { container.purchases.delete(it.id) } }
    }
}

/** The texts of a fabric's details (SPEC 4.4), in page order: label, value, how to store an edit. */
private data class FabricText(val key: String, val label: Int, val value: (FabricEntity) -> String, val set: (FabricEntity, String) -> FabricEntity, val singleLine: Boolean = true)

private val FabricTexts = listOf(
    FabricText("composition", R.string.fabric_composition, { it.composition }, { f, v -> f.copy(composition = v.trim()) }),
    FabricText("location", R.string.fabric_location, { it.location }, { f, v -> f.copy(location = v.trim()) }),
    FabricText("notes", R.string.pattern_notes, { it.notes }, { f, v -> f.copy(notes = v.trim()) }, singleLine = false),
)

/**
 * A fabric's page (SPEC 4.4): photos, the remaining amount large, the filled details (empty ones fold into "Add
 * details"), "Used in" with the amount each project used and "+ New project". A notion's (SPEC 4.5) has kind and size instead
 * of what only a fabric has.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FabricScreen(viewModel: FabricViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    val purchase by viewModel.purchase.collectAsStateWithLifecycle()
    val currency = currencyOf(viewModel.currency.collectAsStateWithLifecycle().value)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val locale = currentLocale
    val hasUsed by viewModel.hasUsed.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val stash = Stash.of(viewModel.state.collectAsStateWithLifecycle().value?.value?.fabric?.notionKind)
    RecordScreen(
        viewModel, stash.deleted, onBack, onOpenProject,
        titleOf = { fabricLabel(it.fabric) }, nameOf = { it.fabric.name }, nameLabel = stringResource(R.string.fabric_name_optional), nameRequired = false,
        onRename = { name -> viewModel.edit { it.copy(name = name.trim()) } }, notionKindOf = { it.fabric.notionKind },
        onNewProject = { editing = "project" }.takeIf { stash == Stash.FABRICS },
    ) { item ->
        val f = item.fabric
        PhotoStrip(viewModel.photos, onOpenPhoto)
        val adds = mutableListOf<@Composable () -> Unit>()
        // Without an amount there is nothing to show large: "+ Amount" leads the Add details row (SPEC 4.4).
        if (f.amountCm != null) AmountBlock(item) { editing = "amount" }
        else adds += { AddChip(stringResource(R.string.fabric_amount), "add-amount") { editing = "amount" } }
        if (f.widthCm != null) {
            EditableValue(stringResource(R.string.fabric_width), "width", formatWidth(LocalResources.current, f.widthCm, LocalUnits.current)) { editing = "width" }
        } else if (f.notionKind == null) adds += { AddChip(stringResource(R.string.fabric_width), "add-width") { editing = "width" } }
        // Price, where bought and date live on the fabric's expense (SPEC 4.4).
        val bought = purchase
        if (bought != null) {
            EditableValue(stringResource(R.string.fabric_bought), "bought", boughtLine(bought.priceCents, bought.shop, bought.boughtOn, currency)) { editing = "bought" }
        } else adds += { AddChip(stringResource(R.string.fabric_price), "add-price") { editing = "bought" } }
        val kind = f.notionKind
        if (kind != null) {
            EditableValue(stringResource(R.string.notion_kind), "kind", stringResource(kind.label)) { editing = "kind" }
            EditableText(stringResource(R.string.project_size), f.size, "size", adds, singleLine = true) { s -> viewModel.edit { it.copy(size = s.trim()) } }
        } else FabricOnlyDetails(f, viewModel, adds) { editing = "weight" }
        val colours = coloursOf(f.colour)
        if (colours.isNotEmpty()) {
            EditableRow(stringResource(R.string.fabric_colour), "colour", { editing = "colour" }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Swatch(colours, 20.dp)
                    Text(colourWords(LocalResources.current, f.colour), style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else adds += { AddChip(stringResource(R.string.fabric_colour), "add-colour") { editing = "colour" } }
        val pattern = enumOrNull<FabricPattern>(f.print)
        if (pattern != null) {
            EditableValue(stringResource(R.string.fabric_print), "pattern", stringResource(pattern.label)) { editing = "pattern" }
        } else if (kind == null) adds += { AddChip(stringResource(R.string.fabric_print), "add-pattern") { editing = "pattern" } }
        FabricTexts.drop(1).forEach { FabricTextDetail(it, f, viewModel, adds) }
        AddDetails(adds)
        when (editing) {
            "amount" -> LeftDialog(item, onSave = { viewModel.setLeft(it); editing = null }, onDismiss = { editing = null })
            "width" -> WholeDialog(R.string.fabric_width, LocalUnits.current.unit, "field-width", rememberWidthField(f.widthCm), onSave = { w -> viewModel.edit { it.copy(widthCm = w) }; editing = null }, onDismiss = { editing = null })
            "kind" -> if (kind != null) KindDialog(
                // With an amount here or in a project only kinds of the same unit, so the numbers keep their meaning (SPEC 4.5).
                kind, sameUnitOnly = f.amountCm != null || hasUsed,
                onPick = { k -> viewModel.edit { it.copy(notionKind = k) }; editing = null }, onDismiss = { editing = null },
            )
            "colour" -> ColourDialog(colours, viewModel::tapColour, onDismiss = { editing = null })
            "pattern" -> ChoiceDialog(
                stringResource(R.string.fabric_pattern_question), FabricPattern.entries, { it.label }, enumOrNull<FabricPattern>(f.print),
                onPick = { p -> viewModel.edit { it.copy(print = p.name) }; editing = null }, onDismiss = { editing = null },
                onClear = { viewModel.edit { it.copy(print = "") }; editing = null },
            )
            "bought" -> {
                val label = fabricLabel(f)
                BoughtDialog(
                    bought?.priceCents, bought?.shop.orEmpty(), bought?.boughtOn ?: viewModel.today(), currency,
                    onSave = { cents, shop, date -> viewModel.setBought(label, cents, shop, date); editing = null },
                    onRemove = { editing = null; viewModel.removePrice() }.takeIf { bought != null },
                    onDismiss = { editing = null },
                )
            }
            "project" -> NewProjectDialog(
                onCreate = { name ->
                    editing = null
                    val created = viewModel.createProject(name)
                    scope.launch { created.await()?.let { id -> withContext(Dispatchers.Main) { onOpenProject(id) } } }
                },
                onDismiss = { editing = null },
            )
            "weight" -> WholeDialog(R.string.fabric_weight, R.string.unit_gsm, "field-weight", rememberWholeField(f.weightGsm), onSave = { g -> viewModel.edit { it.copy(weightGsm = g) }; editing = null }, onDismiss = { editing = null })
            null -> Unit
        }
    }
}

/** Type, material, composition and weight of a fabric's page (SPEC 4.4), which a notion doesn't have. */
@Composable
private fun FabricOnlyDetails(f: FabricEntity, viewModel: FabricViewModel, adds: MutableList<@Composable () -> Unit>, onEditWeight: () -> Unit) {
    MenuDetail(R.string.fabric_type, "fabricType", f.type?.label, adds) { close -> FabricTypeItems(f.type) { t -> viewModel.edit { it.copy(type = t) }; close() } }
    MenuDetail(R.string.fabric_material, "material", f.material?.label, adds) { close -> FabricMaterialItems(f.material) { m -> viewModel.edit { it.copy(material = m) }; close() } }
    val composition = FabricTexts.first()
    FabricTextDetail(composition, f, viewModel, adds)
    if (f.weightGsm != null) {
        EditableValue(stringResource(R.string.fabric_weight), "weight", "${f.weightGsm} ${stringResource(R.string.unit_gsm)}") { onEditWeight() }
    } else adds += { AddChip(stringResource(R.string.fabric_weight), "add-weight") { onEditWeight() } }
}

/** A value picked from the same menu as in "New fabric" (SPEC 4.4): the menu with [items] opens from its row or, while empty, its add chip. */
@Composable
private fun MenuDetail(
    @StringRes label: Int, tag: String, @StringRes value: Int?, adds: MutableList<@Composable () -> Unit>, items: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val menu = @Composable { DropdownMenu(open, { open = false }) { items { open = false } } }
    if (value != null) Box { EditableValue(stringResource(label), tag, stringResource(value)) { open = true }; menu() }
    else adds += { Box { AddChip(stringResource(label), "add-$tag") { open = true }; menu() } }
}

@Composable
private fun FabricTextDetail(t: FabricText, f: FabricEntity, viewModel: FabricViewModel, adds: MutableList<@Composable () -> Unit>) =
    EditableText(stringResource(t.label), t.value(f), t.key, adds, t.singleLine) { s -> viewModel.edit { t.set(it, s) } }

/** "1.8 m left" large, "1 m planned" below it while projects plan some (SPEC 4.4). A tap or ✎ asks what is left now. */
@Composable
private fun AmountBlock(item: FabricWithUse, onEdit: () -> Unit) {
    val kind = item.fabric.notionKind
    Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).testTag("amount")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                leftLabel(LocalResources.current, item.remainingCm, kind, LocalUnits.current).orEmpty(),
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f),
            )
            EditButton("amount", onEdit)
        }
        if (item.plannedTotalCm > 0) Text(
            stringResource(R.string.fabric_link_planned, formatAmount(item.plannedTotalCm, kind)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "How much is left now?" (SPEC 4.4), after counting or buying more; empty = not known. */
@Composable
private fun LeftDialog(item: FabricWithUse, onSave: (leftCm: Double?) -> Unit, onDismiss: () -> Unit) {
    val kind = item.fabric.notionKind
    val left = rememberAmountField(item.remainingCm?.let { maxOf(it, 0.0) }, kind)
    val question = stringResource(R.string.fabric_left_question)
    FormDialog(question, listOf(left), onSave = { onSave(left.read) }, onDismiss = onDismiss, backSaves = true) {
        AmountField(left, question, kind, "field-amount", showLabel = false, autoFocus = true)
        AmountFractions(left, kind)
    }
}

/** "€24.90 · Stoffkiste · 3 Mar 2026", where bought only if set (SPEC 4.4). */
@Composable
private fun boughtLine(cents: Long, shop: String, date: LocalDate, currency: Currency): String =
    listOfNotNull(formatMoney(cents, currency, currentLocale), shop.trim().ifBlank { null }, date.format()).joinToString(" · ")

/** "Bought": price (required), where bought, date; "Remove price" once there is one (SPEC 4.4). */
@Composable
private fun BoughtDialog(
    priceCents: Long?, initialShop: String, boughtOn: LocalDate, currency: Currency,
    onSave: (priceCents: Long, shop: String, boughtOn: LocalDate) -> Unit, onRemove: (() -> Unit)?, onDismiss: () -> Unit,
) {
    val price = rememberPriceField(priceCents)
    val shop = rememberField(initialShop)
    val date = rememberField(boughtOn)
    FormDialog(
        stringResource(R.string.fabric_bought), listOf(price, shop, date),
        onSave = { onSave(price.read!!, shop.value.trim(), date.value) }, onDismiss = onDismiss, backSaves = true, fullScreen = true,
    ) {
        PriceField(price, currency, stringResource(R.string.fabric_price), autoFocus = true)
        FormField(shop, stringResource(R.string.purchase_shop), "field-shop")
        DateField(stringResource(R.string.purchase_date), date.value, "boughtDate", max = LocalDate.now()) { date.value = it }
        onRemove?.let { TextButton(onClick = it, modifier = Modifier.testTag("removePrice")) { Text(stringResource(R.string.fabric_remove_price)) } }
    }
}

/** One whole number of a fabric: its width or weight (SPEC 4.4). */
@Composable
private fun WholeDialog(@StringRes label: Int, @StringRes unit: Int, tag: String, number: Field<String, Int>, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    FormDialog(stringResource(label), listOf(number), onSave = { onSave(number.read) }, onDismiss = onDismiss, backSaves = true) {
        FormField(number, stringResource(label), tag, suffix = stringResource(unit), keyboardType = KeyboardType.Number, autoFocus = true)
    }
}
