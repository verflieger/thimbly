package at.mtr.sewfar.ui.projects

import at.mtr.sewfar.ui.common.contentWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.ui.common.shareFile
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.R
import at.mtr.sewfar.data.ProjectDetailState
import at.mtr.sewfar.data.db.LinkedPattern
import at.mtr.sewfar.data.db.endedOn
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.SearchText
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.EditableValue
import at.mtr.sewfar.ui.common.DatePickDialog
import at.mtr.sewfar.ui.common.CloseWhen
import at.mtr.sewfar.ui.common.DetailScaffold
import at.mtr.sewfar.ui.common.EntityPicker
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.FormField
import at.mtr.sewfar.ui.common.rememberField
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.MeasurementsView
import at.mtr.sewfar.ui.common.PickerItem
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.library.NewMachineDialog
import at.mtr.sewfar.ui.library.NewPatternDialog
import at.mtr.sewfar.ui.library.NewPersonDialog
import at.mtr.sewfar.ui.library.SetupDialog
import at.mtr.sewfar.ui.library.SetupDraft
import at.mtr.sewfar.ui.library.Stash
import at.mtr.sewfar.ui.photos.CoverThumbnail
import at.mtr.sewfar.ui.photos.PhotoImage
import at.mtr.sewfar.ui.photos.PhotoStrip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The page's own open dialog; each section below holds its own. */
private enum class PageDialog { RENAME, START_DATE, FINISH_DATE }

/** The statuses with a button; a project is abandoned from the menu (SPEC 3.2). */
private val StatusButtons = ProjectStatus.entries - ProjectStatus.ABANDONED

/** The ⋮ menu of the top bar (SPEC 3.2). */
@Composable
private fun ProjectMenu(onAbandon: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("projectMenu")) {
            Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more))
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.project_abandon)) },
                onClick = { open = false; onAbandon() }, modifier = Modifier.testTag("abandon"),
            )
        }
    }
}

