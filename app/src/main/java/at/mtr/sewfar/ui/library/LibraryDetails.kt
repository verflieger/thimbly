package at.mtr.sewfar.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.ui.common.EditableChoice
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.TextDetail
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.EditableRow
import at.mtr.sewfar.ui.common.MeasurementInputs
import at.mtr.sewfar.ui.photos.ImageSource
import at.mtr.sewfar.ui.photos.StagedPhotoField
import at.mtr.sewfar.data.NewPattern
import java.io.File
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.PatternEntity
import at.mtr.sewfar.data.db.PersonEntity
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.data.db.ProjectPhoto
import at.mtr.sewfar.data.patternCovers
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.domain.MeasurementFields
import at.mtr.sewfar.domain.Measurements
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.parseCm
import at.mtr.sewfar.ui.common.DetailScaffold
import at.mtr.sewfar.ui.common.EditHeader
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.MeasurementsView
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.formatMetres
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatCm
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.measurementLabel
import at.mtr.sewfar.ui.photos.CoverThumbnail
import at.mtr.sewfar.ui.photos.PhotoStrip
import at.mtr.sewfar.ui.photos.ReadOnlyPhotoRow
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A loaded record: null until the first read, then [value] (null = deleted). */
data class Loaded<T>(val value: T?)

/** Shared behaviour of library detail pages: the record, the projects using it, delete with undo (SPEC 4, 5). */
abstract class RecordViewModel<T : Any>(protected val container: AppContainer) : ViewModel() {
    protected val app = container.appScope
    abstract val record: Flow<T?>
    abstract val projectsFlow: Flow<List<ProjectRef>>
    abstract suspend fun delete(): DeletionToken?

    val state: StateFlow<Loaded<T>?> by lazy { record.map { Loaded(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) }
    val projects: StateFlow<List<ProjectRef>> by lazy { projectsFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()) }

    protected fun write(block: suspend () -> Unit) {
        app.launch { block() }
    }

}

/**
 * Frame of a library detail page (SPEC 2): [view] shows the record read-only; its texts are edited in dialogs and
 * state changes (photos, type) apply at once. ✎ in the top bar renames ([nameOf], [onRename]), or calls [onEdit] for
 * records edited in one dialog (machines, settings). Records with a group of
 * values (measurements, setting values) also have a form over a draft of [fieldsOf]: [view] opens it with `openForm`,
 * [onSave] stores it.
 */
@Composable
fun <T : Any> RecordScreen(
    viewModel: RecordViewModel<T>,
    deletedText: String,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    titleOf: @Composable (T) -> String,
    nameOf: (T) -> String = { "" },
    nameLabel: String = "",
    /** False for a fabric (SPEC 4.4): its name may be cleared. */
    nameRequired: Boolean = true,
    onRename: (String) -> Unit = {},
    onEdit: (() -> Unit)? = null,
    fieldsOf: (T) -> Map<String, String> = { emptyMap() },
    onSave: (Map<String, String>) -> Unit = {},
    edit: @Composable ColumnScope.(record: T, draft: Map<String, String>, set: (String, String) -> Unit) -> Unit = { _, _, _ -> },
    /** Extra check before Save is enabled. */
    valid: (Map<String, String>) -> Boolean = { true },
    view: @Composable ColumnScope.(record: T, openForm: () -> Unit) -> Unit,
) {
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf<HashMap<String, String>?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(loaded) { if (loaded != null && loaded?.value == null) onBack() }
    val record = loaded?.value ?: return
    val current = draft
    // Fields that appear while editing (a setting's machine type changed) join the draft; typed values stay.
    val fresh = fieldsOf(record)
    if (current != null && !current.keys.containsAll(fresh.keys)) draft = HashMap(fresh + current)
    DetailScaffold(
        title = titleOf(record),
        onBack = onBack,
        onEdit = onEdit ?: { renaming = true },
        onDelete = {
            scope.launch {
                val token = viewModel.delete()
                withContext(Dispatchers.Main) { onBack() }
                if (token != null) messages.showUndo(deletedText, token)
            }
        },
        editing = current != null,
        dirty = current != null && current != fieldsOf(record),
        canSave = current?.let(valid) ?: true,
        onSave = { current?.let(onSave); draft = null },
        onCancel = { draft = null },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (current != null) {
                edit(record, current) { key, value -> draft = HashMap(current).apply { put(key, value) } }
            } else {
                view(record) { draft = HashMap(fieldsOf(record)) }
                if (projects.isNotEmpty()) {
                    Column {
                        SectionLabel(stringResource(R.string.used_in))
                        projects.forEach { p ->
                            ListItem(
                                leadingContent = { CoverThumbnail(p.coverPhotoId, Icons.Outlined.Checkroom, 48.dp) },
                                headlineContent = { Text(p.name.ifBlank { stringResource(R.string.project_untitled) }) },
                                // A fabric's projects also show the amount used (SPEC 4.4).
                                supportingContent = {
                                    Text(listOfNotNull(stringResource(p.status.label), p.usedCm?.let { formatMetres(it, currentLocale) }).joinToString(" · "))
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable { onOpenProject(p.id) },
                            )
                        }
                    }
                }
            }
        }
    }
    if (renaming) {
        TextDialog(
            stringResource(R.string.action_rename), nameLabel, initial = nameOf(record), required = nameRequired,
            onSave = { onRename(it); renaming = false }, onDismiss = { renaming = false },
        )
    }
}

