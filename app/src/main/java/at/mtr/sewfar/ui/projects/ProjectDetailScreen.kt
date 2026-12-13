package at.mtr.sewfar.ui.projects

import at.mtr.sewfar.ui.common.currencyOf
import at.mtr.sewfar.data.NewFabric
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
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.ui.common.shareFile
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.material.icons.outlined.ContentCut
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
import androidx.compose.runtime.LaunchedEffect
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
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.LinkedPattern
import at.mtr.sewfar.data.db.doneOn
import at.mtr.sewfar.domain.enumOrNull
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.SearchText
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.EditableValue
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatMetres
import at.mtr.sewfar.ui.common.metresInput
import at.mtr.sewfar.ui.library.MetresField
import at.mtr.sewfar.ui.library.NewFabricDialog
import at.mtr.sewfar.ui.library.fabricLabel
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.domain.Lengths
import androidx.compose.material.icons.outlined.Texture
import at.mtr.sewfar.ui.common.DatePickDialog
import at.mtr.sewfar.ui.common.DetailScaffold
import at.mtr.sewfar.ui.common.EntityPicker
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.FormField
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
import at.mtr.sewfar.ui.photos.CoverThumbnail
import at.mtr.sewfar.ui.photos.PhotoImage
import at.mtr.sewfar.ui.photos.PhotoStrip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Which picker is open; one dialog at a time. Serializable, so an open dialog survives rotating the phone (SPEC 2). */
private sealed interface Picking : java.io.Serializable {
    data object Pattern : Picking
    /** The stash picker (SPEC 3.2, 4.4). */
    data object Fabric : Picking
    /** Amount used of the linked fabric [linkId] (SPEC 3.2). */
    data class FabricUsed(val linkId: String) : Picking
    data object Person : Picking
    data object Setup : Picking
    /** The label picker; [atOpen] = the project's labels when it opened (plus ones created there), kept listed. */
    data class Tag(val atOpen: List<String>) : Picking
    /** Renaming label [name] on every project, then back to the picker [back]. */
    data class RenameTag(val name: String, val back: Tag) : Picking
    /** The "New setting" dialog (SPEC 5.2). */
    data class NewSetup(val draft: SetupDraft) : Picking
    /** "New machine" opened from the "New setting" dialog; back to it with [draft] after (SPEC 5.2). */
    data class SetupNewMachine(val draft: SetupDraft) : Picking
    /** "New pattern" dialog with the typed [name] filled in (SPEC 4.1). */
    data class NewPattern(val name: String) : Picking
    /** "New person" dialog with the typed [name] filled in (SPEC 4.2). */
    data class NewPerson(val name: String) : Picking
    /** Size and adjustments of the linked pattern [linkId] (SPEC 3.2). */
    data class PatternDetails(val linkId: String) : Picking
    data object Rename : Picking
    data object Size : Picking
    data object Notes : Picking
    data object StartDate : Picking
    data object FinishDate : Picking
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
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val deletedText = stringResource(R.string.project_deleted)
    val removedText = stringResource(R.string.removed)
    var picking by rememberSaveable { mutableStateOf<Picking?>(null) }
    var sharing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val untitled = stringResource(R.string.project_untitled)
    val pdfFailed = stringResource(R.string.pdf_failed)
    // The camera may recreate the activity while "New fabric" is open (SPEC 4.4).
    var newFabricName by rememberSaveable { mutableStateOf<String?>(null) }

    // Deleted elsewhere: nothing to show.
    LaunchedEffect(state.loaded, state.project) { if (state.loaded && state.project == null) onBack() }
    val project = state.project ?: return

    fun removeWithUndo(remove: suspend () -> DeletionToken?) {
        scope.launch { remove()?.let { token -> messages.showUndo(removedText, token) } }
    }

