package at.mtr.sewfar.ui.projects

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.data.ProjectDetailState
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.Durations
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.ui.common.DateField
import at.mtr.sewfar.ui.common.FormDialog
import at.mtr.sewfar.ui.common.LabeledTextField
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.format
import at.mtr.sewfar.ui.common.formatDuration
import at.mtr.sewfar.ui.common.rememberAskForTimerNotification
import at.mtr.sewfar.ui.common.rememberNow
import at.mtr.sewfar.ui.common.currencyOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.domain.enumOrNull
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.ui.common.AddChip
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.formatMetres
import at.mtr.sewfar.ui.common.metresInput
import at.mtr.sewfar.ui.library.MetresField
import at.mtr.sewfar.ui.library.NewFabricDialog
import at.mtr.sewfar.ui.library.fabricLabel
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.domain.Lengths
import androidx.compose.material.icons.outlined.Texture
import at.mtr.sewfar.ui.common.EntityPicker
import at.mtr.sewfar.ui.common.PickerItem
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.photos.CoverThumbnail
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId


/** Time spent (SPEC 3.3): total, start/stop, add time by hand, the entries (tap one to correct it). */
@Composable
internal fun TimeSection(state: ProjectDetailState, viewModel: ProjectDetailViewModel, onRemove: (String) -> Unit) {
    val running = state.running
    val now = rememberNow(running != null)
    val total = Durations.total(state.time.map { it.startedAt to it.endedAt }, now)
    var showEntries by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val askForNotification = rememberAskForTimerNotification()
    Column {
        SectionLabel(stringResource(R.string.project_time))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatDuration(total),
                style = MaterialTheme.typography.headlineSmall,
                color = if (running != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).testTag("timeTotal"),
            )
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("addTime")) {
                Icon(Icons.Outlined.Add, stringResource(R.string.time_add))
            }
            Spacer(Modifier.width(4.dp))
            // A finished project gets no new timer (SPEC 3.2); time can still be added by hand.
            if (running != null || state.project?.status != ProjectStatus.DONE) {
                Button(onClick = { if (running != null) viewModel.stopTimer() else { viewModel.startTimer(); askForNotification() } }, modifier = Modifier.testTag("timer")) {
                    Icon(if (running != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                    Text(stringResource(if (running != null) R.string.timer_stop else R.string.timer_start), Modifier.padding(start = 8.dp))
                }
            }
        }
        if (state.time.isNotEmpty()) {
            TextButton(onClick = { showEntries = !showEntries }, modifier = Modifier.padding(start = 0.dp)) {
                Text(stringResource(if (showEntries) R.string.time_hide_entries else R.string.time_show_entries, state.time.size))
            }
        }
        if (showEntries) {
            val zone = ZoneId.systemDefault()
            state.time.forEach { entry ->
                // A finished entry opens the time dialog to be corrected; the running one has nothing to correct yet.
                Row(
                    Modifier.clickable(enabled = entry.endedAt != null) { editing = entry.id }.testTag("timeEntry-${entry.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Instant.ofEpochMilli(entry.startedAt).atZone(zone).toLocalDate().format(), Modifier.weight(1f))
                    Text(
                        if (entry.endedAt == null) stringResource(R.string.timer_running)
                        else formatDuration(entry.endedAt - entry.startedAt),
                    )
                    // A running entry can't be removed (SPEC 3.3): stop the timer first.
                    if (entry.endedAt != null) {
                        IconButton(onClick = { onRemove(entry.id) }) { Icon(Icons.Outlined.Close, stringResource(R.string.action_remove)) }
                    }
                }
            }
        }
    }
    if (adding) {
        TimeDialog(
            stringResource(R.string.time_add),
            onSave = { date, minutes -> viewModel.addTime(date, minutes); adding = false }, onDismiss = { adding = false },
        )
    }
    state.time.firstOrNull { it.id == editing && it.endedAt != null }?.let { entry ->
        TimeDialog(
            stringResource(R.string.time_edit),
            initialMinutes = ((entry.endedAt!! - entry.startedAt) / 60_000L).toInt(),
            initialDate = Instant.ofEpochMilli(entry.startedAt).atZone(ZoneId.systemDefault()).toLocalDate(),
            onSave = { date, minutes -> viewModel.editTime(entry.id, date, minutes); editing = null }, onDismiss = { editing = null },
        )
    }
}

