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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import at.mtr.sewfar.ui.common.Field
import at.mtr.sewfar.ui.common.Form
import at.mtr.sewfar.ui.common.FormChoice
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.FormField
import at.mtr.sewfar.ui.common.rememberField
import at.mtr.sewfar.ui.common.EditableText
import at.mtr.sewfar.ui.common.AddDetails
import at.mtr.sewfar.ui.common.ReadOnlyField
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.fieldLabel
import at.mtr.sewfar.ui.common.label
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

    fun rename(name: String) = write { repo.edit(id) { it.copy(name = name) } }
    fun setNotes(notes: String) = write { repo.edit(id) { it.copy(notes = notes) } }
    fun createSetup(title: String, values: Map<String, String>, notes: String) = write { repo.createSetup(id, title, values, notes) }
}

@Composable
fun MachineScreen(viewModel: MachineViewModel, onBack: () -> Unit, onOpenSetup: (String) -> Unit) {
    val setups by viewModel.setups.collectAsStateWithLifecycle()
    // The open "New setting" dialog.
    var newSetup by rememberSaveable { mutableStateOf<SetupDraft?>(null) }
    val machine = viewModel.state.collectAsStateWithLifecycle().value?.value
    RecordScreen(
        viewModel, stringResource(R.string.machine_deleted), onBack, onOpenProject = {},
        titleOf = { it.name }, nameOf = { it.name }, nameLabel = stringResource(R.string.machine_name), onRename = viewModel::rename,
    ) { machine ->
        // A machine never changes kind: the type is picked when it is created (SPEC 5.1).
        ReadOnlyField(stringResource(R.string.type), stringResource(machine.type.label))
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.machine_notes), machine.notes, "notes", adds, onSave = viewModel::setNotes)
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
                onClick = { newSetup = SetupDraft("") },
                label = { Text(stringResource(R.string.setup_new)) },
                leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) },
                modifier = Modifier.testTag("newSetup"),
            )
        }
    }
    val draft = newSetup
    val fixed = machine
    if (draft != null && fixed != null) {
        SetupDialog(
            draft, machines = listOf(fixed), fixed = fixed, onNewMachine = {},
            onSave = { d, values -> newSetup = null; viewModel.createSetup(d.title, values, d.notes) },
            onDismiss = { newSetup = null },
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

    fun rename(title: String) = write { repo.editSetup(id) { it.copy(title = title) } }
    fun setNotes(notes: String) = write { repo.editSetup(id) { it.copy(notes = notes) } }

    /** Stores the "Values" form: every shown value by key (a blank one is removed, SPEC 5.2). */
    fun saveValues(values: Map<String, String>) = write { repo.saveValues(id, values) }
}

@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenMachine: (String) -> Unit,
) {
    var editingValues by rememberSaveable { mutableStateOf(false) }
    RecordScreen(
        viewModel, stringResource(R.string.setup_deleted), onBack, onOpenProject,
        titleOf = { it.setup.title.ifBlank { stringResource(R.string.setup_untitled) } },
        nameOf = { it.setup.title }, nameLabel = stringResource(R.string.setup_title), onRename = viewModel::rename,
    ) { detail ->
        val edit = { editingValues = true }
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
                if (editingValues) {
                    SetupValuesDialog(keys, detail.values, onSave = { viewModel.saveValues(it); editingValues = false }, onDismiss = { editingValues = false })
                }
            }
        }
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.setup_notes), detail.setup.notes, "notes", adds, onSave = viewModel::setNotes)
        AddDetails(adds)
    }
}

/**
 * "Values" (SPEC 2, 5.2): a setting's values in one full-screen form, all fields of its machine's type, empty ones too.
 * [onSave] gets every field (blank = none).
 */
@Composable
private fun SetupValuesDialog(keys: List<String>, initial: Map<String, String>, onSave: (Map<String, String>) -> Unit, onDismiss: () -> Unit) {
    val fields = keys.associateWith { rememberField(initial[it].orEmpty()) }
    FormDialog(
        stringResource(R.string.setup_values), fields.values.toList(), onSave = { onSave(fields.mapValues { it.value.value }) }, onDismiss = onDismiss,
        backSaves = true, fullScreen = true,
    ) { SetupFields(fields, autoFocus = true) }
}

