package at.mtr.sewfar.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.data.db.MachineEntity
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.data.db.SetupEntity
import at.mtr.sewfar.data.db.SetupRow
import at.mtr.sewfar.domain.MachineTemplates
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.ui.common.EditHeader
import at.mtr.sewfar.ui.common.ChipChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.EditableValue
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.TextDetail
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.FormField
import at.mtr.sewfar.ui.common.ReadOnlyField
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.fieldLabel
import at.mtr.sewfar.ui.common.label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

// ---- Machine (SPEC 5.1) ----

class MachineViewModel(container: AppContainer, private val id: String) : RecordViewModel<MachineEntity>(container) {
    private val repo = container.machines
    override val record = repo.observe(id)
    override val projectsFlow = emptyFlow<List<ProjectRef>>()
    val setups: StateFlow<List<SetupRow>> = repo.observeSetups().map { all -> all.filter { it.machineId == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override suspend fun delete() = container.runInApp { repo.delete(id) }

    fun save(name: String, notes: String) = write { repo.edit(id) { it.copy(name = name, notes = notes) } }
    fun createSetup(title: String, values: Map<String, String>, notes: String) = write { repo.createSetup(id, title, values, notes) }

    /** The open "New setting" dialog; here so it survives rotating the phone. */
    val newSetup = MutableStateFlow<SetupDraft?>(null)
}

@Composable
fun MachineScreen(viewModel: MachineViewModel, onBack: () -> Unit, onOpenSetup: (String) -> Unit) {
    val setups by viewModel.setups.collectAsStateWithLifecycle()
    val newSetup by viewModel.newSetup.collectAsStateWithLifecycle()
    val machine = viewModel.state.collectAsStateWithLifecycle().value?.value
    var editing by rememberSaveable { mutableStateOf(false) }
    RecordScreen(
        viewModel, stringResource(R.string.machine_deleted), onBack, onOpenProject = {},
        titleOf = { it.name }, onEdit = { editing = true },
    ) { machine, _ ->
        // A machine never changes kind: the type is picked when it is created (SPEC 5.1).
        ReadOnlyField(stringResource(R.string.type), stringResource(machine.type.label))
        val adds = mutableListOf<@Composable () -> Unit>()
        TextDetail(stringResource(R.string.machine_notes), machine.notes, "notes", adds) { editing = true }
        AddDetails(adds)
        Column {
            SectionLabel(stringResource(R.string.machine_setups))
            setups.forEach { setup ->
                ListItem(
                    headlineContent = { Text(setup.title.ifBlank { stringResource(R.string.setup_untitled) }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onOpenSetup(setup.id) },
                )
            }
            AssistChip(
                onClick = { viewModel.newSetup.value = SetupDraft("") },
                label = { Text(stringResource(R.string.setup_new)) },
                leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) },
                modifier = Modifier.testTag("newSetup"),
            )
        }
    }
    if (editing && machine != null) {
        EditMachineDialog(machine, onSave = { name, notes -> editing = false; viewModel.save(name, notes) }, onDismiss = { editing = false })
    }
    val draft = newSetup
    val fixed = machine
    if (draft != null && fixed != null) {
        SetupDialog(
            draft, { viewModel.newSetup.value = it }, machines = listOf(fixed), fixed = fixed, onNewMachine = {},
            onSave = { title, d, values -> viewModel.newSetup.value = null; viewModel.createSetup(title, values, d.notes) },
            onDismiss = { viewModel.newSetup.value = null },
        )
    }
}

// ---- Setting (SPEC 5.2) ----

data class SetupDetail(val setup: SetupEntity, val machine: MachineEntity?, val values: Map<String, String>)

class SetupViewModel(container: AppContainer, private val id: String) : RecordViewModel<SetupDetail>(container) {
    private val repo = container.machines
    override val record = combine(repo.observeSetup(id), repo.observeAll(), repo.observeValues(id)) { setup, machines, values ->
        setup?.let { s -> SetupDetail(s, machines.firstOrNull { it.id == s.machineId }, values.associate { it.key to it.value }) }
    }
    override val projectsFlow = repo.observeSetupProjects(id)

    override suspend fun delete() = container.runInApp { repo.deleteSetup(id) }

    /** The open "Edit setting" dialog; here so it survives rotating the phone. */
    val editing = MutableStateFlow<SetupDraft?>(null)

    fun startEditing(d: SetupDetail) {
        editing.value = SetupDraft(d.setup.title, d.setup.machineId, values = d.values, notes = d.setup.notes)
    }

