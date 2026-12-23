package at.mtr.sewfar.ui.common

import androidx.compose.ui.unit.Density
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import android.content.res.Resources
import androidx.compose.ui.platform.LocalResources
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import at.mtr.sewfar.ui.photos.PhotoImage
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import at.mtr.sewfar.R
import java.time.LocalDate

/** Centered hint shown while a list is empty, under the list's [icon] (SPEC 2). */
private val MaxContentWidth = 640.dp

/** The width of a page's or form's content: all of a phone's, at most 640 dp and centred on a tablet (SPEC 1). */
fun Modifier.contentWidth(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = MaxContentWidth).fillMaxWidth()

/** [contentWidth] as the side padding of a full-width lazy list, so its margins still scroll. */
@Composable
fun contentSidePadding(): Dp {
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return ((window - MaxContentWidth) / 2).coerceAtLeast(0.dp)
}

@Composable
fun EmptyState(text: String, padding: PaddingValues, icon: ImageVector) {
    Column(
        Modifier.fillMaxSize().padding(padding).contentWidth().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    // Hyphenated: long German labels ("Greiferspannungshebel") in a half-width field break at a syllable, not anywhere;
    // a word it splits badly gets soft hyphens (&#173;) in strings.xml.
    Text(text, style = MaterialTheme.typography.labelLarge.copy(hyphens = Hyphens.Auto), color = MaterialTheme.colorScheme.primary, modifier = modifier)
}

/** A section label with an ✎ button; the button's tag is `edit-<tag>`. */
@Composable
fun EditHeader(title: String, tag: String, onEdit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        EditButton(tag, onEdit)
    }
}

/** ✎ at the right edge of a value's first line; its tag is `edit-<tag>`. */
@Composable
fun EditButton(tag: String, onEdit: () -> Unit) {
    IconButton(onClick = onEdit, modifier = Modifier.testTag("edit-$tag")) {
        Icon(Icons.Outlined.Edit, stringResource(R.string.action_edit), Modifier.size(20.dp))
    }
}

/**
 * A filled value shown read-only under its label with ✎; a tap or ✎ calls [onEdit] (SPEC 2; empty ones are chips in
 * [AddDetails]). [trailing] (a link's ↗) sits at the end of the value's line, which then stays one line.
 */
@Composable
fun EditableValue(label: String, tag: String, shown: String, trailing: (@Composable () -> Unit)? = null, onEdit: () -> Unit) {
    EditableRow(label, tag, onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                shown, style = MaterialTheme.typography.bodyLarge,
                maxLines = if (trailing != null) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
    }
}

/** [action] after leaving the form's text field, so the keyboard stays closed once the opened dialog closes (SPEC 2). */
@Composable
private fun endTypingThen(action: () -> Unit): () -> Unit {
    val focus = LocalFocusManager.current
    return { focus.clearFocus(); action() }
}

/** Label with ✎ and [content] below; the whole row is one tap target that edits it (SPEC 2). */
@Composable
fun EditableRow(label: String, tag: String, onEdit: () -> Unit, content: @Composable () -> Unit) {
    val edit = endTypingThen(onEdit)
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.action_edit), onClick = edit)) {
        EditHeader(label, tag, edit)
        content()
    }
}

/**
 * A text of a record on its page or in a "New …" form (SPEC 2): once filled, its row (a tap or ✎ edits); while empty,
 * an add chip in [adds], which [AddDetails] shows. Its [TextDialog] opens on top of the page or form.
 */
@Composable
fun EditableText(
    label: String, value: String, tag: String, adds: MutableList<@Composable () -> Unit>, singleLine: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text, trailing: (@Composable () -> Unit)? = null, onSave: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (value.isNotBlank()) EditableValue(label, tag, value, trailing) { editing = true }
    else adds += { AddChip(label, "add-$tag") { editing = true } }
    if (editing) {
        TextDialog(
            label, label, initial = value, singleLine = singleLine, required = false, keyboardType = keyboardType,
            onSave = { onSave(it); editing = false }, onDismiss = { editing = false },
        )
    }
}

