package at.mtr.sewfar.ui.common

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import at.mtr.sewfar.data.db.SoftDeleter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The snackbars of the whole app, shown by the app shell. They live as long as the app, so a message survives leaving
 * a screen and turning the phone; one without an Undo waits while no screen is open. [scope] runs on the main thread.
 */
class Messages(val host: SnackbarHostState, private val scope: CoroutineScope, private val undoLabel: () -> String) {
    /** How long an Undo bar stays; the app shell sets it longer with an accessibility timeout. Never past [UndoShownMillis]. */
    var undoMillis: Long = UndoMillis

    /** Texts of [show] on screen or waiting. */
    private val texts = mutableSetOf<String>()
    private val textTurn = Mutex()

    /** Bars with an action on screen or about to be; texts wait for them. */
    private val bars = MutableStateFlow(0)
    private val hostTurn = Mutex()
    private var newestBar = 0

    /** Shows [text] after the messages before it; one that is already on screen or waiting is not repeated. */
    fun show(text: String) {
        scope.launch {
            if (!texts.add(text)) return@launch
            try {
                textTurn.withLock {
                    bars.first { it == 0 }
                    hostTurn.withLock { host.showSnackbar(text, duration = SnackbarDuration.Short) }
                }
            } finally {
                texts -= text
            }
        }
    }

    /**
     * Shows [text] with an Undo action that runs [undo]; use [Saving] instead, which stores the change first. It
     * replaces the message on screen, goes before the waiting ones, and closes before the purge (SPEC 6).
     */
    fun showUndo(text: String, undo: suspend () -> Unit) {
        scope.launch { showBar(text, undoLabel(), undo) }
    }

    /**
     * Shows [text] with [actionLabel] that runs [action] ("Photo added · Another photo"), as long as an Undo bar; left out
     * while a bar with an action is up, as that may be the only way to undo.
     */
    fun showAction(text: String, actionLabel: String, action: suspend () -> Unit) {
        scope.launch { if (bars.value == 0) showBar(text, actionLabel, action) }
    }

    private suspend fun showBar(text: String, actionLabel: String, action: suspend () -> Unit) {
        val number = ++newestBar
        bars.value++ // before the dismissal, so that no waiting text takes the free place
        val result = try {
            host.currentSnackbarData?.dismiss()
            hostTurn.withLock {
                // Another bar may have replaced this one before it was shown.
                if (number != newestBar) null
                else withTimeoutOrNull(undoMillis.coerceAtMost(UndoShownMillis)) {
                    host.showSnackbar(text, actionLabel = actionLabel, duration = SnackbarDuration.Indefinite)
                }
            }
        } finally {
            bars.value--
        }
        if (result == SnackbarResult.ActionPerformed) action()
    }

    companion object {
        /** On screen for 6 s: Compose's Short (4 s) is tight for slow readers, Long (10 s) felt endless. */
        const val UndoMillis = 6_000L

        /** Well inside the Undo window. */
        const val UndoShownMillis = SoftDeleter.UndoWindowMillis - 10_000
    }
}

val LocalMessages = staticCompositionLocalOf<Messages> { error("No Messages provided") }
