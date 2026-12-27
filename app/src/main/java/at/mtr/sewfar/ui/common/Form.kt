package at.mtr.sewfar.ui.common

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.LengthUnits
import kotlinx.coroutines.flow.collectLatest

/** A field of a [FormDialog], from [rememberField]: [value] is what was typed or picked, [read] what it means. */
@Stable
class Field<T, R> internal constructor(internal val initial: T, internal val stored: R?, value: T, asked: Boolean) {
    var value by mutableStateOf(value)

    /** The keyboard types into it: only then its fractions show ([FractionChips]). */
    internal var focused by mutableStateOf(false)

    /** Save was tapped while it was missing: only then it says so. */
    internal var asked by mutableStateOf(asked)
    internal var required by mutableStateOf(false)
    internal var needed by mutableStateOf("")
    internal lateinit var wrong: (T) -> String
    internal lateinit var reader: (T) -> R?
    internal val focus = FocusRequester()
    internal val view = BringIntoViewRequester()

    /** Null while the field is empty or wrong. */
    val read: R? get() = readOf(value)

    /** Neither missing nor wrong. */
    val ok: Boolean get() = if (isEmpty(value)) !required else read != null

    internal val isText get() = value is String

    /** What stands below the field: why it is wrong at once, that it is needed once [asked]. */
    internal val message: String? get() = when {
        ok -> null
        !isEmpty(value) -> wrong(value)
        else -> needed.takeIf { asked }
    }

    /** "24,9" for "24,90" is no change, nor is a space in an empty field. */
    internal val changed get() = if (isEmpty(value)) !isEmpty(initial) else value != initial && (read == null || read != readOf(initial))

    private fun isEmpty(value: T) = value == null || value is String && value.isBlank()
    private fun readOf(value: T): R? = if (isEmpty(value)) null else if (stored != null && value == initial) stored else reader(value)
}

/**
 * A field that starts with [initial] and survives rotation. [read] gives a typed value's meaning, null = wrong, which [wrong]
 * explains; [needed] is shown when Save finds a [required] field empty. Where [initial] may show [stored] rounded, pass that too: an untouched
 * field then reads as exactly this value, also if it is over a limit (SPEC 2).
 */
@Composable
fun <T, R> rememberField(
    initial: T, required: Boolean = false, needed: String = stringResource(R.string.field_needed), wrong: (T) -> String, stored: R? = null, read: (T) -> R?,
): Field<T, R> {
    val saver = Saver<Field<T, R>, ArrayList<Any?>>(
        save = { arrayListOf(it.initial, it.stored, it.value, it.asked) },
        restore = {
            @Suppress("UNCHECKED_CAST")
            Field(it[0] as T, it[1] as R?, it[2] as T, it[3] as Boolean)
        },
    )
    return rememberSaveable(saver = saver) { Field(initial, stored, initial, false) }.also {
        it.reader = read
        it.required = required
        it.needed = needed
        it.wrong = wrong
    }
}

/** A field whose value can't be wrong: a free text, a choice, a date. */
@Composable
fun <T> rememberField(initial: T, required: Boolean = false, needed: String = stringResource(R.string.field_needed)): Field<T, T> =
    rememberField(initial, required, needed, wrong = { "" }) { it }

/** Why a typed number is wrong: more digits than [max] has, else [reason]. */
@Composable
fun wrongNumber(max: Int, reason: String): (String) -> String {
    val tooLarge = stringResource(R.string.wrong_too_large, max)
    return { text -> if (text.trim().takeWhile(Char::isDigit).length > max.toString().length) tooLarge else reason }
}

/** An open [FormDialog], as its content sees it; a `TextDialog` uses it without fields, to save once. */
@Stable
class Form internal constructor() {
    internal var fields by mutableStateOf(emptyList<Field<*, *>>())
    internal var waiting by mutableStateOf(false)
    internal var fullScreen = false
    internal var onSave: () -> Unit = {}
    internal var onDismiss: () -> Unit = {}

    /** The field Save asks for; a new object for each tap, so the same field is shown again. */
    internal var asking by mutableStateOf<Asking?>(null)
    private var saved = false

    internal class Asking(val field: Field<*, *>)

    /** Runs [action] (default: the form's own) if every field is ok, else shows the first that isn't. A form saves only once. */
    fun save(action: () -> Unit = onSave) {
        if (saved || waiting) return
        val open = fields.firstOrNull { !it.ok }
        if (open != null) {
            open.asked = true
            asking = Asking(open)
        } else {
            saved = true
            action()
        }
    }

    /** Leaves without saving; after a save there is nothing left to discard. */
    internal fun dismiss() { if (!saved) onDismiss() }

    internal fun textAfter(field: Field<*, *>): Field<*, *>? = fields.drop(fields.indexOf(field) + 1).firstOrNull { it.isText }
}

/**
 * A dialog with several fields or a checked one (SPEC 2: a new machine, a new purchase, a price). [fields] lists its [Field]s
 * in the order shown (hidden ones left out); Save, its reasons, back and the keyboard's Next and Done follow from them. [content]
 * shows them with [FormField] and [FormChoice]. A tap outside does nothing; Cancel discards, back too unless [backSaves].
 */
