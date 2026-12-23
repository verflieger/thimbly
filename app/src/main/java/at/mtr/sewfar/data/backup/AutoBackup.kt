package at.mtr.sewfar.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.SettingsRepository
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The folder auto-backups go to; abstracted so the pruning rules can be tested without SAF. */
interface BackupFolder {
    /** False if the folder is gone or the permission was revoked. */
    fun isAccessible(): Boolean
    fun list(): List<String>
    fun create(name: String): OutputStream
    fun delete(name: String)
}

/** Weekly automatic backup (SPEC 8.2): write, then keep the newest [Keep] `thimbly-auto-*.zip` files. */
class AutoBackup(private val backups: BackupRepository, private val settings: SettingsRepository) {
    /** Runs one backup into [folder]; throws [IOException] with a user-facing reason on failure. */
    suspend fun run(folder: BackupFolder, now: LocalDateTime) {
        if (!folder.isAccessible()) throw IOException(ERROR_FOLDER)
        val name = BackupRepository.fileName(Prefix, now)
        // Null = unreadable. Neither that nor a note that can't be written may stop the backup.
        val unfinished = try { settings.unfinishedAutoBackups.first() - name } catch (_: IOException) { null }
        // Noted before the file exists: if Android kills the app, nothing below runs any more.
        noteUnfinished(name, true)
        var complete = false
        try {
            folder.create(name).use { backups.export(it) }
            complete = true
        } finally {
            // A failed or cancelled write must not stay behind and count as one of the kept backups.
            if (!complete) runCatching { folder.delete(name) }
        }
        withContext(NonCancellable) { noteUnfinished(name, false) } // a job stopped now has still made a good backup
        if (unfinished != null) prune(folder, unfinished, name)
    }

    /** Only an [IOException] (e.g. storage full) is ignored: a stopped job must still stop. */
    private suspend fun noteUnfinished(name: String, unfinished: Boolean) {
        try { settings.setAutoBackupUnfinished(name, unfinished) } catch (_: IOException) { }
    }

    /**
     * Once the backup [newest] is complete: deletes the [unfinished] auto-backups and those beyond the newest [Keep]; other
     * files are never touched. What can't be deleted is tried again by the next run.
     */
    private suspend fun prune(folder: BackupFolder, unfinished: Set<String>, newest: String) {
        val (cutOff, good) = runCatching { folder.list() }.getOrDefault(emptyList()).filter(AutoName::matches).partition { it in unfinished }
        (good.sortedDescending().drop(Keep) + cutOff).forEach { runCatching { folder.delete(it) } }
        // Forget the names whose files are gone, unless the storage app's list is incomplete.
        val left = runCatching { folder.list() }.getOrDefault(emptyList())
        if (newest in left) (unfinished - left.toSet()).forEach { noteUnfinished(it, false) }
    }

    companion object {
        const val Prefix = "thimbly-auto"
        const val Keep = 5

        /** Stored error codes, shown translated in Settings. */
        const val ERROR_FOLDER = "folder_unavailable"
        const val ERROR_STORAGE_FULL = "storage_full"
        const val ERROR_FAILED = "failed"

        /** The code to store for a failed [run]. */
        fun errorCode(e: Exception): String = when {
            e.message == ERROR_FOLDER -> ERROR_FOLDER
            e.isStorageFull() -> ERROR_STORAGE_FULL
            else -> ERROR_FAILED
        }

        private val AutoName = Regex("""^thimbly-auto-\d{4}-\d{2}-\d{2}-\d{6}\.zip$""")
    }
}

/** A SAF tree (folder picked by the user, persisted permission). */
class SafBackupFolder(private val context: Context, private val treeUri: Uri) : BackupFolder {
    private val resolver get() = context.contentResolver
    private val folderDoc: Uri get() = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    override fun isAccessible(): Boolean {
        val granted = resolver.persistedUriPermissions.any { it.uri == treeUri && it.isWritePermission }
        if (!granted) return false
        return runCatching { resolver.query(folderDoc, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 } }
            .getOrNull() == true
    }

    private fun children(): List<Pair<String, String>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return resolver.query(uri, cols, null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(0)) }
        }.orEmpty()
    }

    override fun list(): List<String> = children().map { it.first }

    override fun create(name: String): OutputStream {
        val doc = DocumentsContract.createDocument(resolver, folderDoc, "application/zip", name) ?: throw IOException("Could not create $name")
        return resolver.openOutputStream(doc) ?: throw IOException("Could not open $name")
    }

    override fun delete(name: String) {
        children().filter { it.first == name }.forEach { (_, id) ->
            DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
        }
    }

    companion object {
        /** Gives up access to a folder that is no longer used. */
        fun release(context: Context, treeUri: Uri) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }

        /** Keeps access to the picked folder across restarts. */
        fun persist(context: Context, treeUri: Uri) {
            context.contentResolver.takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }
}

/** WorkManager entry point; records success or the error in the settings (shown in Settings → Backup). */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as SewFarApp).container
        val settings = container.settings
        val folder = settings.autoBackupFolder.first() ?: return Result.success()
        return try {
            val ran = container.backup.exclusive {
                AutoBackup(container.backup, settings).run(SafBackupFolder(applicationContext, Uri.parse(folder)), LocalDateTime.now())
            }
            // A restore or manual backup is running: try again shortly (WorkManager's backoff) instead of skipping a week.
            if (!ran) return Result.retry()
            settings.recordAutoBackup(success = true, error = null, at = container.time.nowMillis())
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // stopped by WorkManager: not a failure
        } catch (e: Exception) {
            settings.recordAutoBackup(success = false, error = AutoBackup.errorCode(e), at = container.time.nowMillis())
            Result.success() // no retry storm: the error is shown and the next weekly run tries again
        }
    }

    companion object {
        private const val Weekly = "auto-backup-weekly"
        private const val Now = "auto-backup-now"

        /** Weekly, no idle or charging constraint (SPEC 8.2). */
        fun schedule(context: Context, enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            if (enabled) {
                work.enqueueUniquePeriodicWork(Weekly, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS).build())
            } else {
                work.cancelUniqueWork(Weekly)
            }
        }

        /** Returns once the job is stored; throws if it can't be, e.g. on a full storage. */
        suspend fun runNow(context: Context) {
            // KEEP: a second tap must not cancel a backup that is being written.
            WorkManager.getInstance(context).enqueueUniqueWork(Now, androidx.work.ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<AutoBackupWorker>().build()).await()
        }
    }
}