/** "Add details": one row of add chips for the record's empty fields, below its filled ones (SPEC 2). */
@Composable
fun AddDetails(adds: List<@Composable () -> Unit>) {
    if (adds.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.project_add_details))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { adds.forEach { it() } }
    }
}

/** A stored value shown read-only: small label, the value below (nothing if blank). */
@Composable
fun ReadOnlyField(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        SectionLabel(label)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Heading of a group in a list (SPEC 3.1, 4.1): "<label> (<count>)"; with [collapsed] it toggles on tap and shows
 * the expand icon, without it is a plain heading.
 */
@Composable
fun GroupHeader(label: String, count: Int, collapsed: Boolean? = null, onToggle: () -> Unit = {}) {
    val state = collapsed?.let { stringResource(if (it) R.string.state_collapsed else R.string.state_expanded) }
    Row(
        Modifier.fillMaxWidth()
            // A toggling header is at least 48 dp high (SPEC 10) and tells TalkBack whether it is open.
            .then(if (state != null) Modifier.heightIn(min = 48.dp).semantics { stateDescription = state } else Modifier)
            .clickable(enabled = collapsed != null, onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$label ($count)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (collapsed != null) Icon(if (collapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null)
    }
}

/**
 * Picks one of [options] on a page (SPEC 2: a fixed list, e.g. a pattern's type or a purchase's category): the same
 * chips as in a "New …" form ([ChipChoice]), [selected] ticked; a tap picks at once. With [onClear], a tap on the
 * ticked chip clears the value, as in the form. Each chip is tagged `type-<NAME>` for tests.
 */
@Composable
fun <T : Enum<T>> ChoiceDialog(
    title: String, options: List<T>, labelOf: (T) -> Int, selected: T?, onPick: (T) -> Unit, onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { ChipChoice(null, options, selected, labelOf, "type") { if (it == selected && onClear != null) onClear() else onPick(it) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * A choice of a record's page, shown read-only like [EditableText]; a tap or ✎ opens a [ChoiceDialog]. While empty it
 * is an add chip in [adds].
 */
@Composable
fun <T : Enum<T>> EditableChoice(
    label: String, value: T?, tag: String, dialogTitle: String, options: List<T>, labelOf: (T) -> Int,
    adds: MutableList<@Composable () -> Unit>, onClear: (() -> Unit)? = null, onPick: (T) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (value != null) EditableValue(label, tag, stringResource(labelOf(value))) { editing = true }
    else adds += { AddChip(label, "add-$tag") { editing = true } }
    if (editing) {
        ChoiceDialog(
            dialogTitle, options, labelOf, value, onPick = { onPick(it); editing = false }, onDismiss = { editing = false },
            onClear = onClear?.let { clear -> { clear(); editing = false } },
        )
    }
}

/** The trash icon in a top bar (SPEC 2): asks "Delete “[name]”?", with [note] below, and then calls [onDelete]. */
@Composable
fun DeleteButton(name: String, note: String? = null, onDelete: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = endTypingThen { confirming = true }, modifier = Modifier.testTag("delete")) {
        Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete))
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.delete_confirm, name)) },
            text = note?.let { { Text(it) } },
            confirmButton = {
                TextButton(onClick = { confirming = false; onDelete() }, modifier = Modifier.testTag("confirmDelete")) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Frame of a detail page (SPEC 2): back, [title], edit (if [onEdit]) and delete, which asks first and then calls [onDelete]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
    /** More icons between ✎ and delete (the project's share, SPEC 3.6). */
    actions: @Composable () -> Unit = {},
    /** A line in the delete question on what stays (SPEC 2). */
    deleteNote: String? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (onEdit != null) {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("edit")) {
                            Icon(Icons.Outlined.Edit, stringResource(R.string.action_edit))
                        }
                    }
                    actions()
                    DeleteButton(title, deleteNote, onDelete)
                },
            )
        },
        content = content,
    )
}