    /** Stores the "Edit setting" dialog: name, notes and the shown [values] (a blank value is removed). */
    fun save(title: String, notes: String, values: Map<String, String>) = write { repo.saveSetup(id, title, notes, values) }
}

@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenMachine: (String) -> Unit,
) {
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    val current = viewModel.state.collectAsStateWithLifecycle().value?.value
    RecordScreen(
        viewModel, stringResource(R.string.setup_deleted), onBack, onOpenProject,
        titleOf = { it.setup.title.ifBlank { stringResource(R.string.setup_untitled) } },
        onEdit = { current?.let(viewModel::startEditing) },
    ) { detail, _ ->
        val edit = { viewModel.startEditing(detail) }
        val machine = detail.machine
        if (machine != null) {
            // The type belongs to the machine (it decides the fields here) and is changed on the machine page.
            AssistChip(
                onClick = { onOpenMachine(machine.id) },
                label = { Text(machineLabel(machine.name, machine.type)) },
                modifier = Modifier.testTag("setupMachine"),
            )
            val keys = MachineTemplates.of(machine.type)
            if (keys.isNotEmpty()) {
                Column(Modifier.clickable(onClick = edit), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditHeader(stringResource(R.string.setup_values), "values", edit)
                    val filled = keys.filter { !detail.values[it].isNullOrBlank() }
                    if (filled.isEmpty()) Text(stringResource(R.string.setup_no_values), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    filled.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                            row.forEach { key ->
                                Column(Modifier.weight(1f)) { ReadOnlyField(stringResource(fieldLabel(key)), detail.values.getValue(key)) }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        val adds = mutableListOf<@Composable () -> Unit>()
        TextDetail(stringResource(R.string.setup_notes), detail.setup.notes, "notes", adds, onEdit = edit)
        AddDetails(adds)
    }
    val draft = editing
    val machine = current?.machine
    if (draft != null && machine != null) {
        SetupDialog(
            draft, { viewModel.editing.value = it }, machines = listOf(machine), fixed = machine, onNewMachine = {},
            editing = true,
            onSave = { title, d, values -> viewModel.editing.value = null; viewModel.save(title, d.notes, values) },
            onDismiss = { viewModel.editing.value = null },
        )
    }
}

/** The value fields of a setting for [keys], two per row: most values are short numbers (SPEC 5.2). */
@Composable
private fun SetupFields(keys: List<String>, valueOf: (String) -> String, onChange: (key: String, value: String) -> Unit) {
    keys.chunked(2).forEach { row ->
        // Bottom-aligned: a label that wraps (long German ones) doesn't push its field out of line.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            row.forEach { key ->
                FormField(valueOf(key), { onChange(key, it) }, stringResource(fieldLabel(key)), Modifier.weight(1f), tag = "field-$key")
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * What the "New setting" dialog holds (SPEC 5.2), kept by its caller so it survives the trip to "New machine":
 * [machineId] is the chosen machine; null with a [newMachine] means that one, which is created only on Save. [values]
 * by field key, kept across machine switches.
 */
data class SetupDraft(
    val title: String,
    val machineId: String? = null,
    val newMachine: Pair<String, MachineType>? = null,
    val values: Map<String, String> = emptyMap(),
    val notes: String = "",
)

/**
 * "New setting" (SPEC 5.2): name, machine and the values of its type in one dialog. [fixed]: created on that machine's
 * page, shown as a line instead of chips. [editing]: "Edit setting" of an existing one, with its notes. [onSave] gets
 * the name, the draft and every shown value (blank = none).
 */
@Composable
fun SetupDialog(
    draft: SetupDraft,
    onChange: (SetupDraft) -> Unit,
    machines: List<MachineEntity>,
    fixed: MachineEntity? = null,
    onNewMachine: () -> Unit,
    editing: Boolean = false,
    onSave: (title: String, draft: SetupDraft, values: Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val type = fixed?.type
        ?: draft.newMachine?.second?.takeIf { draft.machineId == null }
        ?: machines.firstOrNull { it.id == draft.machineId }?.type
    val keys = type?.let(MachineTemplates::of).orEmpty()
    val focus = remember { FocusRequester() }
    var editingNotes by rememberSaveable { mutableStateOf(false) }
    // Before the early return, so coming back from the notes doesn't focus the name again.
    LaunchedEffect(Unit) { if (draft.title.isBlank()) runCatching { focus.requestFocus() } }
    val notesLabel = stringResource(R.string.setup_notes)
    if (editingNotes) {
        return TextDialog(
            notesLabel, notesLabel, initial = draft.notes, singleLine = false, required = false,
            onSave = { onChange(draft.copy(notes = it)); editingNotes = false }, onDismiss = { editingNotes = false },
        )
    }
    FormDialog(
        stringResource(if (editing) R.string.setup_edit else R.string.setup_new),
        canSave = draft.title.isNotBlank() && type != null,
        onSave = { onSave(draft.title.trim(), draft, keys.associateWith { draft.values[it].orEmpty() }) },
        onDismiss = onDismiss,
        backSaves = editing,
        fullScreen = true,
    ) {
        LabeledTextField(
            draft.title, { onChange(draft.copy(title = it)) }, stringResource(R.string.setup_title),
            fieldModifier = Modifier.focusRequester(focus).testTag("dialogText"),
        )
        if (fixed != null) {
            ReadOnlyField(stringResource(R.string.setup_machine), machineLabel(fixed.name, fixed.type))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel(stringResource(R.string.picker_choose_machine))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    machines.forEach { m ->
                        FilterChip(
                            selected = draft.machineId == m.id, onClick = { onChange(draft.copy(machineId = m.id)) },
                            label = { Text(m.name.ifBlank { stringResource(R.string.untitled) }) }, modifier = Modifier.testTag("machine-${m.id}"),
                        )
                    }
                    draft.newMachine?.let { (name, _) ->
                        FilterChip(
                            selected = draft.machineId == null, onClick = { onChange(draft.copy(machineId = null)) },
                            label = { Text(name.ifBlank { stringResource(R.string.untitled) }) }, modifier = Modifier.testTag("machine-new"),
                        )
                    }
                    AssistChip(
                        onClick = onNewMachine, label = { Text(stringResource(R.string.machine_new)) },
                        leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) }, modifier = Modifier.testTag("newMachine"),
                    )
                }
            }
        }
        SetupFields(keys, { draft.values[it].orEmpty() }) { key, value -> onChange(draft.copy(values = draft.values + (key to value))) }
        if (editing) {
            LabeledTextField(
                draft.notes, { onChange(draft.copy(notes = it)) }, notesLabel,
                singleLine = false, minLines = 3, fieldModifier = Modifier.testTag("field-notes"),
            )
        } else {
            val adds = mutableListOf<@Composable () -> Unit>()
            TextDetail(notesLabel, draft.notes, "notes", adds) { editingNotes = true }
            AddDetails(adds)
        }
    }
}

@Composable
private fun machineLabel(name: String, type: MachineType) = "${name.ifBlank { stringResource(R.string.untitled) }} · ${stringResource(type.label)}"

/**
 * "New machine" (SPEC 2, 5.1): name and type in one dialog (the type decides the setting fields and is fixed), notes
 * under "Add details". [withNotes] false inside "New setting", which creates the machine from its name and type alone.
 */
@Composable
fun NewMachineDialog(initialName: String = "", withNotes: Boolean = true, onSave: (String, MachineType, notes: String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    // None preselected: a machine never changes kind (SPEC 5.1).
    var type by rememberSaveable { mutableStateOf<MachineType?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var editingNotes by rememberSaveable { mutableStateOf(false) }
    // Only once: coming back from the notes must not jump to the name and open the keyboard again.
    var focusName by rememberSaveable { mutableStateOf(initialName.isBlank()) }
    val notesLabel = stringResource(R.string.machine_notes)
    if (editingNotes) {
        return TextDialog(
            notesLabel, notesLabel, initial = notes, singleLine = false, required = false,
            onSave = { notes = it; editingNotes = false }, onDismiss = { editingNotes = false },
        )
    }
    FormDialog(
        stringResource(R.string.machine_new),
        canSave = name.isNotBlank() && type != null,
        onSave = { type?.let { onSave(name.trim(), it, notes) } },
        onDismiss = onDismiss,
        fullScreen = true,
    ) {
        LabeledTextField(name, { name = it }, stringResource(R.string.machine_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = focusName)
        LaunchedEffect(Unit) { focusName = false }
        ChipChoice(stringResource(R.string.machine_type_question), MachineType.entries, type, { it.label }, "type") { type = it }
        if (withNotes) {
            val adds = mutableListOf<@Composable () -> Unit>()
            TextDetail(notesLabel, notes, "notes", adds) { editingNotes = true }
            AddDetails(adds)
        }
    }
}

/** "Edit machine" (SPEC 5.1): name and notes in one dialog; the type never changes. */
@Composable
private fun EditMachineDialog(machine: MachineEntity, onSave: (name: String, notes: String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(machine.name) }
    var notes by rememberSaveable { mutableStateOf(machine.notes) }
    FormDialog(stringResource(R.string.machine_edit), canSave = name.isNotBlank(), onSave = { onSave(name.trim(), notes.trim()) }, onDismiss = onDismiss, backSaves = true, fullScreen = true) {
        LabeledTextField(name, { name = it }, stringResource(R.string.machine_name), fieldModifier = Modifier.testTag("dialogText"), autoFocus = true)
        LabeledTextField(
            notes, { notes = it }, stringResource(R.string.machine_notes),
            singleLine = false, minLines = 3, fieldModifier = Modifier.testTag("field-notes"),
        )
    }
}