// ---- Pattern (SPEC 4.1) ----

/**
 * "New pattern" (SPEC 2, 4.1): photo, name (required), type chips (none preselected, a second tap deselects) and
 * designer, then link and notes in "Add details" like on the page; their dialogs take the form's place while open.
 * [stage] processes a chosen photo into the cache; [onSave] gets its path (null without photo).
 */
@Composable
fun NewPatternDialog(
    initialName: String = "", stage: suspend (ImageSource) -> String, onSave: (NewPattern, photoPath: String?) -> Unit, onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var type by rememberSaveable { mutableStateOf<GarmentType?>(null) }
    var designer by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saveable: a recreated dialog has no staging coroutine left to clear it.
    var staging by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // "link" or "notes"
    // Only once: coming back from a field's dialog must not jump to the name and open the keyboard again.
    var focusName by rememberSaveable { mutableStateOf(initialName.isBlank()) }
    val linkLabel = stringResource(R.string.pattern_link)
    val notesLabel = stringResource(R.string.pattern_notes)
    when (editing) {
        "link" -> return TextDialog(
            linkLabel, linkLabel, initial = url, required = false, keyboardType = KeyboardType.Uri,
            onSave = { url = it; editing = null }, onDismiss = { editing = null },
        )
        "notes" -> return TextDialog(
            notesLabel, notesLabel, initial = notes, singleLine = false, required = false,
            onSave = { notes = it; editing = null }, onDismiss = { editing = null },
        )
    }
    FormDialog(
        stringResource(R.string.pattern_new), canSave = name.isNotBlank() && !staging,
        onSave = { onSave(NewPattern(name.trim(), type, designer.trim(), url, notes), photoPath) },
        onDismiss = { photoPath?.let { File(it).delete() }; onDismiss() },
        fullScreen = true,
    ) {
        StagedPhotoField(photoPath, staging, stage, onStaging = { staging = it }) { photoPath = it }
        LabeledTextField(name, { name = it }, stringResource(R.string.pattern_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = focusName)
        LaunchedEffect(Unit) { focusName = false }
        ChipChoice(stringResource(R.string.pattern_type_question), GarmentType.entries, type, { it.label }, "type") { type = if (type == it) null else it }
        LabeledTextField(designer, { designer = it }, stringResource(R.string.pattern_designer), fieldModifier = Modifier.testTag("field-designer"))
        val adds = mutableListOf<@Composable () -> Unit>()
        TextDetail(linkLabel, url, "link", adds) { editing = "link" }
        TextDetail(notesLabel, notes, "notes", adds) { editing = "notes" }
        AddDetails(adds)
    }
}

class PatternViewModel(container: AppContainer, private val id: String) : RecordViewModel<PatternEntity>(container) {
    private val repo = container.patterns
    override val record = repo.observe(id)
    override val projectsFlow = repo.observeProjects(id)
    val photos: StateFlow<List<PhotoEntity>> = container.photos.observe(PhotoOwner.PATTERN, id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** The cover (SPEC 3.5): pinned, else the oldest photo; null without photos. */
    val coverPhotoId: StateFlow<String?> = combine(repo.observe(id), photos) { p, ps -> p?.let { patternCovers(listOf(it), ps)[it.id] } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val projectPhotos: StateFlow<List<ProjectPhoto>> = repo.observeProjectPhotos(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun rename(name: String) = write { repo.edit(id) { it.copy(name = name) } }
    fun setDesigner(text: String) = write { repo.edit(id) { it.copy(designer = text) } }
    fun setUrl(text: String) = write { repo.edit(id) { it.copy(url = text) } }
    fun setNotes(text: String) = write { repo.edit(id) { it.copy(notes = text) } }
    fun setGarmentType(type: GarmentType?) = write { repo.edit(id) { it.copy(garmentType = type) } }

    suspend fun addPhotos(sources: List<() -> InputStream>): Int = container.runInApp {
        sources.count { runCatching { container.photos.add(PhotoOwner.PATTERN, id, it) }.isFailure }
    }

    suspend fun deletePhoto(photoId: String) = container.runInApp { container.photos.delete(photoId) }

    fun setCover(photoId: String?) = write { container.photos.setCover(PhotoOwner.PATTERN, id, photoId) }
}

@Composable
fun PatternScreen(
    viewModel: PatternViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenPhoto: (String) -> Unit,
    onOpenProjectPhoto: (String) -> Unit,
) {
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val projectPhotos by viewModel.projectPhotos.collectAsStateWithLifecycle()
    val coverId by viewModel.coverPhotoId.collectAsStateWithLifecycle()
    RecordScreen(
        viewModel, stringResource(R.string.pattern_deleted), onBack, onOpenProject,
        titleOf = { it.name }, nameOf = { it.name }, nameLabel = stringResource(R.string.pattern_name), onRename = viewModel::rename,
    ) { pattern, _ ->
        // Photos first and empty fields as "Add details", in the order of "New pattern" (SPEC 2, 4.1).
        PhotoStrip(
            photos, viewModel::addPhotos, viewModel::deletePhoto, onOpenPhoto,
            coverId = coverId, pinnedId = pattern.coverPhotoId, setCover = viewModel::setCover,
        )
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableChoice(
            stringResource(R.string.type), pattern.garmentType, "garmentType", stringResource(R.string.pattern_type_question),
            GarmentType.entries, { it.label }, adds, onClear = { viewModel.setGarmentType(null) }, onPick = viewModel::setGarmentType,
        )
        EditableText(stringResource(R.string.pattern_designer), pattern.designer, "designer", adds, singleLine = true, onSave = viewModel::setDesigner)
        val context = LocalContext.current
        val messages = LocalMessages.current
        val noApp = stringResource(R.string.link_no_app)
        EditableText(
            stringResource(R.string.pattern_link), pattern.url, "link", adds, singleLine = true, keyboardType = KeyboardType.Uri,
            trailing = {
                IconButton(onClick = { if (!openLink(context, pattern.url)) messages.show(noApp) }, modifier = Modifier.testTag("openLink")) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.action_open_link))
                }
            },
            onSave = viewModel::setUrl,
        )
        EditableText(stringResource(R.string.pattern_notes), pattern.notes, "notes", adds, onSave = viewModel::setNotes)
        AddDetails(adds)
        if (projectPhotos.isNotEmpty()) {
            ReadOnlyPhotoRow(stringResource(R.string.pattern_project_photos), projectPhotos.map { it.photoId }, onOpenProjectPhoto)
        }
    }
}

/** Opens [url] in the browser, "https://" added when it has no scheme (SPEC 4.1); false when no app can. */
private fun openLink(context: Context, url: String): Boolean =
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in url) url else "https://$url"))) }.isSuccess