    DetailScaffold(
        title = project.name.ifBlank { stringResource(R.string.project_untitled) },
        onBack = onBack,
        onEdit = { picking = Picking.Rename },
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
        onDelete = {
            scope.launch {
                val token = viewModel.delete()
                withContext(Dispatchers.Main) { onBack() }
                if (token != null) messages.showUndo(deletedText, token)
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // The cover on top once there is a photo (SPEC 3.2); a new project starts with the status.
            state.coverPhotoId?.let { cover ->
                BoxWithConstraints(
                    Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenPhoto(cover) }.testTag("cover"),
                ) {
                    PhotoImage(cover, minEdgePx = with(LocalDensity.current) { maxHeight.roundToPx() }, modifier = Modifier.fillMaxSize())
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ProjectStatus.entries.forEachIndexed { i, status ->
                    SegmentedButton(
                        selected = project.status == status,
                        onClick = { viewModel.setStatus(status) },
                        shape = SegmentedButtonDefaults.itemShape(i, ProjectStatus.entries.size),
                        modifier = Modifier.testTag("status-$status"),
                    ) { Text(stringResource(status.label), maxLines = 1) }
                }
            }

            if (trackTime || state.running != null) TimeSection(state, viewModel, onRemove = { id -> removeWithUndo { viewModel.deleteTime(id) } })

            PhotoStrip(
                state.photos, viewModel::addPhotos, viewModel::deletePhoto, onOpenPhoto,
                coverId = state.coverPhotoId, pinnedId = project.coverPhotoId, setCover = viewModel::setCover,
            )

            // Empty sections fold into one "Add details" row below the filled ones (SPEC 3.2).
            val addChips = mutableListOf<@Composable () -> Unit>()

            if (state.patterns.isNotEmpty()) {
                PatternRows(
                    state.patterns,
                    onEdit = { link -> picking = Picking.PatternDetails(link) },
                    onRemove = { link -> removeWithUndo { viewModel.removePattern(link) } },
                    onAdd = { picking = Picking.Pattern },
                )
            } else {
                addChips += { AddChip(stringResource(R.string.project_add_pattern), "addPattern") { picking = Picking.Pattern } }
                // Without patterns the project keeps one size; with them, each pattern has its own (SPEC 3.2).
                if (project.size.isNotBlank()) {
                    EditableValue(stringResource(R.string.project_size), "size", project.size) { picking = Picking.Size }
                } else addChips += { AddChip(stringResource(R.string.project_size), "edit-size") { picking = Picking.Size } }
            }
            // Fabric (SPEC 3.2): the fabrics linked from the stash; anything else goes into the notes.
            if (state.fabrics.isNotEmpty()) {
                FabricRows(
                    state.fabrics,
                    onEdit = { link -> picking = Picking.FabricUsed(link) },
                    onRemove = { link -> removeWithUndo { viewModel.removeFabric(link) } },
                    onAdd = { picking = Picking.Fabric },
                )
            } else addChips += { AddChip(stringResource(R.string.project_add_fabric), "addFabric") { picking = Picking.Fabric } }

            val person = state.person
            if (person != null) {
                Links(stringResource(R.string.project_person), "", "addPerson",
                    listOf(Triple(person.id, person.name, person.id)),
                    onOpen = onOpenPerson,
                    onRemove = { personId ->
                        viewModel.setPerson(null)
                        messages.showUndo(removedText) { viewModel.setPerson(personId) }
                    },
                    onAdd = {}, canAdd = false)
                // Read-only here; they are edited on the person's page (SPEC 3.2).
                val m = state.measurements
                if (m != null && m.valuesCm.isNotEmpty()) {
                    // Collapsed on every visit; a tap on the heading shows them, a tap on them opens the person.
                    var measurementsOpen by rememberSaveable(project.id) { mutableStateOf(false) }
                    Box(Modifier.testTag("measurementsHeader")) {
                        GroupHeader(stringResource(R.string.measurements_from, m.measuredOn.format()), m.valuesCm.size, !measurementsOpen) {
                            measurementsOpen = !measurementsOpen
                        }
                    }
                    if (measurementsOpen) {
                        MeasurementsView(null, m.valuesCm, Modifier.fillMaxWidth().clickable { onOpenPerson(person.id) }.testTag("measurements"))
                    }
                }
            } else addChips += { AddChip(stringResource(R.string.project_add_person), "addPerson") { picking = Picking.Person } }

            if (state.setups.isNotEmpty()) {
                Links(stringResource(R.string.project_setups), stringResource(R.string.project_add_setup), "addSetup",
                    state.setups.map { Triple(it.linkId, setupLabel(it.title, it.machineName), it.setupId) },
                    onOpen = onOpenSetup, onRemove = { link -> removeWithUndo { viewModel.removeSetup(link) } },
                    onAdd = { picking = Picking.Setup })
            } else addChips += { AddChip(stringResource(R.string.project_add_setup), "addSetup") { picking = Picking.Setup } }

            if (state.tags.isNotEmpty()) {
                Links(stringResource(R.string.project_tags), stringResource(R.string.project_add_tag), "addTag",
                    state.tags.map { Triple(it.linkId, it.name, it.linkId) },
                    onOpen = {}, onRemove = { link -> removeWithUndo { viewModel.removeTag(link) } },
                    onAdd = { picking = Picking.Tag(state.tags.map { it.name }) })
            } else addChips += { AddChip(stringResource(R.string.project_add_tag), "addTag") { picking = Picking.Tag(emptyList()) } }

            if (project.notes.isNotBlank()) {
                EditableValue(stringResource(R.string.project_notes), "notes", project.notes) { picking = Picking.Notes }
            } else addChips += { AddChip(stringResource(R.string.project_notes), "edit-notes") { picking = Picking.Notes } }

            AddDetails(addChips)

            // A tap on a date opens the picker (SPEC 3.2).
            val finishedOn = project.doneOn
            if (project.startedOn != null || finishedOn != null) {
                // Value rows like the others, side by side (SPEC 3.2).
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    project.startedOn?.let {
                        Box(Modifier.weight(1f).testTag("startedOn")) {
                            EditableValue(stringResource(R.string.project_started), "startedOn", it.format()) { picking = Picking.StartDate }
                        }
                    }
                    finishedOn?.let {
                        Box(Modifier.weight(1f).testTag("finishedOn")) {
                            EditableValue(stringResource(R.string.project_finished), "finishedOn", it.format()) { picking = Picking.FinishDate }
                        }
                    }
                    if (project.startedOn == null || finishedOn == null) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    when (val p = picking) {
        Picking.Pattern -> {
            val linked = state.patterns.map { it.patternId }.toSet()
            EntityPicker(
                title = stringResource(R.string.picker_choose_pattern),
                items = choices.patterns.filter { it.id !in linked }.map { p ->
                    PickerItem(p.id, p.name, p.designer, listOfNotNull(p.garmentType?.let { stringResource(it.label) })) { CoverThumbnail(choices.patternCovers[p.id], Icons.Outlined.ContentCut, 40.dp) }
                },
                // Typing a linked pattern's name must not offer a duplicate.
                existingNames = choices.patterns.map { it.name },
                onPick = { id -> id?.let(viewModel::addPattern); picking = null },
                onCreate = { name -> picking = Picking.NewPattern(name) },
                onDismiss = { picking = null },
                // Only when none exist at all; with every pattern linked already the general text fits.
                emptyText = stringResource(if (choices.patterns.isEmpty()) R.string.picker_empty_pattern else R.string.picker_empty),
            )
        }
        is Picking.Tag -> {
            // Tags in use plus the starter suggestions (SPEC 3.2); one entry per name, ignoring case.
            val own = state.tags.map { SearchText.fold(it.name) }.toSet()
            // Ticked labels come first, above a line (EntityPicker). The project's labels at opening stay listed, so one
            // unticked by mistake (and now unused) can be ticked again.
            val names = (choices.tags + p.atOpen + stringArrayResource(R.array.tag_suggestions)).distinctBy { SearchText.fold(it) }
                .sortedBy { SearchText.fold(it) }
            val inUse = choices.tags.map { SearchText.fold(it) }.toSet()
            // Several at once: a tap ticks (adds) or unticks (removes, no Undo: tick again) right away.
            EntityPicker(
                title = stringResource(R.string.picker_choose_tag),
                items = names.map { PickerItem(it, it) },
                selected = names.filter { SearchText.fold(it) in own }.toSet(),
                onPick = { name ->
                    val link = state.tags.firstOrNull { SearchText.fold(it.name) == SearchText.fold(name.orEmpty()) }
                    if (link != null) scope.launch { viewModel.removeTag(link.linkId) } else name?.let(viewModel::addTag)
                },
                onCreate = { name -> picking = p.copy(atOpen = p.atOpen + name); viewModel.addTag(name) },
                onDismiss = { picking = null },
                searchHint = stringResource(R.string.tag_search_hint),
                // Labels in use can be renamed (a typo); unused suggestions have nothing to fix.
                editable = names.filter { SearchText.fold(it) in inUse }.toSet(),
                onEdit = { name -> picking = Picking.RenameTag(name, p) },
            )
        }
        is Picking.RenameTag -> TextDialog(
            stringResource(R.string.tag_rename), stringResource(R.string.tag_rename), initial = p.name,
            onSave = { name ->
                viewModel.renameTag(p.name, name)
                picking = p.back.copy(atOpen = p.back.atOpen.map { if (SearchText.fold(it) == SearchText.fold(p.name)) name.trim() else it })
            },
            onDismiss = { picking = p.back },
        )
        Picking.Person -> EntityPicker(
            title = stringResource(R.string.picker_choose_person),
            items = choices.persons.map { PickerItem(it.id, it.name) },
            onPick = { id -> viewModel.setPerson(id); picking = null },
            onCreate = { name -> picking = Picking.NewPerson(name) },
            onDismiss = { picking = null },
            emptyText = stringResource(R.string.picker_empty_person),
        )
        Picking.Setup -> {
            val linked = state.setups.map { it.setupId }.toSet()
            EntityPicker(
                title = stringResource(R.string.picker_choose_setup),
                items = choices.setups.filter { it.id !in linked }.map { PickerItem(it.id, setupLabel(it.title, ""), it.machineName) },
                onPick = { id -> id?.let(viewModel::addSetup); picking = null },
                // Preselected only when there is exactly one machine; it stays visible and changeable (SPEC 5.2).
                onCreate = { title -> picking = Picking.NewSetup(SetupDraft(title, machineId = choices.machines.singleOrNull()?.id)) },
                onDismiss = { picking = null },
                // The same name may exist on another machine, so "New setting" is always offered.
                existingNames = emptyList(),
                createLabel = R.string.picker_create_setup,
                emptyText = stringResource(if (choices.setups.isEmpty()) R.string.picker_empty_setup else R.string.picker_empty),
            )
        }
        is Picking.NewSetup -> SetupDialog(
            p.draft, { picking = Picking.NewSetup(it) }, machines = choices.machines,
            onNewMachine = { picking = Picking.SetupNewMachine(p.draft) },
            onSave = { title, draft, values ->
                val pending = draft.newMachine?.takeIf { draft.machineId == null }
                viewModel.createSetup(title, draft.machineId, pending?.first, pending?.second, values, draft.notes)
                picking = null
            },
            onDismiss = { picking = null },
        )
        is Picking.SetupNewMachine -> NewMachineDialog(
            // The machine is created with the setting, so cancelling the setting leaves none behind (SPEC 5.2).
            withNotes = false,
            onSave = { name, type, _ -> picking = Picking.NewSetup(p.draft.copy(machineId = null, newMachine = name to type)) },
            onDismiss = { picking = Picking.NewSetup(p.draft) },
        )
        is Picking.NewPattern -> NewPatternDialog(
            initialName = p.name, stage = viewModel::stagePhoto,
            onSave = { pattern, photo -> viewModel.createPattern(pattern, photo); picking = null },
            onDismiss = { picking = null },
        )
        is Picking.NewPerson -> NewPersonDialog(
            initialName = p.name,
            onSave = { name, notes, measurements -> viewModel.createPerson(name, notes, measurements); picking = null },
            onDismiss = { picking = null },
        )
        Picking.Rename -> TextDialog(
            stringResource(R.string.project_rename), stringResource(R.string.project_name), initial = project.name,
            onSave = { viewModel.rename(it); picking = null }, onDismiss = { picking = null },
        )
        is Picking.PatternDetails -> state.patterns.firstOrNull { it.linkId == p.linkId }?.let { link ->
            PatternDetailsDialog(
                link,
                onSave = { size, adjustments -> viewModel.setPatternDetails(link.linkId, size, adjustments); picking = null },
                onOpenPattern = { size, adjustments ->
                    viewModel.setPatternDetails(link.linkId, size, adjustments)
                    picking = null
                    onOpenPattern(link.patternId)
                },
                onDismiss = { picking = null },
            )
        } ?: run { picking = null }
        Picking.Size -> TextDialog(
            stringResource(R.string.project_size), stringResource(R.string.project_size), initial = project.size,
            required = false, onSave = { viewModel.setSize(it); picking = null }, onDismiss = { picking = null },
        )
        Picking.Fabric -> {
            val linked = state.fabrics.map { it.fabricId }.toSet()
            EntityPicker(
                title = stringResource(R.string.picker_choose_fabric),
                items = choices.fabrics.filter { it.fabric.id !in linked }.map { f ->
                    PickerItem(
                        f.fabric.id, fabricLabel(f.fabric), f.remainingCm?.let { stringResource(R.string.fabric_left, formatMetres(maxOf(it, 0), currentLocale)) },
                        keywords = listOfNotNull(
                            f.fabric.type?.let { stringResource(it.label) },
                            enumOrNull<FabricColour>(f.fabric.colour)?.let { stringResource(it.label) },
                            enumOrNull<FabricPattern>(f.fabric.print)?.let { stringResource(it.label) },
                            f.fabric.composition, f.fabric.location,
                        ),
                    ) {
                        CoverThumbnail(choices.fabricCovers[f.fabric.id], Icons.Outlined.Texture, 40.dp)
                    }
                },
                existingNames = choices.fabrics.map { it.fabric.name },
                onPick = { id -> id?.let(viewModel::addFabric); picking = null },
                onCreate = { name -> picking = null; newFabricName = name },
                onDismiss = { picking = null },
                emptyText = stringResource(if (choices.fabrics.isEmpty()) R.string.picker_empty_fabric else R.string.picker_empty),
            )
        }
        is Picking.FabricUsed -> state.fabrics.firstOrNull { it.linkId == p.linkId }?.let { link ->
            FabricUsedDialog(
                link,
                onSave = { used -> viewModel.setFabricUsed(link.linkId, used); picking = null },
                onOpenFabric = { used ->
                    viewModel.setFabricUsed(link.linkId, used)
                    picking = null
                    onOpenFabric(link.fabricId)
                },
                onDismiss = { picking = null },
            )
        } ?: run { picking = null }
        Picking.Notes -> TextDialog(
            stringResource(R.string.project_notes), stringResource(R.string.project_notes), initial = project.notes,
            singleLine = false, required = false, onSave = { viewModel.setNotes(it); picking = null }, onDismiss = { picking = null },
        )
        Picking.StartDate -> DatePickDialog(
            project.startedOn ?: LocalDate.now(),
            onPick = { viewModel.setStartedOn(it); picking = null }, onDismiss = { picking = null },
            max = listOfNotNull(LocalDate.now(), project.doneOn).min(),
        )
        Picking.FinishDate -> DatePickDialog(
            project.finishedOn ?: LocalDate.now(),
            onPick = { viewModel.setFinishedOn(it); picking = null }, onDismiss = { picking = null },
            min = project.startedOn, max = LocalDate.now(),
        )
        null -> Unit
    }
    newFabricName?.let { name ->
        NewFabricDialog(
            initialName = name, currency = currencyOf(viewModel.currency.collectAsStateWithLifecycle().value), today = LocalDate.now(), stage = viewModel::stagePhoto,
            onSave = { fabric, photo -> viewModel.createFabric(fabric, photo); newFabricName = null },
            onDismiss = { newFabricName = null },
        )
    }
}

/**
 * The linked patterns, one row each (SPEC 3.2): name · type, below it this project's size and adjustments ("Add size
 * and adjustments" while both are empty); a tap edits them, × unlinks, the chip below links another.
 */
@Composable
private fun PatternRows(patterns: List<LinkedPattern>, onEdit: (String) -> Unit, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.project_patterns))
        patterns.forEach { link ->
            val details = listOfNotNull(
                link.size.takeIf { it.isNotBlank() }?.let { stringResource(R.string.pattern_link_size, it) },
                link.adjustments.takeIf { it.isNotBlank() }?.replace("\n", " · "),
            ).joinToString(" · ")
            LinkRow(
                typedLabel(link.name.ifBlank { stringResource(R.string.untitled) }, link.garmentType?.let { stringResource(it.label) }),
                details.ifEmpty { stringResource(R.string.pattern_link_add_details) }, "pattern-${link.linkId}", "remove-${link.linkId}",
                onEdit = { onEdit(link.linkId) }, onRemove = { onRemove(link.linkId) },
            )
        }
        AddChip(stringResource(R.string.project_add_pattern), "addPattern", onAdd)
    }
}

/**
 * The linked stash fabrics, one row each (SPEC 3.2): name · type, below it "1.2 m used · 1.8 m left" ("Add amount"
 * while empty); a tap edits the amount, × unlinks, the chip below links another.
 */
@Composable
private fun FabricRows(fabrics: List<LinkedFabric>, onEdit: (String) -> Unit, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    val locale = currentLocale
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.project_fabrics))
        fabrics.forEach { link ->
            LinkRow(
                // Named: "Name · Type" like a pattern; unnamed, the label already starts with the type.
                if (link.name.isNotBlank()) typedLabel(link.name, link.type?.let { stringResource(it.label) })
                else fabricLabel(link.name, link.type, link.colour, link.print),
                link.usedCm?.let { used ->
                    listOfNotNull(
                        stringResource(R.string.fabric_link_used, formatMetres(used, locale)),
                        link.remainingCm?.let { stringResource(R.string.fabric_left, formatMetres(maxOf(it, 0), locale)) },
                    ).joinToString(" · ")
                } ?: stringResource(R.string.fabric_link_add_used),
                "fabric-${link.linkId}", "removeFabric-${link.linkId}",
                onEdit = { onEdit(link.linkId) }, onRemove = { onRemove(link.linkId) },
            )
        }
        AddChip(stringResource(R.string.project_add_fabric), "addFabric", onAdd)
    }
}