/** The fabric section's open dialog. Serializable, so it survives rotating the phone (SPEC 2). */
private sealed interface FabricDialog : java.io.Serializable {
    /** The stash picker (SPEC 3.2, 4.4). */
    data object Picker : FabricDialog
    /** "New fabric" with the typed [name] filled in (SPEC 4.4). */
    data class New(val name: String) : FabricDialog
    /** Amount used of the linked fabric [linkId] (SPEC 3.2). */
    data class Used(val linkId: String) : FabricDialog
}

/**
 * The linked stash fabrics, one row each (SPEC 3.2): name · type, below it "1.2 m used · 1.8 m left" ("Add amount"
 * while empty); a tap edits the amount, × unlinks, the chip below links another. Without fabrics only a chip in [adds].
 */
@Composable
internal fun FabricSection(
    state: ProjectDetailState, viewModel: ProjectDetailViewModel, adds: MutableList<@Composable () -> Unit>,
    onRemove: (String) -> Unit, onOpenFabric: (String) -> Unit,
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val locale = currentLocale
    var dialog by rememberSaveable { mutableStateOf<FabricDialog?>(null) }
    if (state.fabrics.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(stringResource(R.string.project_fabrics))
            state.fabrics.forEach { link ->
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
                    onEdit = { dialog = FabricDialog.Used(link.linkId) }, onRemove = { onRemove(link.linkId) },
                )
            }
            AddChip(stringResource(R.string.project_add_fabric), "addFabric") { dialog = FabricDialog.Picker }
        }
    } else adds += { AddChip(stringResource(R.string.project_add_fabric), "addFabric") { dialog = FabricDialog.Picker } }

    when (val d = dialog) {
        FabricDialog.Picker -> EntityPicker(
            title = stringResource(R.string.picker_choose_fabric),
            items = choices.fabrics.map { f ->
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
            linked = state.fabrics.map { it.fabricId }.toSet(),
            // Unnamed fabrics show their label, but only a typed name can clash.
            existingNames = choices.fabrics.map { it.fabric.name },
            onPick = { id -> id?.let(viewModel::addFabric); dialog = null },
            onCreate = { name -> dialog = FabricDialog.New(name) },
            onDismiss = { dialog = null },
            emptyText = stringResource(R.string.picker_empty_fabric),
        )
        is FabricDialog.Used -> state.fabrics.firstOrNull { it.linkId == d.linkId }?.let { link ->
            FabricUsedDialog(
                link,
                onSave = { used -> viewModel.setFabricUsed(link.linkId, used); dialog = null },
                onOpenFabric = { used ->
                    viewModel.setFabricUsed(link.linkId, used)
                    dialog = null
                    onOpenFabric(link.fabricId)
                },
                onDismiss = { dialog = null },
            )
        } ?: run { dialog = null }
        is FabricDialog.New -> NewFabricDialog(
            initialName = d.name, currency = currencyOf(viewModel.currency.collectAsStateWithLifecycle().value), today = LocalDate.now(), stage = viewModel::stagePhoto,
            onSave = { fabric, photo -> viewModel.createFabric(fabric, photo); dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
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

/**
 * Duration and day of time worked (SPEC 3.3): adding by hand, correcting an entry, or checking a long timer.
 * [initialMinutes] pre-fills the duration as `h:mm`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(
    title: String,
    onSave: (LocalDate, Int) -> Unit,
    onDismiss: () -> Unit,
    initialMinutes: Int? = null,
    initialDate: LocalDate = LocalDate.now(),
    /** False for the forgotten-timer question, which appears uninvited: the keyboard waits for a tap. */
    focusDuration: Boolean = true,
) {
    val initialText = initialMinutes?.let { "%d:%02d".format(it / 60, it % 60) }.orEmpty()
    var text by rememberSaveable { mutableStateOf(initialText) }
    var date by rememberSaveable { mutableStateOf(initialDate) }
    val minutes = Durations.parseMinutes(text)
    val save = { minutes?.let { onSave(date, it) }; Unit }
    // The shared dialog rules (SPEC 2, 3.3): back saves a correction, "Add time" (nothing pre-filled) is new and discards.
    FormDialog(
        title, canSave = minutes != null, onSave = save, onDismiss = onDismiss,
        backSaves = initialMinutes != null, changed = text != initialText || date != initialDate,
    ) {
        LabeledTextField(
            text, { text = it }, stringResource(R.string.time_duration),
            fieldModifier = Modifier.testTag("duration"),
            placeholder = "1:30",
            supportingText = stringResource(R.string.time_duration_hint),
            isError = text.isNotBlank() && minutes == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            autoFocus = focusDuration, onDone = save,
        )
        DateField(stringResource(R.string.purchase_date), date, "timeDate") { date = it }
    }
}