// ---- Person (SPEC 4.2) ----

/**
 * "New person" (SPEC 2, 4.2): name (required), then measurements and notes in "Add details" like on the page; their
 * dialogs take the form's place while open. [onSave] gets the valid measurements in cm by key.
 */
@Composable
fun NewPersonDialog(
    initialName: String = "", onSave: (name: String, notes: String, measurementsCm: Map<String, Double>) -> Unit, onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var notes by rememberSaveable { mutableStateOf("") }
    var measured by rememberSaveable { mutableStateOf(mapOf<String, String>()) } // text by key
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // "measurements" or "notes"
    // Only once: coming back from a field's dialog must not jump to the name and open the keyboard again.
    var focusName by rememberSaveable { mutableStateOf(initialName.isBlank()) }
    val notesLabel = stringResource(R.string.person_notes)
    when (editing) {
        "measurements" -> return MeasurementsDialog(measured, onSave = { measured = it; editing = null }, onDismiss = { editing = null })
        "notes" -> return TextDialog(
            notesLabel, notesLabel, initial = notes, singleLine = false, required = false,
            onSave = { notes = it; editing = null }, onDismiss = { editing = null },
        )
    }
    val valuesCm = measured.mapNotNull { (key, text) -> parseCm(text)?.let { key to it } }.toMap()
    FormDialog(
        stringResource(R.string.person_new), canSave = name.isNotBlank(),
        onSave = { onSave(name.trim(), notes, valuesCm) }, onDismiss = onDismiss, fullScreen = true,
    ) {
        LabeledTextField(name, { name = it }, stringResource(R.string.person_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = focusName)
        LaunchedEffect(Unit) { focusName = false }
        val adds = mutableListOf<@Composable () -> Unit>()
        val measurementsLabel = stringResource(R.string.measurements)
        if (valuesCm.isNotEmpty()) EditableRow(measurementsLabel, "measurements", { editing = "measurements" }) { MeasurementsView(null, valuesCm) }
        else adds += { AddChip(measurementsLabel, "add-measurements") { editing = "measurements" } }
        TextDetail(notesLabel, notes, "notes", adds) { editing = "notes" }
        AddDetails(adds)
    }
}

/** The measuring form of "New person" (SPEC 4.2), the same fields as on the page; Save waits for valid numbers. */
@Composable
private fun MeasurementsDialog(initial: Map<String, String>, onSave: (Map<String, String>) -> Unit, onDismiss: () -> Unit) {
    var texts by rememberSaveable { mutableStateOf(initial) }
    FormDialog(
        stringResource(R.string.measurements), canSave = texts.values.all { it.isBlank() || parseCm(it) != null },
        onSave = { onSave(texts) }, onDismiss = onDismiss, backSaves = true, changed = texts != initial, fullScreen = true,
    ) {
        MeasurementInputs({ texts[it].orEmpty() }) { key, text -> texts = texts + (key to text) }
    }
}

/** A person with their newest measurements (SPEC 4.2). */
data class PersonDetail(val person: PersonEntity, val measurements: Measurements?)

class PersonViewModel(container: AppContainer, private val id: String) : RecordViewModel<PersonDetail>(container) {
    private val repo = container.persons
    override val record = combine(repo.observe(id), repo.observeMeasurements(id)) { p, m -> p?.let { PersonDetail(it, m) } }
    override val projectsFlow = repo.observeProjects(id)

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun rename(name: String) = write { repo.edit(id) { it.copy(name = name) } }
    fun setNotes(text: String) = write { repo.edit(id) { it.copy(notes = text) } }

    /** Every `m:<key>` measurement of the form (blank = none; the form only saves valid numbers). */
    fun saveMeasurements(f: Map<String, String>) = write {
        repo.saveMeasurements(id, f.filterKeys { it.startsWith(MeasurePrefix) }.mapNotNull { (k, v) -> parseCm(v)?.let { k.removePrefix(MeasurePrefix) to it } }.toMap())
    }
}

private const val MeasurePrefix = "m:"

@Composable
fun PersonScreen(viewModel: PersonViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit) {
    RecordScreen(
        viewModel, stringResource(R.string.person_deleted), onBack, onOpenProject,
        titleOf = { it.person.name }, nameOf = { it.person.name }, nameLabel = stringResource(R.string.person_name),
        onRename = viewModel::rename,
        fieldsOf = { d -> MeasurementFields.associate { "$MeasurePrefix$it" to (d.measurements?.valuesCm?.get(it)?.let(::formatCm) ?: "") } },
        onSave = viewModel::saveMeasurements,
        valid = { d -> d.values.all { it.isBlank() || parseCm(it) != null } },
        edit = { _, d, set ->
            SectionLabel(stringResource(R.string.measurements))
            MeasurementInputs({ d.getValue("$MeasurePrefix$it") }) { key, text -> set("$MeasurePrefix$key", text) }
        },
    ) { detail, openForm ->
        val m = detail.measurements
        Column {
            EditHeader(stringResource(R.string.measurements), "measurements", openForm)
            if (m != null && m.valuesCm.isNotEmpty()) {
                MeasurementsView(stringResource(R.string.measured_on, m.measuredOn.format()), m.valuesCm, Modifier.clickable(onClick = openForm))
            } else {
                Text(
                    stringResource(R.string.not_measured), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable(onClick = openForm),
                )
            }
        }
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.person_notes), detail.person.notes, "notes", adds, onSave = viewModel::setNotes)
        AddDetails(adds)
    }
}
