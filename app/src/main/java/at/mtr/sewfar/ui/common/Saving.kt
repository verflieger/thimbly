package at.mtr.sewfar.ui.common

import android.database.SQLException
import android.util.Log
import androidx.annotation.StringRes
import at.mtr.sewfar.R
import at.mtr.sewfar.data.backup.isStorageFull
import at.mtr.sewfar.data.db.DeletionToken
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

/**
 * The one way to store a change, delete and offer Undo (SPEC 2, 6). Every call starts at once, in the order called, and
 * finishes even if its page is left. A storage or database error shows a message and gives null; any other error is a bug
 * and crashes. Await the result only for what the open page does next, e.g. opening the new record.
 */
class Saving(
    /** Lives as long as the app. */
    private val scope: CoroutineScope,
    private val messages: Messages,
    private val string: (Int) -> String,
    /** Undoes a deletion (AppContainer.undo). */
    private val undoDeletion: suspend (DeletionToken) -> Unit,
) {
    /** Stores a change; gives what [block] returns, null if it could not be stored. */
    fun <T> save(block: suspend () -> T): Deferred<T?> = run(R.string.not_saved, block)

    /** Deletes and shows [deletedText] with Undo; gives null, without an Undo bar, if nothing was deleted. */
    fun delete(@StringRes deletedText: Int, block: suspend () -> DeletionToken?): Deferred<DeletionToken?> =
        withUndo({ string(deletedText) }, undoDeletion, block = block)

    /**
     * Runs [block] and shows [done] with an Undo that runs [undo] on its result; for changes that are not one deletion.
     * Null from [block] means nothing changed. [failed] is the message if it could not be stored.
     */
    fun <T : Any> withUndo(
        done: (T) -> String, undo: suspend (T) -> Unit, @StringRes failed: Int = R.string.not_removed, block: suspend () -> T?,
    ): Deferred<T?> = run(failed) {
        block()?.also { result -> messages.showUndo(done(result)) { run(R.string.not_undone) { undo(result) } } }
    }

    private fun <T> run(@StringRes failed: Int, block: suspend () -> T): Deferred<T?> {
        val result = CompletableDeferred<T?>()
        fun failure(e: Exception): T? {
            Log.w("SewFar", "Not stored", e)
            messages.show(listOfNotNull(string(failed), if (e.isStorageFull()) string(R.string.backup_error_storage_full) else null).joinToString("\n"))
            return null
        }
        // Undispatched: quick taps are stored in the order tapped, and nothing is lost if the page goes right after.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            result.complete(try { block() } catch (e: SQLException) { failure(e) } catch (e: IOException) { failure(e) })
        }.invokeOnCompletion { e -> if (e != null) result.completeExceptionally(e) }
        return result
    }
}
