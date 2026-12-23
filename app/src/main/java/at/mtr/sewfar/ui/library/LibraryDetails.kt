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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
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
import at.mtr.sewfar.ui.common.contentWidth
import at.mtr.sewfar.ui.common.EditableChoice
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.EditableRow
import at.mtr.sewfar.ui.common.MeasurementInputs
import at.mtr.sewfar.ui.photos.ImageSource
import at.mtr.sewfar.ui.photos.OwnerPhotos
import at.mtr.sewfar.ui.photos.StagedPhotoField
import at.mtr.sewfar.data.NewPattern
import java.io.File
import java.time.LocalDate
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.PatternEntity
import at.mtr.sewfar.data.db.PersonEntity
import at.mtr.sewfar.data.db.ProjectPhoto
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.domain.Measurements
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.parseCm
import at.mtr.sewfar.ui.common.DateField
import at.mtr.sewfar.ui.common.DeleteButton
import at.mtr.sewfar.ui.common.DetailScaffold
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.MeasurementsView
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.numberInput
import at.mtr.sewfar.ui.common.formatAmount
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.photos.CoverThumbnail
import at.mtr.sewfar.ui.photos.PhotoStrip
import at.mtr.sewfar.ui.photos.ReadOnlyPhotoRow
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
 * Frame of a library detail page (SPEC 2): [view] shows the record read-only; its fields are edited alone in dialogs
 * (a group of values in one full-screen form) and state changes (photos, type) apply at once. ✎ in the top bar
 * renames ([nameOf], [onRename]).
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
    /** The kind of a notion (SPEC 4.5), which sets the unit of the amounts under "Used in". */
    notionKindOf: (T) -> NotionKind? = { null },
    view: @Composable ColumnScope.(record: T) -> Unit,
) {
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    var renaming by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(loaded) { if (loaded != null && loaded?.value == null) onBack() }
    val record = loaded?.value ?: return
    DetailScaffold(
        title = titleOf(record),
        onBack = onBack,
        onEdit = { renaming = true },
        onDelete = {
            scope.launch {
                val token = viewModel.delete()
                withContext(Dispatchers.Main) { onBack() }
                if (token != null) messages.showUndo(deletedText, token)
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).contentWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            view(record)
            if (projects.isNotEmpty()) {
                Column {
                    SectionLabel(stringResource(R.string.used_in))
                    projects.forEach { p ->
                        ListItem(
                            leadingContent = { CoverThumbnail(p.coverPhotoId, Icons.Outlined.Checkroom, 48.dp) },
                            headlineContent = { Text(p.name.ifBlank { stringResource(R.string.project_untitled) }) },
                            // A fabric's projects also show the amount used (SPEC 4.4).
                            supportingContent = {
                                Text(listOfNotNull(stringResource(p.status.label), p.usedCm?.let { formatAmount(it, notionKindOf(record)) }).joinToString(" · "))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable { onOpenProject(p.id) },
                        )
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
 * designer, then link and notes in "Add details" like on the page.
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
    FormDialog(
        stringResource(R.string.pattern_new), canSave = name.isNotBlank() && !staging,
        onSave = { onSave(NewPattern(name.trim(), type, designer.trim(), url, notes), photoPath) },
        onDismiss = { photoPath?.let { File(it).delete() }; onDismiss() },
        fullScreen = true,
    ) {
        StagedPhotoField(photoPath, staging, stage, onStaging = { staging = it }) { photoPath = it }
        LabeledTextField(name, { name = it }, stringResource(R.string.pattern_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = initialName.isBlank())
        ChipChoice(stringResource(R.string.pattern_type_question), GarmentType.entries, type, { it.label }, "type") { type = if (type == it) null else it }
        LabeledTextField(designer, { designer = it }, stringResource(R.string.pattern_designer), fieldModifier = Modifier.testTag("field-designer"))
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.pattern_link), url, "link", adds, singleLine = true, keyboardType = KeyboardType.Uri) { url = it }
        EditableText(stringResource(R.string.pattern_notes), notes, "notes", adds) { notes = it }
        AddDetails(adds)
    }
}

class PatternViewModel(container: AppContainer, private val id: String) : RecordViewModel<PatternEntity>(container) {
    private val repo = container.patterns
    override val record = repo.observe(id)
    override val projectsFlow = repo.observeProjects(id)
    val photos = OwnerPhotos(container, PhotoOwner.PATTERN, id, viewModelScope)
    val projectPhotos: StateFlow<List<ProjectPhoto>> = repo.observeProjectPhotos(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun rename(name: String) = write { repo.edit(id) { it.copy(name = name) } }
    fun setDesigner(text: String) = write { repo.edit(id) { it.copy(designer = text) } }
    fun setUrl(text: String) = write { repo.edit(id) { it.copy(url = text) } }
    fun setNotes(text: String) = write { repo.edit(id) { it.copy(notes = text) } }
    fun setGarmentType(type: GarmentType?) = write { repo.edit(id) { it.copy(garmentType = type) } }
}

@Composable
fun PatternScreen(
    viewModel: PatternViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenPhoto: (String) -> Unit,
    onOpenProjectPhoto: (String) -> Unit,
) {
    val projectPhotos by viewModel.projectPhotos.collectAsStateWithLifecycle()
    RecordScreen(
        viewModel, stringResource(R.string.pattern_deleted), onBack, onOpenProject,
        titleOf = { it.name }, nameOf = { it.name }, nameLabel = stringResource(R.string.pattern_name), onRename = viewModel::rename,
    ) { pattern ->
        // Photos first and empty fields as "Add details", in the order of "New pattern" (SPEC 2, 4.1).
        PhotoStrip(viewModel.photos, onOpenPhoto)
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
 * "New person" (SPEC 2, 4.2): name (required), then measurements and notes in "Add details" like on the page.
 * [onSave] gets the valid measurements in cm by key and their date.
 */
@Composable
fun NewPersonDialog(
    initialName: String = "", onDismiss: () -> Unit,
    onSave: (name: String, notes: String, measurementsCm: Map<String, Double>, measuredOn: LocalDate) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var notes by rememberSaveable { mutableStateOf("") }
    var measured by rememberSaveable { mutableStateOf(mapOf<String, String>()) } // text by key
    var measuredOn by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var editingMeasurements by rememberSaveable { mutableStateOf(false) }
    val valuesCm = cmByKey(measured)
    FormDialog(
        stringResource(R.string.person_new), canSave = name.isNotBlank(),
        onSave = { onSave(name.trim(), notes, valuesCm, measuredOn) }, onDismiss = onDismiss, fullScreen = true,
    ) {
        LabeledTextField(name, { name = it }, stringResource(R.string.person_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = initialName.isBlank())
        val adds = mutableListOf<@Composable () -> Unit>()
        val measurementsLabel = stringResource(R.string.measurements)
        if (valuesCm.isNotEmpty()) EditableRow(measurementsLabel, "measurements", { editingMeasurements = true }) {
            MeasurementsView(stringResource(R.string.measured_on, measuredOn.format()), valuesCm)
        }
        else adds += { AddChip(measurementsLabel, "add-measurements") { editingMeasurements = true } }
        EditableText(stringResource(R.string.person_notes), notes, "notes", adds) { notes = it }
        AddDetails(adds)
    }
    if (editingMeasurements) {
        MeasurementsDialog(
            measured, measuredOn, mayBeEmpty = true,
            onSave = { texts, on -> measured = texts; measuredOn = on; editingMeasurements = false }, onDismiss = { editingMeasurements = false },
        )
    }
}

/**
 * The measuring form (SPEC 4.2): new measurements, in "New person" too, or with [onDelete] existing ones to correct.
 * [initial] holds the texts by key, without blank ones. Save waits for valid numbers, at least one unless [mayBeEmpty].
 */
@Composable
private fun MeasurementsDialog(
    initial: Map<String, String>, initialDate: LocalDate, onSave: (texts: Map<String, String>, on: LocalDate) -> Unit, onDismiss: () -> Unit,
    mayBeEmpty: Boolean = false, onDelete: (() -> Unit)? = null,
) {
    var texts by rememberSaveable { mutableStateOf(initial) }
    var date by rememberSaveable { mutableStateOf(initialDate) }
    // What the form opened with: today's date moves on if it stays open past midnight.
    val openedWith = rememberSaveable { initial }
    val openedOn = rememberSaveable { initialDate }
    val canSave = texts.values.all { parseCm(it) != null } && (mayBeEmpty || texts.isNotEmpty())
    val save = { onSave(texts, date) }
    FormDialog(
        stringResource(if (onDelete == null) R.string.measurements else R.string.measurements_correct), canSave = canSave,
        onSave = save, onDismiss = onDismiss, backSaves = true, changed = texts != openedWith || date != openedOn, fullScreen = true,
        actions = { if (onDelete != null) DeleteButton(initialDate.format(), onDelete = onDelete) },
    ) {
        DateField(stringResource(R.string.measured_on_label), date, "measuredOn", max = LocalDate.now()) { date = it }
        MeasurementInputs({ texts[it].orEmpty() }, onDone = { if (canSave) save() }) { key, text ->
            texts = if (text.isBlank()) texts - key else texts + (key to text)
        }
    }
}

/** A person with all their measurements, newest first (SPEC 4.2). */
data class PersonDetail(val person: PersonEntity, val measurements: List<Measurements>)

class PersonViewModel(container: AppContainer, private val id: String) : RecordViewModel<PersonDetail>(container) {
    private val repo = container.persons
    override val record = combine(repo.observe(id), repo.observeMeasurements(id)) { p, m -> p?.let { PersonDetail(it, m) } }
    override val projectsFlow = repo.observeProjects(id)

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun rename(name: String) = write { repo.edit(id) { it.copy(name = name) } }
    fun setNotes(text: String) = write { repo.edit(id) { it.copy(notes = text) } }

    // The measuring form's texts by key; it only saves valid numbers.
    fun addMeasurements(texts: Map<String, String>, on: LocalDate) = write { repo.addMeasurements(id, cmByKey(texts), on) }
    fun correctMeasurements(measurementId: String, texts: Map<String, String>, on: LocalDate) =
        write { repo.correctMeasurements(measurementId, cmByKey(texts), on) }
    suspend fun deleteMeasurements(measurementId: String): DeletionToken? = container.runInApp { repo.deleteMeasurements(measurementId) }
}

private fun cmByKey(texts: Map<String, String>): Map<String, Double> =
    texts.mapNotNull { (key, text) -> parseCm(text)?.let { key to it } }.toMap()

@Composable
fun PersonScreen(viewModel: PersonViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit) {
    var measuring by rememberSaveable { mutableStateOf(false) }
    var correcting by rememberSaveable { mutableStateOf<String?>(null) } // measurement ID
    var earlierOpen by rememberSaveable { mutableStateOf(false) }
    val messages = LocalMessages.current
    val deletedText = stringResource(R.string.measurements_deleted)
    val scope = rememberCoroutineScope()
    RecordScreen(
        viewModel, stringResource(R.string.person_deleted), onBack, onOpenProject,
        titleOf = { it.person.name }, nameOf = { it.person.name }, nameLabel = stringResource(R.string.person_name),
        onRename = viewModel::rename,
    ) { detail ->
        val newest = detail.measurements.firstOrNull()
        // The values group opens one full-screen form (SPEC 2, 4.2).
        EditableRow(stringResource(R.string.measurements), "measurements", { if (newest == null) measuring = true else correcting = newest.id }) {
            if (newest != null) {
                MeasurementsView(stringResource(R.string.measured_on, newest.measuredOn.format()), newest.valuesCm)
            } else {
                Text(stringResource(R.string.not_measured), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (newest != null) AddChip(stringResource(R.string.measure_again), "measureAgain") { measuring = true }
        val earlier = detail.measurements.drop(1)
        if (earlier.isNotEmpty()) {
            Column {
                GroupHeader(stringResource(R.string.measurements_earlier), earlier.size, !earlierOpen) { earlierOpen = !earlierOpen }
                if (earlierOpen) earlier.forEach { m ->
                    Text(
                        m.measuredOn.format(), style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.action_edit)) { correcting = m.id }
                            .heightIn(min = 48.dp).wrapContentHeight().testTag("earlierMeasurements"),
                    )
                }
            }
        }
        val locale = currentLocale
        // Exact, not rounded like on the page: saving them unchanged must store nothing (SPEC 4.2).
        fun textsOf(m: Measurements?) = m?.valuesCm.orEmpty().mapValues { numberInput(it.value.toBigDecimal(), locale) }
        if (measuring) {
            MeasurementsDialog(
                textsOf(newest), LocalDate.now(),
                // A second tap on Save before the form closes adds nothing.
                onSave = { texts, on -> if (measuring) viewModel.addMeasurements(texts, on); measuring = false }, onDismiss = { measuring = false },
            )
        }
        detail.measurements.firstOrNull { it.id == correcting }?.let { m ->
            MeasurementsDialog(
                textsOf(m), m.measuredOn,
                onSave = { texts, on -> viewModel.correctMeasurements(m.id, texts, on); correcting = null }, onDismiss = { correcting = null },
                onDelete = {
                    correcting = null
                    scope.launch { viewModel.deleteMeasurements(m.id)?.let { messages.showUndo(deletedText, it) } }
                },
            )
        }
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.person_notes), detail.person.notes, "notes", adds, onSave = viewModel::setNotes)
        AddDetails(adds)
    }
}