/** One linked record (SPEC 3.2): [title], [detail] below; a tap edits the link's details, × unlinks. */
@Composable
private fun LinkRow(title: String, detail: String, tag: String, removeTag: String, onEdit: () -> Unit, onRemove: () -> Unit) {
    val editLabel = stringResource(R.string.action_edit)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = editLabel, role = Role.Button, onClick = onEdit).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).testTag(removeTag)) { // 48 dp target (SPEC 10)
            Icon(Icons.Outlined.Close, stringResource(R.string.action_remove))
        }
    }
}

/** Amount used of one linked fabric (SPEC 3.2); back saves, "Open fabric" saves and opens it. */
@Composable
private fun FabricUsedDialog(link: LinkedFabric, onSave: (usedCm: Int?) -> Unit, onOpenFabric: (usedCm: Int?) -> Unit, onDismiss: () -> Unit) {
    val locale = currentLocale
    var used by rememberSaveable { mutableStateOf(link.usedCm?.let { metresInput(it, locale) }.orEmpty()) }
    val valid = used.isBlank() || Lengths.parseMetres(used) != null
    FormDialog(fabricLabel(link.name, link.type, link.colour, link.print), canSave = valid, onSave = { onSave(Lengths.parseMetres(used)) }, onDismiss = onDismiss, backSaves = true) {
        MetresField(used, { used = it }, stringResource(R.string.fabric_link_used_field), "field-used", autoFocus = true, onDone = { if (valid) onSave(Lengths.parseMetres(used)) })
        // Follows the typing; an invalid entry counts as this link's saved amount (SPEC 3.2).
        val amount = link.amountCm
        val left = link.remainingWith(if (valid) Lengths.parseMetres(used) else link.usedCm)
        if (amount != null && left != null) {
            Text(
                if (left >= 0) stringResource(R.string.fabric_link_leaves, formatMetres(left, locale), formatMetres(amount, locale))
                else stringResource(R.string.fabric_link_over, formatMetres(-left, locale)),
                style = MaterialTheme.typography.bodySmall,
                color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        TextButton(onClick = { if (valid) onOpenFabric(Lengths.parseMetres(used)) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("openFabric")) {
            Text(stringResource(R.string.fabric_link_open))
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
    var size by rememberSaveable { mutableStateOf(link.size) }
    var adjustments by rememberSaveable { mutableStateOf(link.adjustments) }
    FormDialog(link.name.ifBlank { stringResource(R.string.untitled) }, canSave = true, onSave = { onSave(size, adjustments) }, onDismiss = onDismiss, backSaves = true) {
        FormField(size, { size = it }, stringResource(R.string.project_size), tag = "field-size", autoFocus = true)
        FormField(adjustments, { adjustments = it }, stringResource(R.string.pattern_link_adjustments), singleLine = false, tag = "field-adjustments")
        // No inner padding, so the button lines up with the fields above.
        TextButton(onClick = { onOpenPattern(size, adjustments) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("openPattern")) {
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