/**
 * Asks for one text (a name, notes) with Save and Cancel (SPEC 2). Save is disabled while [required] text is blank.
 * A tap outside does nothing, so typed text is never lost by accident; Cancel discards, back saves (see [backSaves]).
 * A multi-line text opens full screen, so long notes are not cramped (SPEC 2, long texts).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextDialog(
    title: String,
    label: String,
    initial: String = "",
    singleLine: Boolean = true,
    required: Boolean = true,
    /** Back saves changed text (SPEC 2); false for "New …" dialogs, where back must not create a record. */
    backSaves: Boolean = true,
    /** A single-line text's keyboard; [KeyboardType.Uri] for a link (SPEC 4.1), which also turns off capitals. */
    keyboardType: KeyboardType = KeyboardType.Text,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // The cursor starts at the end, so typing adds to existing notes (SPEC 2, long texts).
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val text = field.text
    val focus = remember { FocusRequester() }
    val canSave = !required || text.isNotBlank()
    val onBack = {
        when {
            !backSaves || text.trim() == initial -> onDismiss()
            canSave -> onSave(text.trim())
            // An emptied required text can't be saved: back does nothing (SPEC 2).
        }
    }
    val saveButton = @Composable {
        TextButton(onClick = { onSave(text.trim()) }, enabled = canSave, modifier = Modifier.testTag("dialogSave")) {
            Text(stringResource(R.string.action_save))
        }
    }
    if (singleLine) {
        AlertDialog(
            onDismissRequest = onBack,
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(title) },
            text = {
                LabeledTextField(
                    text, { field = TextFieldValue(it) }, label,
                    fieldModifier = Modifier.focusRequester(focus).testTag("dialogText"),
                    showLabel = label != title, // e.g. "Size" as title and label: show it once
                    keyboardOptions = if (keyboardType == KeyboardType.Uri) KeyboardOptions(keyboardType = keyboardType)
                    else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    onDone = { if (canSave) onSave(text.trim()) },
                )
            },
            confirmButton = saveButton,
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        )
    } else {
        FullScreenDialog(title, onBack, onDismiss, saveButton) { padding ->
            // Borderless, like a notes app; the name is the title and the placeholder (SPEC 2, long texts).
            TextField(
                field, { field = it },
                modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().contentWidth()
                    .focusRequester(focus).testTag("dialogText").semantics { contentDescription = label },
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = { Text(label) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/**
 * A full-screen dialog (SPEC 2): [title], ✕ ([onCancel], discards) and [saveButton] in the top bar, so Save is never
 * behind the keyboard; [onBack] handles back. A tap outside can't happen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenDialog(
    title: String,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    saveButton: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The dialog's own window draws under the status bar: its icons must follow the theme, like the app's.
        val view = LocalView.current
        val dark = isSystemInDarkTheme()
        LaunchedEffect(dark) {
            (view.parent as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !dark }
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onCancel, modifier = Modifier.testTag("dialogCancel")) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel))
                        }
                    },
                    actions = { saveButton() },
                )
            },
            content = content,
        )
    }
}

/** Text field of an edit form. */
@Composable
fun FormField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = true,
    /** Test tag of the field itself. */
    tag: String? = null,
    autoFocus: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    LabeledTextField(
        value, onChange, label, modifier, fieldModifier = tag?.let { Modifier.testTag(it) } ?: Modifier,
        singleLine = singleLine, minLines = if (singleLine) 1 else 3, autoFocus = autoFocus, onDone = onDone,
    )
}

/**
 * The one text input of the app (SPEC 2): its [label] always sits above the field, like on the read-only page, so a
 * field never changes size when focused; the cursor starts at the end. TalkBack reads the label as the field's description. [modifier] sizes the
 * whole, [fieldModifier] goes to the field itself (focus, test tag).
 */
@Composable
fun LabeledTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    fieldModifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    supportingText: String? = null,
    suffix: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    showLabel: Boolean = true,
    /** Focus it when first shown, so the keyboard opens (a dialog whose first field is typed, SPEC 2); not again after rotating. */
    autoFocus: Boolean = false,
    /** The keyboard's Done key calls it (SPEC 2: Done saves a dialog's last field). */
    onDone: (() -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focusPending by rememberSaveable { mutableStateOf(autoFocus) }
    LaunchedEffect(Unit) { if (focusPending) { focusPending = false; runCatching { focus.requestFocus() } } }
    // Keeps the cursor; a pre-filled or outside-changed text puts it at the end, so typing adds to it.
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (state.text == value) state else TextFieldValue(value, TextRange(value.length))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showLabel) SectionLabel(label, Modifier.clearAndSetSemantics {})
        OutlinedTextField(
            shown, { state = it; if (it.text != value) onChange(it.text) },
            placeholder = placeholder?.let { { Text(it) } },
            supportingText = supportingText?.let { { Text(it) } },
            suffix = suffix?.let { { Text(it) } },
            isError = isError,
            singleLine = singleLine,
            minLines = minLines,
            keyboardOptions = if (onDone != null) keyboardOptions.copy(imeAction = ImeAction.Done) else keyboardOptions,
            // Next goes to the field below, not to a button beside this one (SPEC 4.4).
            keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }, onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }.focusRequester(focus).then(fieldModifier),
        )
    }
}