/** One project on one screen, edited in place (SPEC 3). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectDetailScreen(
    viewModel: ProjectDetailViewModel,
    /** Off: no Time section, unless this project's timer is running (SPEC 9). */
    trackTime: Boolean,
    onBack: () -> Unit,
    onOpenPhoto: (String) -> Unit,
    onOpenPattern: (String) -> Unit,
    onOpenPerson: (String) -> Unit,
    onOpenSetup: (String) -> Unit,
    onOpenFabric: (String) -> Unit,
    onOpenProject: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<PageDialog?>(null) }
    var sharing by remember { mutableStateOf(false) }
    // "Sew again" is storing and opening the new project: stays set once stored, as this page then closes (SPEC 3.2).
    var sewingAgain by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val untitled = stringResource(R.string.project_untitled)
    val pdfFailed = stringResource(R.string.pdf_failed)
    val createdText = stringResource(R.string.project_created)

    // Deleted elsewhere: nothing to show.
    CloseWhen(state.loaded && state.project == null, onBack)
    val project = state.project ?: return

    DetailScaffold(
        title = project.name.ifBlank { stringResource(R.string.project_untitled) },
        onBack = onBack,
        onEdit = { dialog = PageDialog.RENAME },
        deleteNote = stringResource(R.string.project_delete_used).takeIf { state.fabrics.any { !it.planned && (it.usedCm ?: 0.0) > 0 } },
        actions = {
            if (sharing) {
                IconButton(onClick = {}, enabled = false) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
            } else IconButton(onClick = {
                sharing = true
                scope.launch {
                    try {
                        shareFile(context, ProjectPdf.fileName(project.name, untitled), "application/pdf") { viewModel.writePdf(resources, it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { // e.g. an unreadable photo or a full cache
                        messages.show(pdfFailed)
                    } finally {
                        sharing = false
                    }
                }
            }, modifier = Modifier.testTag("sharePdf")) { Icon(Icons.Outlined.Share, stringResource(R.string.action_share_pdf)) }
        },
        // Only a project in progress can be abandoned (SPEC 3.2).
        menu = { if (project.status == ProjectStatus.IN_PROGRESS) ProjectMenu(onAbandon = viewModel::abandon) },
        onDelete = {
            val deleted = viewModel.delete()
            scope.launch { if (deleted.await() != null) withContext(Dispatchers.Main) { onBack() } }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .contentWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // The cover on top once there is a photo (SPEC 3.2); a new project starts with the status.
            state.coverPhotoId?.let { cover ->
                BoxWithConstraints(
                    Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenPhoto(cover) }.testTag("cover"),
                ) {
                    // The long side of a portrait photo (3:4) that fills the frame's width.
                    PhotoImage(cover, minEdgePx = with(LocalDensity.current) { (maxWidth * 4 / 3).roundToPx() }, modifier = Modifier.fillMaxSize())
                }
            }
            // "Sew again" belongs to Done, so it stands close below the status (SPEC 3.2).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (project.status == ProjectStatus.ABANDONED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            project.endedOn?.let { stringResource(R.string.project_abandoned_on, it.format()) } ?: stringResource(project.status.label),
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).testTag("abandonedOn"),
                        )
                        TextButton(onClick = { viewModel.setStatus(ProjectStatus.IN_PROGRESS) }, modifier = Modifier.testTag("resume")) {
                            Text(stringResource(R.string.project_resume))
                        }
                    }
                } else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    StatusButtons.forEachIndexed { i, status ->
                        SegmentedButton(
                            selected = project.status == status,
                            onClick = { viewModel.setStatus(status) },
                            shape = SegmentedButtonDefaults.itemShape(i, StatusButtons.size),
                            modifier = Modifier.testTag("status-$status"),
                        ) { Text(stringResource(status.label), maxLines = 1) }
                    }
                }
                if (project.status == ProjectStatus.DONE) {
                    AddChip(stringResource(R.string.project_sew_again), "sewAgain") {
                        if (!sewingAgain) {
                            sewingAgain = true
                            val created = viewModel.sewAgain()
                            scope.launch {
                                val id = created.await()
                                if (id == null) sewingAgain = false else withContext(Dispatchers.Main) {
                                    onOpenProject(id)
                                    messages.show(createdText)
                                }
                            }
                        }
                    }
                }
            }

            if (trackTime || state.running != null) TimeSection(state, viewModel, onRemove = viewModel::deleteTime)

            PhotoStrip(viewModel.photos, onOpenPhoto)

            // Empty sections fold into one "Add details" row below the filled ones (SPEC 3.2).
            val addChips = mutableListOf<@Composable () -> Unit>()

            PatternSection(state, viewModel, addChips, onRemove = viewModel::removePattern, onOpenPattern = onOpenPattern)
            Stash.entries.forEach { stash ->
                FabricSection(
                    stash, state, viewModel, addChips,
                    onRemove = viewModel::removeFabric, onOpenFabric = onOpenFabric,
                )
            }

            PersonSection(state, viewModel, addChips, onRemove = viewModel::removePerson, onOpenPerson = onOpenPerson)
            SetupSection(state, viewModel, addChips, onRemove = viewModel::removeSetup, onOpenSetup = onOpenSetup)
            TagSection(state, viewModel, addChips, onRemove = viewModel::removeTag)

            EditableText(stringResource(R.string.project_notes), project.notes, "notes", addChips, onSave = viewModel::setNotes)

            AddDetails(addChips)

            // A tap on a date opens the picker (SPEC 3.2).
            val finishedOn = project.endedOn
            if (project.startedOn != null || finishedOn != null) {
                // Value rows like the others, side by side (SPEC 3.2).
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    project.startedOn?.let {
                        Box(Modifier.weight(1f).testTag("startedOn")) {
                            EditableValue(stringResource(R.string.project_started), "startedOn", it.format()) { dialog = PageDialog.START_DATE }
                        }
                    }
                    finishedOn?.let {
                        Box(Modifier.weight(1f).testTag("finishedOn")) {
                            EditableValue(stringResource(if (project.status == ProjectStatus.DONE) R.string.project_finished else project.status.label), "finishedOn", it.format()) { dialog = PageDialog.FINISH_DATE }
                        }
                    }
                    if (project.startedOn == null || finishedOn == null) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    when (dialog) {
        PageDialog.RENAME -> TextDialog(
            stringResource(R.string.project_rename), stringResource(R.string.project_name), initial = project.name,
            onSave = { viewModel.rename(it); dialog = null }, onDismiss = { dialog = null },
        )
        PageDialog.START_DATE -> DatePickDialog(
            project.startedOn ?: LocalDate.now(),
            onPick = { viewModel.setStartedOn(it); dialog = null }, onDismiss = { dialog = null },
            max = listOfNotNull(LocalDate.now(), project.endedOn).min(),
        )
        PageDialog.FINISH_DATE -> DatePickDialog(
            project.finishedOn ?: LocalDate.now(),
            onPick = { viewModel.setFinishedOn(it); dialog = null }, onDismiss = { dialog = null },
            min = project.startedOn, max = LocalDate.now(),
        )
        null -> Unit
    }
}

