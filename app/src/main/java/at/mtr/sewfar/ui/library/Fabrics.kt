package at.mtr.sewfar.ui.library

import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import at.mtr.sewfar.ui.common.DatePickDialog
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.formatMoney
import at.mtr.sewfar.ui.common.currencyOf
import at.mtr.sewfar.domain.Money
import java.text.DecimalFormatSymbols
import java.util.Currency
import java.time.LocalDate
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.PurchaseEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.data.NewFabric
import android.graphics.BitmapFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricGroup
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.enumOrNull
import at.mtr.sewfar.domain.group
import at.mtr.sewfar.ui.common.EditableRow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.data.fabricCovers
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.Lengths
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.SearchText
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.ChoiceDialog
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.EditableValue
import at.mtr.sewfar.ui.common.EmptyState
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.PhotoTile
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatMetres
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.metresInput
import at.mtr.sewfar.ui.photos.AddPhotoTile
import at.mtr.sewfar.ui.photos.ImageSource
import at.mtr.sewfar.ui.photos.PhotoStrip
import at.mtr.sewfar.ui.photos.rememberPickPhotos
import at.mtr.sewfar.ui.photos.rememberTakePhoto
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- Fabric stash (SPEC 4.4) ----

/** A fabric of the list: its cover (SPEC 3.5, oldest photo unless pinned) and what is left. */
data class FabricItem(val fabric: FabricWithUse, val coverPhotoId: String?)

/**
 * How a fabric is shown wherever a name would be (SPEC 4.4): its name, else "type · colour · pattern" from what is set
 * (plain and other leave the pattern out), else "Fabric". [colour] and [print] hold the stored names.
 */
@Composable
fun fabricLabel(name: String, type: FabricType?, colour: String, print: String): String = name.ifBlank {
    listOfNotNull(
        type?.let { stringResource(it.label) },
        enumOrNull<FabricColour>(colour)?.let { stringResource(it.label) },
        // "Plain" and "Other" say nothing a reader would miss.
        enumOrNull<FabricPattern>(print)?.takeIf { it != FabricPattern.PLAIN && it != FabricPattern.OTHER }?.let { stringResource(it.label) },
    ).joinToString(" · ").ifBlank { stringResource(R.string.fabric_untitled) }
}

/** The swatch of a colour (SPEC 4.4); multicolour is a rainbow. */
private fun FabricColour.brush(): Brush = when (this) {
    FabricColour.WHITE -> SolidColor(Color(0xFFFFFFFF))
    FabricColour.BEIGE -> SolidColor(Color(0xFFE8D9B5))
    FabricColour.BROWN -> SolidColor(Color(0xFF7B5236))
    FabricColour.GREY -> SolidColor(Color(0xFF9E9E9E))
    FabricColour.BLACK -> SolidColor(Color(0xFF212121))
    FabricColour.BLUE -> SolidColor(Color(0xFF2F6FD6))
    FabricColour.GREEN -> SolidColor(Color(0xFF3E9B4F))
    FabricColour.YELLOW -> SolidColor(Color(0xFFF5CF2E))
    FabricColour.ORANGE -> SolidColor(Color(0xFFF08A24))
    FabricColour.RED -> SolidColor(Color(0xFFD63A3A))
    FabricColour.PINK -> SolidColor(Color(0xFFF2A1C2))
    FabricColour.PURPLE -> SolidColor(Color(0xFF8A4FBF))
    FabricColour.MULTICOLOUR -> Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))
}

/** A round colour swatch with an outline, so white shows on a light background. */
@Composable
fun Swatch(colour: FabricColour, size: Dp, selected: Boolean = false) {
    Box(
        Modifier.size(size).clip(CircleShape).background(colour.brush())
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(size / 2), tint = if (colour in DarkSwatches) Color.White else Color.Black)
    }
}

private val DarkSwatches = setOf(FabricColour.BROWN, FabricColour.BLACK, FabricColour.BLUE, FabricColour.GREEN, FabricColour.RED, FabricColour.PURPLE)

/**
 * The type menu's items (SPEC 4.4): knits and wovens under their headings, then Softshell and Other, split by
 * dividers; the chosen one has a check.
 */