/** The value inputs of a setting by key, two per row: most values are short numbers (SPEC 5.2). */
@Composable
private fun Form.SetupFields(fields: Map<String, Field<String, String>>, autoFocus: Boolean = false) {
    fields.entries.chunked(2).forEach { row ->
        // Bottom-aligned: a label that wraps (long German ones) doesn't push its field out of line.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            row.forEach { (key, field) ->
                FormField(field, stringResource(fieldLabel(key)), "field-$key", Modifier.weight(1f), autoFocus = autoFocus && key == fields.keys.first())
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * What the "New setting" dialog starts with (SPEC 5.2) and hands back, so it survives the trip to "New machine":
 * [machineId] is the chosen machine; null with a [newMachine] means that one, which is created only on Save. [values]
 * by field key, kept across machine switches.
 */
data class SetupDraft(
    val title: String,
    val machineId: String? = null,
    val newMachine: Pair<String, MachineType>? = null,
    val values: Map<String, String> = emptyMap(),
    val notes: String = "",
) : java.io.Serializable

/**
 * "New setting" (SPEC 5.2): name, machine and the values of its type in one dialog. [fixed]: created on that machine's
 * page, shown as a line instead of chips. [onSave] gets every shown value (blank = none).
 */
@Composable
fun SetupDialog(
    draft: SetupDraft,
    machines: List<MachineEntity>,
    fixed: MachineEntity? = null,
    onNewMachine: (SetupDraft) -> Unit,
    onSave: (draft: SetupDraft, values: Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = rememberField(draft.title, required = true)
    val newMachine = draft.newMachine
    val needed = stringResource(R.string.field_needed)
    val machineId = rememberField(draft.machineId, required = newMachine == null, wrong = { needed }) { id -> machines.firstOrNull { it.id == id } }
    // Of every type, so a value comes back when the machine is switched back.
    val values = MachineType.entries.flatMap(MachineTemplates::of).distinct().associateWith { rememberField(draft.values[it].orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(draft.notes) }
    val type = fixed?.type ?: if (machineId.value == null) newMachine?.second else machineId.read?.type
    val shown = type?.let(MachineTemplates::of).orEmpty().associateWith(values::getValue)
    fun current() = SetupDraft(title.value.trim(), machineId.value, newMachine, values.mapValues { it.value.value }, notes)
    FormDialog(
        stringResource(R.string.setup_new), listOfNotNull(title, machineId.takeIf { fixed == null }) + shown.values,
        onSave = { onSave(current(), shown.mapValues { it.value.value }) }, onDismiss = onDismiss, fullScreen = true,
    ) {
        FormField(title, stringResource(R.string.setup_title), "dialogText", autoFocus = draft.title.isBlank())
        if (fixed != null) {
            ReadOnlyField(stringResource(R.string.setup_machine), machineLabel(fixed.name, fixed.type))
        } else FormChoice(machineId) {
            SectionLabel(stringResource(R.string.picker_choose_machine))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                machines.forEach { m ->
                    FilterChip(
                        selected = machineId.value == m.id, onClick = { machineId.value = m.id },
                        label = { Text(m.name.ifBlank { stringResource(R.string.untitled) }) }, modifier = Modifier.testTag("machine-${m.id}"),
                    )
                }
                newMachine?.let { (name, _) ->
                    FilterChip(
                        selected = machineId.value == null, onClick = { machineId.value = null },
                        label = { Text(name.ifBlank { stringResource(R.string.untitled) }) }, modifier = Modifier.testTag("machine-new"),
                    )
                }
                AssistChip(
                    onClick = { onNewMachine(current()) }, label = { Text(stringResource(R.string.machine_new)) },
                    leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) }, modifier = Modifier.testTag("newMachine"),
                )
            }
        }
        SetupFields(shown)
        val adds = mutableListOf<@Composable () -> Unit>()
        EditableText(stringResource(R.string.setup_notes), notes, "notes", adds) { notes = it }
        AddDetails(adds)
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
    val name = rememberField(initialName, required = true)
    // None preselected: a machine never changes kind (SPEC 5.1).
    val type = rememberField<MachineType?>(null, required = true)
    var notes by rememberSaveable { mutableStateOf("") }
    FormDialog(
        stringResource(R.string.machine_new), listOf(name, type), onSave = { onSave(name.value.trim(), type.value!!, notes) }, onDismiss = onDismiss,
        fullScreen = true,
    ) {
        FormField(name, stringResource(R.string.machine_name), "dialogText", autoFocus = initialName.isBlank())
        FormChoice(type) { ChipChoice(stringResource(R.string.machine_type_question), MachineType.entries, type.value, { it.label }, "type") { type.value = it } }
        if (withNotes) {
            val adds = mutableListOf<@Composable () -> Unit>()
            EditableText(stringResource(R.string.machine_notes), notes, "notes", adds) { notes = it }
            AddDetails(adds)
        }
    }
}