/** The patterns section's open dialog. Serializable, so it survives rotating the phone (SPEC 2), like those of the sections below. */
private sealed interface PatternDialog : java.io.Serializable {
    data object Picker : PatternDialog
    /** "New pattern" with the typed [name] filled in (SPEC 4.1). */
    data class New(val name: String) : PatternDialog
    /** Size and adjustments of the linked pattern [linkId] (SPEC 3.2). */
    data class Details(val linkId: String) : PatternDialog
}

/**
 * The linked patterns, one row each (SPEC 3.2): name · type, below it this project's size and adjustments ("Add size
 * and adjustments" while both are empty); a tap edits them, × unlinks, the chip below links another. Without patterns
 * a chip in [adds] and the project's own size.
 */
@Composable
private fun PatternSection(
    state: ProjectDetailState, viewModel: ProjectDetailViewModel, adds: MutableList<@Composable () -> Unit>,
    onRemove: (String) -> Unit, onOpenPattern: (String) -> Unit,
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<PatternDialog?>(null) }
    if (state.patterns.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(stringResource(R.string.project_patterns))
            state.patterns.forEach { link ->
                val details = listOfNotNull(
                    link.size.takeIf { it.isNotBlank() }?.let { stringResource(R.string.pattern_link_size, it) },
                    link.adjustments.takeIf { it.isNotBlank() }?.replace("\n", " · "),
                ).joinToString(" · ")
                LinkRow(
                    typedLabel(link.name.ifBlank { stringResource(R.string.untitled) }, link.garmentType?.let { stringResource(it.label) }),
                    details.ifEmpty { stringResource(R.string.pattern_link_add_details) }, "pattern-${link.linkId}", "remove-${link.linkId}",
                    onEdit = { dialog = PatternDialog.Details(link.linkId) }, onRemove = { onRemove(link.linkId) },
                )
            }
            AddChip(stringResource(R.string.project_add_pattern), "addPattern") { dialog = PatternDialog.Picker }
        }
    } else {
        adds += { AddChip(stringResource(R.string.project_add_pattern), "addPattern") { dialog = PatternDialog.Picker } }
        // Without patterns the project keeps one size; with them, each pattern has its own (SPEC 3.2).
        EditableText(stringResource(R.string.project_size), state.project?.size.orEmpty(), "size", adds, singleLine = true, onSave = viewModel::setSize)
    }

    when (val d = dialog) {
        PatternDialog.Picker -> EntityPicker(
            title = stringResource(R.string.picker_choose_pattern),
            items = choices.patterns.map { p ->
                PickerItem(p.id, p.name, p.designer, listOfNotNull(p.designer, p.garmentType?.let { stringResource(it.label) })) { CoverThumbnail(choices.patternCovers[p.id], Icons.Outlined.ContentCut, 40.dp) }
            },
            linked = state.patterns.map { it.patternId }.toSet(),
            onPick = { id -> viewModel.addPattern(id); dialog = null },
            onCreate = { name -> dialog = PatternDialog.New(name) },
            onDismiss = { dialog = null },
            emptyText = stringResource(R.string.picker_empty_pattern),
        )
        is PatternDialog.New -> NewPatternDialog(
            initialName = d.name, prepare = viewModel::preparePhoto,
            onSave = { pattern, photo -> viewModel.createPattern(pattern, photo); dialog = null },
            onDismiss = { dialog = null },
        )
        is PatternDialog.Details -> state.patterns.firstOrNull { it.linkId == d.linkId }?.let { link ->
            PatternDetailsDialog(
                link,
                onSave = { size, adjustments -> viewModel.setPatternDetails(link.linkId, size, adjustments); dialog = null },
                onOpenPattern = { size, adjustments ->
                    viewModel.setPatternDetails(link.linkId, size, adjustments)
                    dialog = null
                    onOpenPattern(link.patternId)
                },
                onDismiss = { dialog = null },
            )
        } ?: run { dialog = null }
        null -> Unit
    }
}