/** "3 h 20 min", "45 min" (SPEC 3.3). */
@Composable
fun formatDuration(millis: Long): String {
    return formatDuration(LocalResources.current, millis)
}

/** [formatDuration] outside composition (the project sheet, SPEC 3.6). */
fun formatDuration(res: Resources, millis: Long): String {
    val minutes = millis / 60_000
    return if (minutes >= 60) res.getString(R.string.duration_h_min, minutes / 60, minutes % 60)
    else res.getString(R.string.duration_min, minutes)
}

private const val DayMillis = 86_400_000L

/** The Material date picker for one day, starting at [date], offering only days in [min]..[max]; OK calls [onPick]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickDialog(date: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, min: LocalDate? = null, max: LocalDate? = null) {
    // The picker works in UTC millis, so the epoch day maps without a time zone.
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = date.toEpochDay() * DayMillis,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = LocalDate.ofEpochDay(utcTimeMillis / DayMillis)
                return (min == null || day >= min) && (max == null || day <= max)
            }
            override fun isSelectableYear(year: Int) = (min == null || year >= min.year) && (max == null || year <= max.year)
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { pickerState.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / DayMillis)) } ?: onDismiss() }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) { DatePicker(pickerState) }
}

/**
 * A dialog with several fields or a checked one (SPEC 2: a new machine, a new purchase, a price): [title], the fields,
 * Save (enabled by [canSave]) and Cancel. A tap outside does nothing; Cancel discards, back too unless [backSaves].
 */
@Composable
fun FormDialog(
    title: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    /** Back saves (while [canSave]), for dialogs that edit an existing record (SPEC 2); "New …" dialogs discard. */
    backSaves: Boolean = false,
    /** False while nothing was changed: then back closes even if the form can't be saved (SPEC 2). */
    changed: Boolean = true,
    /** Full screen with ✕ and Save on top: creating or editing a record's several fields (SPEC 2). */
    fullScreen: Boolean = false,
    /** "Skip" where the dialog opens uninvited (SPEC 3.2); full screen has ✕ instead. */
    dismissLabel: String = stringResource(R.string.action_cancel),
    /** Icons before Save, full screen only. */
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val onBack = { if (!backSaves || !changed) onDismiss() else if (canSave) onSave() }
    val saveButton = @Composable {
        TextButton(onClick = onSave, enabled = canSave, modifier = Modifier.testTag("dialogSave")) { Text(stringResource(R.string.action_save)) }
    }
    if (fullScreen) {
        FullScreenDialog(title, onBack, onDismiss, { actions(); saveButton() }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .verticalScroll(rememberScrollState()).contentWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), content = content,
            )
        }
        return
    }
    AlertDialog(
        onDismissRequest = onBack,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), content = content) },
        confirmButton = saveButton,
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