@Composable
fun FormDialog(
    title: String,
    fields: List<Field<*, *>>,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    /** Back saves what was changed, for dialogs that edit an existing record (SPEC 2); "New …" dialogs discard. */
    backSaves: Boolean = false,
    /** Save is grey while photos are being prepared (SPEC 3.5). */
    waiting: Boolean = false,
    /** Full screen with ✕ and Save on top: creating or editing a record's several fields (SPEC 2). */
    fullScreen: Boolean = false,
    /** "Skip" where the dialog opens uninvited (SPEC 3.2); full screen has ✕ instead. */
    dismissLabel: String = stringResource(R.string.action_cancel),
    /** Icons before Save, full screen only. */
    actions: @Composable () -> Unit = {},
    content: @Composable Form.() -> Unit,
) {
    val form = remember { Form() }
    IgnoreSecondTap()
    form.fields = fields
    form.waiting = waiting
    form.fullScreen = fullScreen
    form.onSave = onSave
    form.onDismiss = onDismiss
    val onBack = { if (backSaves && fields.any { it.changed }) form.save() else form.dismiss() }
    val saveButton = @Composable {
        TextButton(onClick = { form.save() }, enabled = !waiting, modifier = Modifier.testTag("dialogSave")) { Text(stringResource(R.string.action_save)) }
    }
    LaunchedEffect(form.asking) {
        val field = form.asking?.field ?: return@LaunchedEffect
        withFrameNanos {} // its message is laid out, and a choice can take the focus
        runCatching { field.focus.requestFocus() }
        field.view.bringIntoView()
    }
    if (fullScreen) {
        FullScreenDialog(title, onBack, form::dismiss, { actions(); saveButton() }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .verticalScroll(rememberScrollState()).contentWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { form.content() }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onBack,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { form.content() } },
        confirmButton = saveButton,
        dismissButton = { TextButton(onClick = form::dismiss) { Text(dismissLabel) } },
    )
}

/**
 * The input of a typed [field]: the keyboard's Next goes to the form's next one. Done on the last one saves, but in a
 * full-screen form it only closes the keyboard if a choice or date comes after it, which would be saved unseen (SPEC 2).
 */
@Composable
fun Form.FormField(
    field: Field<String, *>,
    label: String,
    tag: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = true,
    placeholder: String? = null,
    /** Below the field while nothing is wrong. */
    hint: String? = null,
    suffix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    showLabel: Boolean = true,
    /** Focus it when first shown, so the keyboard opens (a dialog whose first field is typed, SPEC 2); not again after rotating. */
    autoFocus: Boolean = false,
) {
    var focusPending by rememberSaveable { mutableStateOf(autoFocus) }
    LaunchedEffect(Unit) { if (focusPending) { focusPending = false; runCatching { field.focus.requestFocus() } } }
    // What is wrong must not hide behind the keyboard.
    KeepAboveKeyboard(field.view, field.focused && field.message != null)
    val keyboard = LocalSoftwareKeyboardController.current
    val next = textAfter(field)
    LabeledTextField(
        field.value, { field.value = it }, label, modifier.bringIntoViewRequester(field.view),
        fieldModifier = Modifier.focusRequester(field.focus).onFocusChanged { field.focused = it.isFocused }.testTag(tag),
        singleLine = singleLine, minLines = if (singleLine) 1 else 3, placeholder = placeholder,
        supportingText = field.message ?: hint, suffix = suffix, isError = field.message != null,
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboardType == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            keyboardType = keyboardType,
            imeAction = if (singleLine && next != null) ImeAction.Next else ImeAction.Unspecified,
        ),
        showLabel = showLabel,
        onNext = next?.let { { runCatching { it.focus.requestFocus() } } },
        onDone = { if (!waiting && (!fullScreen || field === fields.last())) save() else keyboard?.hide(); Unit }.takeIf { singleLine && next == null },
    )
}

/** While [active], keeps [view] in sight, also when the keyboard opens only now. */
@Composable
private fun KeepAboveKeyboard(view: BringIntoViewRequester, active: Boolean) {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(active) {
        if (active) snapshotFlow { ime.getBottom(density) }.collectLatest {
            withFrameNanos {} // laid out above the keyboard
            view.bringIntoView()
        }
    }
}

/** [FractionChips] below a row with [fields], for the one being typed in. */
@Composable
fun FractionChips(vararg fields: Field<String, *>) {
    fields.firstOrNull { it.focused }?.let { field -> FractionChips(field.value) { field.value = it } }
}

/**
 * 1/8 to 7/8 below a length field while it is being typed in, only in inches and yards (SPEC 2): the number keypad has no "/". A tap adds
 * the fraction to [text] or replaces the one there, a tap on the ticked one removes it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FractionChips(text: String, onChange: (String) -> Unit) {
    if (LocalUnits.current != LengthUnits.INCHES) return
    val view = remember { BringIntoViewRequester() }
    KeepAboveKeyboard(view, true)
    val chosen = LengthUnits.eighthIn(text)
    FlowRow(Modifier.bringIntoViewRequester(view), horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
        LengthUnits.Eighths.forEach { eighth ->
            FilterChip(
                eighth == chosen, { onChange(LengthUnits.tapEighth(text, eighth)) }, { Text(eighth) },
                // Next and Tab go past them to the next field: with the focus gone from this one they would vanish under it.
                Modifier.testTag("fraction-$eighth").focusProperties { canFocus = false },
            )
        }
    }
}

/** The chips or menu ([content]) of a picked [field], with what it says below. */
@Composable
fun FormChoice(field: Field<*, *>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val message = field.message
    // Takes the focus only when Save asks for it, which also closes the keyboard over it.
    Column(
        modifier.bringIntoViewRequester(field.view).focusRequester(field.focus).focusable(message != null),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        content()
        message?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