/** The person section's open dialog. */
private sealed interface PersonDialog : java.io.Serializable {
    data object Picker : PersonDialog
    /** "New person" with the typed [name] filled in (SPEC 4.2). */
    data class New(val name: String) : PersonDialog
}

/** Who the project is for, with their measurements (SPEC 3.2); without a person only a chip in [adds]. */
@Composable
private fun PersonSection(
    state: ProjectDetailState, viewModel: ProjectDetailViewModel, adds: MutableList<@Composable () -> Unit>,
    onRemove: (String) -> Unit, onOpenPerson: (String) -> Unit,
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<PersonDialog?>(null) }
    val person = state.person
    if (person != null) {
        Links(stringResource(R.string.project_person), "", "addPerson",
            listOf(Triple(person.id, person.name, person.id)),
            onOpen = onOpenPerson,
            onRemove = onRemove,
            onAdd = {}, canAdd = false)
        // Read-only here; they are edited on the person's page (SPEC 3.2).
        val m = state.measurements
        if (m != null && m.valuesCm.isNotEmpty()) {
            // Collapsed on every visit; a tap on the heading shows them, a tap on them opens the person.
            var measurementsOpen by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.testTag("measurementsHeader")) {
                GroupHeader(stringResource(R.string.measurements_from, m.measuredOn.format()), m.valuesCm.size, !measurementsOpen) {
                    measurementsOpen = !measurementsOpen
                }
            }
            if (measurementsOpen) {
                MeasurementsView(null, m.valuesCm, Modifier.fillMaxWidth().clickable { onOpenPerson(person.id) }.testTag("measurements"))
            }
        }
    } else adds += { AddChip(stringResource(R.string.project_add_person), "addPerson") { dialog = PersonDialog.Picker } }

    when (val d = dialog) {
        PersonDialog.Picker -> EntityPicker(
            title = stringResource(R.string.picker_choose_person),
            items = choices.persons.map { PickerItem(it.id, it.name) },
            onPick = { id -> viewModel.setPerson(id); dialog = null },
            onCreate = { name -> dialog = PersonDialog.New(name) },
            onDismiss = { dialog = null },
            emptyText = stringResource(R.string.picker_empty_person),
        )
        is PersonDialog.New -> NewPersonDialog(
            initialName = d.name,
            onSave = { name, notes, measurements, measuredOn -> viewModel.createPerson(name, notes, measurements, measuredOn); dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

/** The settings section's open dialog. */
private sealed interface SetupSectionDialog : java.io.Serializable {
    data object Picker : SetupSectionDialog
    /** "New setting" (SPEC 5.2). */
    data class New(val draft: SetupDraft) : SetupSectionDialog
    /** "New machine" opened from "New setting"; back to it with [draft] after (SPEC 5.2). */
    data class NewMachine(val draft: SetupDraft) : SetupSectionDialog
}

/** The linked machine settings (SPEC 3.2); without any only a chip in [adds]. */
@Composable
private fun SetupSection(
    state: ProjectDetailState, viewModel: ProjectDetailViewModel, adds: MutableList<@Composable () -> Unit>,
    onRemove: (String) -> Unit, onOpenSetup: (String) -> Unit,
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<SetupSectionDialog?>(null) }
    if (state.setups.isNotEmpty()) {
        Links(stringResource(R.string.project_setups), stringResource(R.string.project_add_setup), "addSetup",
            state.setups.map { Triple(it.linkId, setupLabel(it.title, it.machineName), it.setupId) },
            onOpen = onOpenSetup, onRemove = onRemove, onAdd = { dialog = SetupSectionDialog.Picker })
    } else adds += { AddChip(stringResource(R.string.project_add_setup), "addSetup") { dialog = SetupSectionDialog.Picker } }

    when (val d = dialog) {
        SetupSectionDialog.Picker -> EntityPicker(
            title = stringResource(R.string.picker_choose_setup),
            items = choices.setups.map { PickerItem(it.id, setupLabel(it.title, ""), it.machineName, listOf(it.machineName)) },
            linked = state.setups.map { it.setupId }.toSet(),
            onPick = { id -> viewModel.addSetup(id); dialog = null },
            // Preselected only when there is exactly one machine; it stays visible and changeable (SPEC 5.2).
            onCreate = { title -> dialog = SetupSectionDialog.New(SetupDraft(title, machineId = choices.machines.singleOrNull()?.id)) },
            onDismiss = { dialog = null },
            // The same name may exist on another machine, so "New setting" is always offered.
            existingNames = emptyList(),
            createLabel = R.string.picker_create_setup,
            emptyText = stringResource(R.string.picker_empty_setup),
        )
        is SetupSectionDialog.New -> SetupDialog(
            d.draft, machines = choices.machines,
            onNewMachine = { dialog = SetupSectionDialog.NewMachine(it) },
            onSave = { draft, values ->
                val pending = draft.newMachine?.takeIf { draft.machineId == null }
                viewModel.createSetup(draft.title, draft.machineId, pending?.first, pending?.second, values, draft.notes)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is SetupSectionDialog.NewMachine -> NewMachineDialog(
            // The machine is created with the setting, so cancelling the setting leaves none behind (SPEC 5.2).
            withNotes = false,
            onSave = { name, type, _ -> dialog = SetupSectionDialog.New(d.draft.copy(machineId = null, newMachine = name to type)) },
            onDismiss = { dialog = SetupSectionDialog.New(d.draft) },
        )
        null -> Unit
    }
}

/** The labels section's open dialog. */
private sealed interface TagDialog : java.io.Serializable {
    /** [atOpen] = the project's labels when it opened (plus ones created there), kept listed. */
    data class Picker(val atOpen: List<String>) : TagDialog
    /** Renaming label [name] on every project, then back to the picker [back]. */
    data class Rename(val name: String, val back: Picker) : TagDialog
}

/** The project's labels (SPEC 3.2); without any only a chip in [adds]. */
@Composable
private fun TagSection(
    state: ProjectDetailState, viewModel: ProjectDetailViewModel, adds: MutableList<@Composable () -> Unit>, onRemove: (String) -> Unit,
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<TagDialog?>(null) }
    if (state.tags.isNotEmpty()) {
        Links(stringResource(R.string.project_tags), stringResource(R.string.project_add_tag), "addTag",
            state.tags.map { Triple(it.linkId, it.name, it.linkId) },
            onOpen = {}, onRemove = onRemove, onAdd = { dialog = TagDialog.Picker(state.tags.map { it.name }) })
    } else adds += { AddChip(stringResource(R.string.project_add_tag), "addTag") { dialog = TagDialog.Picker(emptyList()) } }

    when (val d = dialog) {
        is TagDialog.Picker -> {
            // Tags in use plus the starter suggestions (SPEC 3.2); one entry per name, ignoring case.
            val own = state.tags.map { SearchText.fold(it.name) }.toSet()
            // Ticked labels come first, above a line (EntityPicker). The project's labels at opening stay listed, so one
            // unticked by mistake (and now unused) can be ticked again.
            val names = (choices.tags + d.atOpen + stringArrayResource(R.array.tag_suggestions)).distinctBy { SearchText.fold(it) }
                .sortedBy { SearchText.fold(it) }
            val inUse = choices.tags.map { SearchText.fold(it) }.toSet()
            // Several at once: a tap ticks (adds) or unticks (removes, no Undo: tick again) right away.
            EntityPicker(
                title = stringResource(R.string.picker_choose_tag),
                items = names.map { PickerItem(it, it) },
                selected = names.filter { SearchText.fold(it) in own }.toSet(),
                onPick = { name ->
                    val link = state.tags.firstOrNull { SearchText.fold(it.name) == SearchText.fold(name) }
                    if (link != null) viewModel.untickTag(link.linkId) else viewModel.addTag(name)
                },
                onCreate = { name -> dialog = d.copy(atOpen = d.atOpen + name); viewModel.addTag(name) },
                onDismiss = { dialog = null },
                searchHint = stringResource(R.string.tag_search_hint),
                // Labels in use can be renamed (a typo); unused suggestions have nothing to fix.
                editable = names.filter { SearchText.fold(it) in inUse }.toSet(),
                onEdit = { name -> dialog = TagDialog.Rename(name, d) },
            )
        }
        is TagDialog.Rename -> TextDialog(
            stringResource(R.string.tag_rename), stringResource(R.string.tag_rename), initial = d.name,
            onSave = { name ->
                viewModel.renameTag(d.name, name)
                dialog = d.back.copy(atOpen = d.back.atOpen.map { if (SearchText.fold(it) == SearchText.fold(d.name)) name.trim() else it })
            },
            onDismiss = { dialog = d.back },
        )
        null -> Unit
    }
}

/** One linked record (SPEC 3.2): [title], [detail] below unless null; a tap edits the link's details, × unlinks. */
@Composable
internal fun LinkRow(title: String, detail: String?, tag: String, removeTag: String, onEdit: () -> Unit, onRemove: () -> Unit) {
    val editLabel = stringResource(R.string.action_edit)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = editLabel, role = Role.Button, onClick = onEdit).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(
                detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).testTag(removeTag)) { // 48 dp target (SPEC 10)
            Icon(Icons.Outlined.Close, stringResource(R.string.action_remove))
        }
    }
}