@Composable
private fun FabricTypeItems(selected: FabricType?, onPick: (FabricType) -> Unit) {
    val groups = listOf(FabricGroup.KNIT, FabricGroup.WOVEN, null)
    groups.forEachIndexed { i, group ->
        if (i > 0) HorizontalDivider()
        group?.let {
            Text(
                stringResource(it.label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp).semantics { heading() },
            )
        }
        FabricType.entries.filter { it.group == group }.forEach { t ->
            DropdownMenuItem(
                text = { Text(stringResource(t.label)) },
                trailingIcon = if (t == selected) ({ Icon(Icons.Outlined.Check, null) }) else null,
                onClick = { onPick(t) },
                modifier = Modifier.testTag("fabricTypeItem-${t.name}"),
            )
        }
    }
}

/** "Stoffart" in the "New fabric" dialog (SPEC 4.4): one field that opens the grouped menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FabricTypeField(type: FabricType?, onPick: (FabricType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.fabric_type))
        ExposedDropdownMenuBox(open, { open = it }) {
            OutlinedTextField(
                value = type?.let { stringResource(it.label) }.orEmpty(), onValueChange = {}, readOnly = true, singleLine = true,
                placeholder = { Text(stringResource(R.string.fabric_choose)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth().testTag("fabricTypeField"),
            )
            // Capped, so it opens below the field instead of covering it (it scrolls).
            ExposedDropdownMenu(open, { open = false }, Modifier.heightIn(max = 280.dp)) { FabricTypeItems(type) { onPick(it); open = false } }
        }
    }
}

/** The colours as swatches with their names (SPEC 4.4); a tap picks one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSwatches(selected: FabricColour?, onPick: (FabricColour) -> Unit) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FabricColour.entries.forEach { c ->
            Column(
                Modifier.width(64.dp).clip(RoundedCornerShape(8.dp))
                    .selectable(selected = c == selected, role = Role.RadioButton) { onPick(c) }
                    .padding(vertical = 4.dp).testTag("colour-${c.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Swatch(c, 36.dp, c == selected)
                Text(stringResource(c.label), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** [ColourSwatches] in a dialog; a tap saves (SPEC 2). */