/**
 * A date in a form (SPEC 2): [label] above, the date in an outlined box like a text field with a calendar icon; a tap
 * opens the date picker (no day after [max]) on top of the form. The box is tagged [tag].
 */
@Composable
fun DateField(label: String, date: LocalDate, tag: String, max: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val shape = OutlinedTextFieldDefaults.shape
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(label, Modifier.clearAndSetSemantics {})
        Row(
            Modifier.fillMaxWidth().clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .clickable(onClickLabel = label, onClick = endTypingThen { picking = true }).semantics { contentDescription = label }
                .padding(16.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(date.format(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.CalendarMonth, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (picking) DatePickDialog(date, onPick = { onPick(it); picking = false }, onDismiss = { picking = false }, max = max)
}

/** A fixed choice inside a [FormDialog]: [label] above one chip per option; chips are tagged `<tagPrefix>-<NAME>`. */
@Composable
fun <T : Enum<T>> ChipChoice(label: String?, options: List<T>, selected: T?, labelOf: (T) -> Int, tagPrefix: String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        label?.let { SectionLabel(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onPick(option) },
                    label = { Text(stringResource(labelOf(option))) },
                    modifier = Modifier.testTag("$tagPrefix-${option.name}"),
                )
            }
        }
    }
}

/** A small heading above a group of rows (Settings, Sewing room overview). */
@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
    )
}

/** "+ <label>": links or adds something, in a section or in an "Add details" row (SPEC 3.2, 4.4). */
@Composable
fun AddChip(label: String, tag: String, onClick: () -> Unit) {
    AssistChip(
        onClick = endTypingThen(onClick),
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) },
        modifier = Modifier.testTag(tag),
    )
}

/** Columns of a photo grid (SPEC 1): as many of at least 160 dp as fit, but two on any phone, however narrow. */
object PhotoGridCells : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = maxOf(2, (availableSize + spacing) / (160.dp.roundToPx() + spacing))
        return with(GridCells.Fixed(count)) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

/**
 * A tile of a photo grid (SPEC 3.1 Done gallery, 4.4 fabrics): square cover ([placeholder] icon without one), [title]
 * and one [line] below, always shown so tiles in a row keep one height.
 */
@Composable
fun PhotoTile(
    coverPhotoId: String?, placeholder: ImageVector, title: String, line: String, modifier: Modifier = Modifier,
    /** Background without a photo (a fabric's colours, SPEC 4.4), shown plain; null = the surface with [placeholder]. */
    placeholderFill: (DrawScope.() -> Unit)? = null,
    /** Lines the title may take; a fabric's label wraps so its pattern stays readable (SPEC 4.4). */
    titleLines: Int = 1,
    onOpen: () -> Unit,
) {
    Card(modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        val tinted = placeholderFill?.takeIf { coverPhotoId == null }
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).then(
                // An outline, so a white tile still shows its edge on the light background.
                if (tinted != null) Modifier.drawBehind(tinted).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                else Modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            ),
            contentAlignment = Alignment.Center,
        ) {
            val px = with(LocalDensity.current) { maxWidth.roundToPx() }
            if (coverPhotoId != null) {
                PhotoImage(coverPhotoId, minEdgePx = px, modifier = Modifier.fillMaxSize(), contentDescription = null)
            } else if (tinted == null) {
                Icon(placeholder, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