/** Size and adjustments of one linked pattern (SPEC 3.2); back saves, "Open pattern" saves and opens it. */
@Composable
private fun PatternDetailsDialog(
    link: LinkedPattern,
    onSave: (size: String, adjustments: String) -> Unit,
    onOpenPattern: (size: String, adjustments: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val size = rememberField(link.size)
    val adjustments = rememberField(link.adjustments)
    FormDialog(
        link.name.ifBlank { stringResource(R.string.untitled) }, listOf(size, adjustments),
        onSave = { onSave(size.value, adjustments.value) }, onDismiss = onDismiss, backSaves = true,
    ) {
        FormField(size, stringResource(R.string.project_size), "field-size", autoFocus = true)
        FormField(adjustments, stringResource(R.string.pattern_link_adjustments), "field-adjustments", singleLine = false)
        // No inner padding, so the button lines up with the fields above.
        TextButton(onClick = { save { onOpenPattern(size.value, adjustments.value) } }, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("openPattern")) {
            Text(stringResource(R.string.pattern_link_open))
        }
    }
}


@Composable
internal fun setupLabel(title: String, machineName: String): String = typedLabel(title.ifBlank { stringResource(R.string.setup_untitled) }, machineName)

/** A chip label with what it belongs to or is: "Setting · Machine", "Pattern · Type". */
internal fun typedLabel(name: String, detail: String?): String = if (detail.isNullOrBlank()) name else "$name · $detail"

/**
 * A labelled row of linked items: tap opens one, × removes it, the add chip links another.
 * [items] are (key for removal, label, ID to open).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Links(
    title: String,
    addLabel: String,
    addTag: String,
    items: List<Triple<String, String, String>>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
    canAdd: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (key, label, openId) ->
                InputChip(
                    selected = false,
                    onClick = { onOpen(openId) },
                    // The × target overlaps the label's end; a wide enough label keeps a tap on a short name ("Lena") opening it.
                    label = { Text(label.ifBlank { "…" }, Modifier.widthIn(min = 48.dp), textAlign = TextAlign.Center) },
                    // A 48 dp target, so a tap meant for × never opens the item instead (SPEC 10); it overflows the
                    // icon's 18 dp slot so the chip keeps its normal height.
                    trailingIcon = {
                        Box(
                            Modifier
                                .layout { m, _ ->
                                    val target = m.measure(Constraints.fixed(48.dp.roundToPx(), 48.dp.roundToPx()))
                                    val slot = 18.dp.roundToPx()
                                    layout(slot, slot) { target.place((slot - target.width) / 2, (slot - target.height) / 2) }
                                }
                                .clickable { onRemove(key) }
                                .testTag("remove-$key"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.action_remove), Modifier.size(18.dp))
                        }
                    },
                )
            }
            if (canAdd) AddChip(addLabel, addTag, onAdd)
        }
    }
}