@Composable
private fun ColourDialog(selected: FabricColour?, onPick: (FabricColour) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fabric_colour_question)) },
        text = { ColourSwatches(selected, onPick) },
        confirmButton = { if (selected != null) TextButton(onClick = onClear, modifier = Modifier.testTag("colourClear")) { Text(stringResource(R.string.action_remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun fabricLabel(f: FabricEntity): String = fabricLabel(f.name, f.type, f.colour, f.print)

/** "1.5 m left" while an amount is known, then the type unless the label already starts with it: a tile's line. */
@Composable
private fun tileLine(f: FabricWithUse, locale: Locale): String = listOfNotNull(
    f.remainingCm?.let { stringResource(R.string.fabric_left, formatMetres(maxOf(it, 0), locale)) },
    // Only beside a name: an unnamed fabric's label already starts with its type.
    f.fabric.type?.takeIf { f.fabric.name.isNotBlank() }?.let { stringResource(it.label) },
).joinToString(" · ")

/** A length in metres typed into a field (SPEC 4.4): blank = not known; red while it is not a number. */
@Composable
fun MetresField(
    value: String, onChange: (String) -> Unit, label: String, tag: String, autoFocus: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(), onDone: (() -> Unit)? = null,
) {
    LabeledTextField(
        value, onChange, label, modifier, onDone = onDone, fieldModifier = Modifier.testTag(tag), suffix = stringResource(R.string.unit_m), autoFocus = autoFocus,
        isError = value.isNotBlank() && Lengths.parseMetres(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** A whole number with its unit (width in cm, weight in g/m²). */
@Composable
private fun WholeField(
    value: String, onChange: (String) -> Unit, label: String, unit: String, tag: String, autoFocus: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(), onDone: (() -> Unit)? = null,
) {
    LabeledTextField(
        value, onChange, label, modifier, onDone = onDone, fieldModifier = Modifier.testTag(tag), suffix = unit, autoFocus = autoFocus,
        isError = value.isNotBlank() && Lengths.parseWhole(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

private fun validOrBlank(text: String, parse: (String) -> Any?) = text.isBlank() || parse(text) != null

/**
 * "New fabric" (SPEC 4.4), full screen: photo, type, colour and pattern by tap, then amount and width, the name last;
 * all optional, Save waits for a photo, a type or a name. Nothing is focused, so the keyboard waits for a tap. [stage] processes a chosen photo into the cache and returns its path, which [onSave]
 * gets (null without photo).
 */
@Composable
fun NewFabricDialog(
    initialName: String = "",
    currency: Currency,
    today: LocalDate,
    stage: suspend (ImageSource) -> String,
    onSave: (NewFabric, photoPath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var type by rememberSaveable { mutableStateOf<FabricType?>(null) }
    var colour by rememberSaveable { mutableStateOf<FabricColour?>(null) }
    var pattern by rememberSaveable { mutableStateOf<FabricPattern?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf("") }
    var priceCents by rememberSaveable { mutableStateOf<Long?>(null) }
    var shop by rememberSaveable { mutableStateOf("") }
    var boughtOn by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var editingBought by rememberSaveable { mutableStateOf(false) }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saveable: a recreated dialog has no staging coroutine left to clear it.
    var staging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun use(source: ImageSource) {
        staging = true
        scope.launch {
            val path = runCatching { stage(source) }.getOrNull()
            withContext(Dispatchers.Main) { path?.let { photoPath = it }; staging = false }
        }
    }
    // The camera's temp file is gone once this returns, so the photo is staged right here.
    val takePhoto = rememberTakePhoto { source ->
        staging = true
        runCatching { stage(source) }.getOrNull()?.let { photoPath = it }
        staging = false
    }
    val pickPhoto = rememberPickPhotos(multiple = false) { sources -> sources.firstOrNull()?.let(::use) }
    // Something to recognise it by, so no empty tile lands in the stash (SPEC 4.4).
    val canSave = (name.isNotBlank() || photoPath != null || type != null) &&
        validOrBlank(amount, Lengths::parseMetres) && validOrBlank(width, Lengths::parseWhole)
    val label = fabricLabel(name.trim(), type, colour?.name.orEmpty(), pattern?.name.orEmpty())
    // One dialog at a time: "Bought" takes the place of the form while open, the form's state stays.
    if (editingBought) {
        BoughtDialog(
            priceCents, shop, boughtOn ?: today, currency,
            onSave = { c, s, d -> priceCents = c; shop = s; boughtOn = d; editingBought = false },
            onRemove = { priceCents = null; shop = ""; boughtOn = null; editingBought = false }.takeIf { priceCents != null },
            onDismiss = { editingBought = false },
        )
        return
    }
    FormDialog(
        stringResource(R.string.fabric_new), canSave = canSave && !staging,
        onSave = {
            onSave(
                NewFabric(
                    name.trim(), type, colour?.name.orEmpty(), pattern?.name.orEmpty(), Lengths.parseMetres(amount), Lengths.parseWhole(width),
                    priceCents = priceCents, shop = shop, boughtOn = boughtOn, expenseName = label,
                ),
                photoPath,
            )
        },
        onDismiss = { photoPath?.let { File(it).delete() }; onDismiss() },
        fullScreen = true,
    ) {
        val path = photoPath
        when {
            staging -> Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            path == null -> AddPhotoTile(takePhoto, pickPhoto)
            else -> Box {
                StagedThumbnail(path)
                // On a tonal circle, so the × stays visible on any photo.
                IconButton(
                    onClick = { File(path).delete(); photoPath = null },
                    modifier = Modifier.align(Alignment.TopEnd).testTag("removeStagedPhoto"),
                ) {
                    Icon(
                        Icons.Outlined.Close, stringResource(R.string.action_remove),
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f), CircleShape).padding(4.dp),
                    )
                }
            }
        }
        FabricTypeField(type) { type = it }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(stringResource(R.string.fabric_colour))
            // A second tap on the chosen colour clears it, like the pattern chips.
            ColourSwatches(colour) { colour = if (colour == it) null else it }
        }
        ChipChoice(stringResource(R.string.fabric_print), FabricPattern.entries, pattern, { it.label }, "pattern") { pattern = if (pattern == it) null else it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetresField(amount, { amount = it }, stringResource(R.string.fabric_amount), "field-amount", modifier = Modifier.weight(1f))
            WholeField(width, { width = it }, stringResource(R.string.fabric_width), stringResource(R.string.unit_cm), "field-width", modifier = Modifier.weight(1f))
        }
        // The same "Bought" form as on the page; it creates the fabric's expense (SPEC 4.4).
        val cents = priceCents
        if (cents == null) AddChip(stringResource(R.string.fabric_price), "add-price") { editingBought = true }
        else EditableValue(stringResource(R.string.fabric_bought), "bought", boughtLine(cents, shop, boughtOn ?: today, currency)) { editingBought = true }
        // The auto label as placeholder shows that a name isn't needed (SPEC 4.4).
        LabeledTextField(
            name, { name = it }, stringResource(R.string.fabric_name_optional), fieldModifier = Modifier.testTag("dialogText"),
            placeholder = fabricLabel("", type, colour?.name.orEmpty(), pattern?.name.orEmpty()).takeIf { type != null || colour != null || pattern != null },
        )
    }
}

/** The staged photo of "New fabric", decoded small. */
@Composable
private fun StagedThumbnail(path: String) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 384) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
    }
    Box(Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).testTag("stagedPhoto")) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/**
 * The fabric list (SPEC 4.4): type chips, a photo grid newest first, used-up fabrics last under a heading collapsed on
 * every visit. [query] is the list's search.
 */
@Composable
fun FabricGrid(fabrics: List<FabricItem>, padding: PaddingValues, query: String, onOpen: (String) -> Unit) {
    if (fabrics.isEmpty()) {
        EmptyState(stringResource(R.string.fabrics_empty), padding, LibraryTab.FABRICS.icon)
        return
    }
    var typeFilter by rememberSaveable { mutableStateOf<FabricType?>(null) }
    var colourFilter by rememberSaveable { mutableStateOf<FabricColour?>(null) }
    var patternFilter by rememberSaveable { mutableStateOf<FabricPattern?>(null) }
    var usedUpOpen by rememberSaveable { mutableStateOf(false) }
    val locale = currentLocale
    val typeLabels = FabricType.entries.associateWith { stringResource(it.label) }
    val colourLabels = FabricColour.entries.associateWith { stringResource(it.label) }
    val patternLabels = FabricPattern.entries.associateWith { stringResource(it.label) }
    val all = fabrics.map { it.fabric.fabric }
    // Each menu offers only the values in use, so a filter whose last fabric is gone no longer applies.
    val types = FabricType.entries.filter { t -> all.any { it.type == t } }
    val colours = FabricColour.entries.filter { c -> all.any { enumOrNull<FabricColour>(it.colour) == c } }
    val patterns = FabricPattern.entries.filter { p -> all.any { enumOrNull<FabricPattern>(it.print) == p } }
    val type = typeFilter?.takeIf { it in types }
    val colour = colourFilter?.takeIf { it in colours }
    val pattern = patternFilter?.takeIf { it in patterns }
    val shown = fabrics.filter { item ->
        val f = item.fabric.fabric
        val c = enumOrNull<FabricColour>(f.colour)
        val p = enumOrNull<FabricPattern>(f.print)
        (type == null || f.type == type) && (colour == null || c == colour) && (pattern == null || p == pattern) &&
            SearchText.matches(query, listOfNotNull(f.name, f.type?.let(typeLabels::getValue), c?.let(colourLabels::getValue), p?.let(patternLabels::getValue), f.composition, f.location))
    }
    val (usedUp, onShelf) = shown.partition { it.fabric.usedUp }
    Column(Modifier.padding(padding)) {
        // "Stoffart ▾ Farbe ▾ Muster ▾", like Gmail's search filters (SPEC 4.4).
        if (types.isNotEmpty() || colours.isNotEmpty() || patterns.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (types.isNotEmpty()) MenuFilterChip(stringResource(R.string.fabric_type), type?.let(typeLabels::getValue), "filter-type", { typeFilter = null }) { close ->
                    types.forEach { t -> DropdownMenuItem(text = { Text(typeLabels.getValue(t)) }, onClick = { typeFilter = t; close() }, modifier = Modifier.testTag("filterItem-${t.name}")) }
                }
                if (colours.isNotEmpty()) MenuFilterChip(stringResource(R.string.fabric_colour), colour?.let(colourLabels::getValue), "filter-colour", { colourFilter = null }) { close ->
                    colours.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(colourLabels.getValue(c)) }, leadingIcon = { Swatch(c, 20.dp) },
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
            EmptyState(stringResource(R.string.search_nothing_found), PaddingValues(), Icons.Outlined.SearchOff)
            return@Column
        }
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(onShelf, key = { it.fabric.fabric.id }) { FabricTile(it, locale, onOpen) }
            if (usedUp.isNotEmpty()) {
                item(key = "usedUp", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.testTag("usedUpHeader")) {
                        GroupHeader(stringResource(R.string.fabric_used_up), usedUp.size, !usedUpOpen) { usedUpOpen = !usedUpOpen }
                    }
                }
                if (usedUpOpen) items(usedUp, key = { it.fabric.fabric.id }) { FabricTile(it, locale, onOpen) }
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
private fun FabricTile(item: FabricItem, locale: Locale, onOpen: (String) -> Unit) {
    val f = item.fabric.fabric
    PhotoTile(
        item.coverPhotoId, LibraryTab.FABRICS.icon, fabricLabel(f), tileLine(item.fabric, locale),
        Modifier.testTag("fabric-${f.id}"),
        // Without a photo the tile takes the fabric's colour, so the grid stays easy to tell apart (SPEC 4.4).
        placeholderBrush = enumOrNull<FabricColour>(f.colour)?.brush(),
        titleLines = 3,
    ) { onOpen(f.id) }
}

class FabricViewModel(container: AppContainer, private val id: String) : RecordViewModel<FabricWithUse>(container) {
    private val repo = container.fabrics
    override val record = repo.observe(id)
    override val projectsFlow = repo.observeProjects(id)
    val photos: StateFlow<List<PhotoEntity>> = container.photos.observe(PhotoOwner.FABRIC, id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val coverPhotoId: StateFlow<String?> = combine(record, photos) { f, ps -> f?.let { fabricCovers(listOf(it), ps)[it.fabric.id] } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun edit(change: (FabricEntity) -> FabricEntity) = write { repo.edit(id, change) }

    /** The fabric's expense: price, where bought and date (SPEC 4.4). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val purchase: StateFlow<PurchaseEntity?> = record.flatMapLatest { it?.fabric?.purchaseId?.let(container.purchases::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val currency: StateFlow<String?> = container.settings.currency.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun today(): LocalDate = container.time.today()

    fun setBought(expenseName: String, priceCents: Long, shop: String, boughtOn: LocalDate) = write {
        container.pinCurrency()
        repo.setBought(id, expenseName, priceCents, shop, boughtOn)
    }

    /** Deletes the fabric's expense (Undo, SPEC 6). */
    suspend fun removePrice(): DeletionToken? = container.runInApp { purchase.value?.let { container.purchases.delete(it.id) } }

    suspend fun addPhotos(sources: List<() -> InputStream>): Int = container.runInApp {
        sources.count { runCatching { container.photos.add(PhotoOwner.FABRIC, id, it) }.isFailure }
    }

    suspend fun deletePhoto(photoId: String) = container.runInApp { container.photos.delete(photoId) }

    fun setCover(photoId: String?) = write { container.photos.setCover(PhotoOwner.FABRIC, id, photoId) }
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
 * details"), "Used in" with the amount each project used.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FabricScreen(viewModel: FabricViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val coverId by viewModel.coverPhotoId.collectAsStateWithLifecycle()
    val purchase by viewModel.purchase.collectAsStateWithLifecycle()
    val currency = currencyOf(viewModel.currency.collectAsStateWithLifecycle().value)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val locale = currentLocale
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val removedText = stringResource(R.string.fabric_price_removed)
    RecordScreen(
        viewModel, stringResource(R.string.fabric_deleted), onBack, onOpenProject,
        titleOf = { fabricLabel(it.fabric) }, nameOf = { it.fabric.name }, nameLabel = stringResource(R.string.fabric_name_optional), nameRequired = false,
        onRename = { name -> viewModel.edit { it.copy(name = name.trim()) } },
    ) { item, _ ->
        val f = item.fabric
        PhotoStrip(photos, viewModel::addPhotos, viewModel::deletePhoto, onOpenPhoto, coverId = coverId, pinnedId = f.coverPhotoId, setCover = viewModel::setCover)
        val adds = mutableListOf<@Composable () -> Unit>()
        // Without an amount there is nothing to show large: "+ Amount" leads the Add details row (SPEC 4.4).
        if (f.amountCm != null || f.widthCm != null) AmountBlock(item, locale) { editing = "amount" }
        if (f.amountCm == null) adds += { AddChip(stringResource(R.string.fabric_amount), "add-amount") { editing = "amount" } }
        // Price, where bought and date live on the fabric's expense (SPEC 4.4).
        val bought = purchase
        if (bought != null) {
            EditableValue(stringResource(R.string.fabric_bought), "bought", boughtLine(bought.priceCents, bought.shop, bought.boughtOn, currency)) { editing = "bought" }
        } else adds += { AddChip(stringResource(R.string.fabric_price), "add-price") { editing = "bought" } }
        // Type: the same grouped menu as in "New fabric", opened from the value or its add chip (SPEC 4.4).
        var typeOpen by remember { mutableStateOf(false) }
        if (f.type != null) {
            Box {
                EditableValue(stringResource(R.string.fabric_type), "fabricType", stringResource(f.type.label)) { typeOpen = true }
                TypeMenu(typeOpen, f.type, viewModel) { typeOpen = false }
            }
        } else adds += { Box { AddChip(stringResource(R.string.fabric_type), "add-fabricType") { typeOpen = true }; TypeMenu(typeOpen, null, viewModel) { typeOpen = false } } }
        val composition = FabricTexts.first()
        TextDetail(composition, f, viewModel, adds) { editing = it }
        if (f.weightGsm != null) {
            EditableValue(stringResource(R.string.fabric_weight), "weight", "${f.weightGsm} ${stringResource(R.string.unit_gsm)}") { editing = "weight" }
        } else adds += { AddChip(stringResource(R.string.fabric_weight), "add-weight") { editing = "weight" } }
        val colour = enumOrNull<FabricColour>(f.colour)
        if (colour != null) {
            EditableRow(stringResource(R.string.fabric_colour), "colour", { editing = "colour" }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Swatch(colour, 20.dp)
                    Text(stringResource(colour.label), style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else adds += { AddChip(stringResource(R.string.fabric_colour), "add-colour") { editing = "colour" } }
        val pattern = enumOrNull<FabricPattern>(f.print)
        if (pattern != null) {
            EditableValue(stringResource(R.string.fabric_print), "pattern", stringResource(pattern.label)) { editing = "pattern" }
        } else adds += { AddChip(stringResource(R.string.fabric_print), "add-pattern") { editing = "pattern" } }
        FabricTexts.drop(1).forEach { TextDetail(it, f, viewModel, adds) { key -> editing = key } }
        if (adds.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel(stringResource(R.string.project_add_details))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { adds.forEach { it() } }
            }
        }
        when (val key = editing) {
            "amount" -> AmountDialog(f, locale, onSave = { a, w -> viewModel.edit { it.copy(amountCm = a, widthCm = w) }; editing = null }, onDismiss = { editing = null })
            "colour" -> ColourDialog(
                enumOrNull(f.colour), onPick = { c -> viewModel.edit { it.copy(colour = c.name) }; editing = null },
                onClear = { viewModel.edit { it.copy(colour = "") }; editing = null }, onDismiss = { editing = null },
            )
            "pattern" -> ChoiceDialog(
                stringResource(R.string.fabric_pattern_question), FabricPattern.entries, { it.label },
                onPick = { p -> viewModel.edit { it.copy(print = p.name) }; editing = null }, onDismiss = { editing = null },
                onClear = { viewModel.edit { it.copy(print = "") }; editing = null }.takeIf { f.print.isNotEmpty() },
            )
            "bought" -> {
                val label = fabricLabel(f)
                BoughtDialog(
                    bought?.priceCents, bought?.shop.orEmpty(), bought?.boughtOn ?: viewModel.today(), currency,
                    onSave = { cents, shop, date -> viewModel.setBought(label, cents, shop, date); editing = null },
                    onRemove = {
                        editing = null
                        scope.launch { viewModel.removePrice()?.let { messages.showUndo(removedText, it) } }
                        Unit
                    }.takeIf { bought != null },
                    onDismiss = { editing = null },
                )
            }
            "weight" -> WeightDialog(f.weightGsm, onSave = { g -> viewModel.edit { it.copy(weightGsm = g) }; editing = null }, onDismiss = { editing = null })
            null -> Unit
            else -> FabricTexts.firstOrNull { it.key == key }?.let { t ->
                TextDialog(stringResource(t.label), stringResource(t.label), initial = t.value(f), singleLine = t.singleLine, required = false,
                    onSave = { s -> viewModel.edit { t.set(it, s) }; editing = null }, onDismiss = { editing = null })
            }
        }
    }
}

@Composable
private fun TypeMenu(open: Boolean, selected: FabricType?, viewModel: FabricViewModel, onClose: () -> Unit) {
    DropdownMenu(open, onClose) { FabricTypeItems(selected) { t -> viewModel.edit { it.copy(type = t) }; onClose() } }
}

/** A text detail: shown read-only once filled, else an add chip in "Add details" (SPEC 4.4). */
@Composable
private fun TextDetail(t: FabricText, f: FabricEntity, viewModel: FabricViewModel, adds: MutableList<@Composable () -> Unit>, onAdd: (String) -> Unit) {
    val v = t.value(f)
    if (v.isNotBlank()) EditableText(stringResource(t.label), v, t.key, t.singleLine) { s -> viewModel.edit { t.set(it, s) } }
    else adds += { AddChip(stringResource(t.label), "add-${t.key}") { onAdd(t.key) } }
}

/** "1.8 m left" large, "of 3 m · 150 cm wide" beside it; only the width while no amount is known (SPEC 4.4). A tap edits both. */
@Composable
private fun AmountBlock(item: FabricWithUse, locale: Locale, onEdit: () -> Unit) {
    val f = item.fabric
    val wide = f.widthCm?.let { stringResource(R.string.fabric_wide, "$it ${stringResource(R.string.unit_cm)}") }
    Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).testTag("amount")) {
        val remaining = item.remainingCm
        if (remaining != null) {
            Text(stringResource(R.string.fabric_left, formatMetres(maxOf(remaining, 0), locale)), style = MaterialTheme.typography.headlineSmall)
            Text(
                listOfNotNull(stringResource(R.string.fabric_of, formatMetres(f.amountCm!!, locale)), wide).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            wide?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
private fun AmountDialog(fabric: FabricEntity, locale: Locale, onSave: (amountCm: Int?, widthCm: Int?) -> Unit, onDismiss: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf(fabric.amountCm?.let { metresInput(it, locale) }.orEmpty()) }
    var width by rememberSaveable { mutableStateOf(fabric.widthCm?.toString().orEmpty()) }
    val canSave = validOrBlank(amount, Lengths::parseMetres) && validOrBlank(width, Lengths::parseWhole)
    val save = { onSave(Lengths.parseMetres(amount), Lengths.parseWhole(width)) }
    FormDialog(stringResource(R.string.fabric_amount_width), canSave = canSave, onSave = save, onDismiss = onDismiss, backSaves = true) {
        MetresField(amount, { amount = it }, stringResource(R.string.fabric_amount), "field-amount", autoFocus = true)
        WholeField(width, { width = it }, stringResource(R.string.fabric_width), stringResource(R.string.unit_cm), "field-width", onDone = { if (canSave) save() })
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
    val separator = DecimalFormatSymbols.getInstance(currentLocale).decimalSeparator
    var price by rememberSaveable { mutableStateOf(priceCents?.let { Money.toInput(it, separator) }.orEmpty()) }
    var shop by rememberSaveable { mutableStateOf(initialShop) }
    var date by rememberSaveable { mutableStateOf(boughtOn) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val cents = Money.parseCents(price)
    if (pickingDate) {
        DatePickDialog(date, onPick = { date = it; pickingDate = false }, onDismiss = { pickingDate = false })
        return
    }
    val save = { cents?.let { onSave(it, shop.trim(), date) }; Unit }
    FormDialog(stringResource(R.string.fabric_bought), canSave = cents != null, onSave = save, onDismiss = onDismiss, backSaves = true,
        changed = cents != priceCents || shop != initialShop || date != boughtOn, fullScreen = true,
    ) {
        PriceField(price, { price = it }, currency, label = stringResource(R.string.fabric_price), autoFocus = true)
        LabeledTextField(
            shop, { shop = it }, stringResource(R.string.purchase_shop), fieldModifier = Modifier.testTag("field-shop"),
            onDone = { if (cents != null) save() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(stringResource(R.string.purchase_date))
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.testTag("boughtDate")) { Text(date.format()) }
        }
        onRemove?.let { TextButton(onClick = it, modifier = Modifier.testTag("removePrice")) { Text(stringResource(R.string.fabric_remove_price)) } }
    }
}

@Composable
private fun WeightDialog(weight: Int?, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(weight?.toString().orEmpty()) }
    val canSave = validOrBlank(text, Lengths::parseWhole)
    val save = { onSave(Lengths.parseWhole(text)) }
    FormDialog(stringResource(R.string.fabric_weight), canSave = canSave, onSave = save, onDismiss = onDismiss, backSaves = true) {
        WholeField(text, { text = it }, stringResource(R.string.fabric_weight), stringResource(R.string.unit_gsm), "field-weight", autoFocus = true, onDone = { if (canSave) save() })
    }
}
