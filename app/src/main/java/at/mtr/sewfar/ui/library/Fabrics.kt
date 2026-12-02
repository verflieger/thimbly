package at.mtr.sewfar.ui.library

import android.graphics.BitmapFactory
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import at.mtr.sewfar.ui.common.EditableChoice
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

/** "1.5 m left" while an amount is known, then the type: a tile's line (SPEC 4.4). */
@Composable
private fun tileLine(f: FabricWithUse, locale: Locale): String = listOfNotNull(
    f.remainingCm?.let { stringResource(R.string.fabric_left, formatMetres(maxOf(it, 0), locale)) },
    f.fabric.type?.let { stringResource(it.label) },
).joinToString(" · ")

/** A length in metres typed into a field (SPEC 4.4): blank = not known; red while it is not a number. */
@Composable
fun MetresField(value: String, onChange: (String) -> Unit, label: String, tag: String) {
    LabeledTextField(
        value, onChange, label, fieldModifier = Modifier.testTag(tag), suffix = stringResource(R.string.unit_m),
        isError = value.isNotBlank() && Lengths.parseMetres(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** A whole number with its unit (width in cm, weight in g/m²). */
@Composable
private fun WholeField(value: String, onChange: (String) -> Unit, label: String, unit: String, tag: String) {
    LabeledTextField(
        value, onChange, label, fieldModifier = Modifier.testTag(tag), suffix = unit,
        isError = value.isNotBlank() && Lengths.parseWhole(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

private fun validOrBlank(text: String, parse: (String) -> Int?) = text.isBlank() || parse(text) != null

/**
 * "New fabric" (SPEC 4.4): an optional photo tile on top, then name (required), amount and width. [stage] processes a
 * chosen photo into the cache and returns its path, which [onSave] gets (null without photo).
 */
@Composable
fun NewFabricDialog(
    initialName: String = "",
    stage: suspend (ImageSource) -> String,
    onSave: (name: String, amountCm: Int?, widthCm: Int?, photoPath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var amount by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf("") }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saveable: a recreated dialog has no staging coroutine left to clear it.
    var staging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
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
    val canSave = name.isNotBlank() && validOrBlank(amount, Lengths::parseMetres) && validOrBlank(width, Lengths::parseWhole)
    FormDialog(
        stringResource(R.string.fabric_new), canSave = canSave && !staging,
        onSave = { onSave(name.trim(), Lengths.parseMetres(amount), Lengths.parseWhole(width), photoPath) },
        onDismiss = { photoPath?.let { File(it).delete() }; onDismiss() },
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
        LabeledTextField(name, { name = it }, stringResource(R.string.fabric_name), fieldModifier = Modifier.focusRequester(focus).testTag("dialogText"))
        MetresField(amount, { amount = it }, stringResource(R.string.fabric_amount), "field-amount")
        WholeField(width, { width = it }, stringResource(R.string.fabric_width), stringResource(R.string.unit_cm), "field-width")
    }
    // Typing starts at once, like "New pattern"; not when the name came from a picker.
    LaunchedEffect(Unit) { if (initialName.isBlank()) runCatching { focus.requestFocus() } }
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
    var filter by rememberSaveable { mutableStateOf<FabricType?>(null) }
    var usedUpOpen by rememberSaveable { mutableStateOf(false) }
    val locale = currentLocale
    val typeLabels = FabricType.entries.associateWith { stringResource(it.label) }
    // Only the types in use have a chip, so a filter whose last fabric is gone no longer applies.
    val types = FabricType.entries.filter { t -> fabrics.any { it.fabric.fabric.type == t } }
    val active = filter?.takeIf { it in types }
    val shown = fabrics.filter { item ->
        val f = item.fabric.fabric
        (active == null || f.type == active) &&
            SearchText.matches(query, listOfNotNull(f.name, f.type?.let(typeLabels::getValue), f.composition, f.colour, f.print, f.location))
    }
    val (usedUp, onShelf) = shown.partition { it.fabric.usedUp }
    Column(Modifier.padding(padding)) {
        // Only the types in use, so the row stays short.
        if (types.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                types.forEach { t ->
                    FilterChip(
                        selected = active == t, onClick = { filter = if (active == t) null else t },
                        label = { Text(typeLabels.getValue(t)) }, modifier = Modifier.testTag("fabricType-${t.name}"),
                    )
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

@Composable
private fun FabricTile(item: FabricItem, locale: Locale, onOpen: (String) -> Unit) {
    val f = item.fabric.fabric
    PhotoTile(
        item.coverPhotoId, LibraryTab.FABRICS.icon, f.name.ifBlank { stringResource(R.string.untitled) }, tileLine(item.fabric, locale),
        Modifier.testTag("fabric-${f.id}"),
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
    FabricText("colour", R.string.fabric_colour, { it.colour }, { f, v -> f.copy(colour = v.trim()) }),
    FabricText("print", R.string.fabric_print, { it.print }, { f, v -> f.copy(print = v.trim()) }),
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
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val locale = currentLocale
    RecordScreen(
        viewModel, stringResource(R.string.fabric_deleted), onBack, onOpenProject,
        titleOf = { it.fabric.name }, nameOf = { it.fabric.name }, nameLabel = stringResource(R.string.fabric_name),
        onRename = { name -> viewModel.edit { it.copy(name = name.trim()) } },
    ) { item, _ ->
        val f = item.fabric
        PhotoStrip(photos, viewModel::addPhotos, viewModel::deletePhoto, onOpenPhoto, coverId = coverId, pinnedId = f.coverPhotoId, setCover = viewModel::setCover)
        AmountBlock(item, locale) { editing = "amount" }
        val adds = mutableListOf<@Composable () -> Unit>()
        if (f.type != null) {
            EditableChoice(stringResource(R.string.type), f.type, "fabricType", stringResource(R.string.fabric_type_question), FabricType.entries, { it.label }) { t ->
                viewModel.edit { it.copy(type = t) }
            }
        } else adds += { AddChip(stringResource(R.string.type), "add-fabricType") { editing = "type" } }
        FabricTexts.forEachIndexed { i, t ->
            val v = t.value(f)
            if (v.isNotBlank()) EditableText(stringResource(t.label), v, t.key, t.singleLine) { s -> viewModel.edit { t.set(it, s) } }
            else adds += { AddChip(stringResource(t.label), "add-${t.key}") { editing = t.key } }
            // Weight is a number with its unit, after the composition (SPEC 4.4).
            if (i == 0) {
                if (f.weightGsm != null) {
                    EditableValue(stringResource(R.string.fabric_weight), "weight", "${f.weightGsm} ${stringResource(R.string.unit_gsm)}") { editing = "weight" }
                } else adds += { AddChip(stringResource(R.string.fabric_weight), "add-weight") { editing = "weight" } }
            }
        }
        if (adds.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel(stringResource(R.string.project_add_details))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { adds.forEach { it() } }
            }
        }
        when (val key = editing) {
            "amount" -> AmountDialog(f, locale, onSave = { a, w -> viewModel.edit { it.copy(amountCm = a, widthCm = w) }; editing = null }, onDismiss = { editing = null })
            "type" -> ChoiceDialog(stringResource(R.string.fabric_type_question), FabricType.entries, { it.label }, onPick = { t -> viewModel.edit { it.copy(type = t) }; editing = null }, onDismiss = { editing = null })
            "weight" -> WeightDialog(f.weightGsm, onSave = { g -> viewModel.edit { it.copy(weightGsm = g) }; editing = null }, onDismiss = { editing = null })
            null -> Unit
            else -> FabricTexts.firstOrNull { it.key == key }?.let { t ->
                TextDialog(stringResource(t.label), stringResource(t.label), initial = t.value(f), singleLine = t.singleLine, required = false,
                    onSave = { s -> viewModel.edit { t.set(it, s) }; editing = null }, onDismiss = { editing = null })
            }
        }
    }
}

/** "1.8 m left" large, "of 3 m · 150 cm wide" beside it; "Add amount" while none is known (SPEC 4.4). A tap edits both. */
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
            Text(stringResource(R.string.fabric_add_amount), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            wide?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun AmountDialog(fabric: FabricEntity, locale: Locale, onSave: (amountCm: Int?, widthCm: Int?) -> Unit, onDismiss: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf(fabric.amountCm?.let { metresInput(it, locale) }.orEmpty()) }
    var width by rememberSaveable { mutableStateOf(fabric.widthCm?.toString().orEmpty()) }
    FormDialog(
        stringResource(R.string.fabric_amount_width), canSave = validOrBlank(amount, Lengths::parseMetres) && validOrBlank(width, Lengths::parseWhole),
        onSave = { onSave(Lengths.parseMetres(amount), Lengths.parseWhole(width)) }, onDismiss = onDismiss, backSaves = true,
    ) {
        MetresField(amount, { amount = it }, stringResource(R.string.fabric_amount), "field-amount")
        WholeField(width, { width = it }, stringResource(R.string.fabric_width), stringResource(R.string.unit_cm), "field-width")
    }
}

@Composable
private fun WeightDialog(weight: Int?, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(weight?.toString().orEmpty()) }
    FormDialog(stringResource(R.string.fabric_weight), canSave = validOrBlank(text, Lengths::parseWhole), onSave = { onSave(Lengths.parseWhole(text)) }, onDismiss = onDismiss, backSaves = true) {
        WholeField(text, { text = it }, stringResource(R.string.fabric_weight), stringResource(R.string.unit_gsm), "field-weight")
    }
}
