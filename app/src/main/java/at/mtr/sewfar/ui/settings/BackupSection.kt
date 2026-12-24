package at.mtr.sewfar.ui.settings

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.data.backup.AutoBackup
import at.mtr.sewfar.data.backup.AutoBackupWorker
import at.mtr.sewfar.data.backup.BackupException
import at.mtr.sewfar.data.backup.BackupRepository
import at.mtr.sewfar.data.backup.SafBackupFolder
import at.mtr.sewfar.data.backup.isStorageFull
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.common.shareFile
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val Loading = "\u0000loading"
private const val NoFolder = "\u0000none"

/**
 * True only if the picker certainly created [uri] after [since], instead of returning a file to replace: it is empty and
 * was last changed after that. False if the storage app doesn't tell.
 */
private fun ContentResolver.isNewFile(uri: Uri, since: Long): Boolean = runCatching {
    val changedAt = query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)!!.use { if (it.moveToFirst()) it.getLong(0) else 0 }
    changedAt >= since && openInputStream(uri)!!.use { it.read() } == -1
}.getOrDefault(false)

/** Settings → Backup (SPEC 8.2, 9). */
@Composable
fun BackupSection(container: AppContainer) {
    val context = LocalContext.current
    // Jobs outlive the screen: they must not hold on to (or start activities from) a destroyed activity.
    val appContext = context.applicationContext
    val messages = LocalMessages.current
    val backup = container.backup
    val settings = container.settings
    // Loading sentinel, so the switch doesn't flicker off-then-on while the setting is read.
    val folderSetting by remember(settings) { settings.autoBackupFolder.map { it ?: NoFolder } }.collectAsStateWithLifecycle(initialValue = Loading)
    val folder = folderSetting.takeIf { it != Loading && it != NoFolder }
    val lastAt by settings.lastAutoBackupAt.collectAsStateWithLifecycle(initialValue = null)
    val lastError by settings.lastAutoBackupError.collectAsStateWithLifecycle(initialValue = null)
    val errorFolderText = stringResource(R.string.auto_backup_error_folder)
    val errorFailedText = stringResource(R.string.auto_backup_error_failed)
    // Held by the repository, so leaving Settings or rotating the phone doesn't hide a running job (SPEC 8.2).
    val busy by backup.busy.collectAsStateWithLifecycle()
    val restoring by backup.restoring.collectAsStateWithLifecycle()
    val plan by backup.pendingImport.collectAsStateWithLifecycle()
    val safetyExists = remember(busy) { backup.safetyExport.exists() }
    val savedText = stringResource(R.string.backup_saved)
    val restoredText = stringResource(R.string.backup_restored)
    val failedText = stringResource(R.string.backup_failed)
    val storageFullText = stringResource(R.string.backup_error_storage_full)
    val errorTexts = mapOf(
        BackupException.Reason.NOT_A_BACKUP to stringResource(R.string.backup_error_not_backup),
        BackupException.Reason.NEWER_FORMAT to stringResource(R.string.backup_error_newer),
        BackupException.Reason.PROTOTYPE to stringResource(R.string.backup_error_prototype),
    )
    val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(currentLocale)

    fun showFailure(e: Exception) =
        messages.show(if (e.isStorageFull()) storageFullText else errorTexts[(e as? BackupException)?.reason] ?: failedText)

    /**
     * Runs [block] as the backup job in the app scope (after one that is already running, e.g. the automatic backup)
     * and reports its real outcome as a snackbar, also after leaving Settings.
     */
    fun work(successText: String?, block: suspend () -> Unit) = container.appScope.launch {
        try {
            while (!backup.exclusive(block)) backup.busy.first { !it }
            successText?.let(messages::show)
        } catch (e: Exception) {
            showFailure(e)
        }
    }

    fun fileName() = BackupRepository.fileName("thimbly-backup", LocalDateTime.now())

    // Saved, as Android may recreate the screen behind the picker. Unknown: no file counts as new.
    var saveTappedAt by rememberSaveable { mutableLongStateOf(Long.MAX_VALUE) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val since = saveTappedAt
        if (uri != null) container.appScope.launch {
            container.noteSave { // also while it waits for a running job, as the picker has already created the file
                work(savedText) {
                    val resolver = appContext.contentResolver
                    val isNew = resolver.isNewFile(uri, since)
                    try {
                        // "wt": a replaced file that was longer must not keep its old end.
                        resolver.openOutputStream(uri, "wt")!!.use { backup.export(it) }
                    } catch (e: Throwable) {
                        if (isNew) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                        throw e
                    }
                }.join()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) work(null) { backup.pendingImport.value = backup.prepareImport(appContext.contentResolver.openInputStream(uri)!!) }
    }
    // A double tap must not open two pickers, as both would write the same copy. Back on this screen, none is open.
    var picking by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { picking = false }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) container.appScope.launch { if (!container.useAutoBackupFolder(uri)) messages.show(failedText) }
    }

    Column {
        // A restore shows the app-wide dialog instead (SewFarRoot).
        if (busy && !restoring) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        ListItem(
            headlineContent = { Text(stringResource(R.string.backup_export)) },
            modifier = Modifier.clickable(enabled = !busy) {
                saveTappedAt = System.currentTimeMillis()
                exportLauncher.launch(fileName())
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.backup_share)) },
            modifier = Modifier.clickable(enabled = !busy) {
                work(null) { shareFile(appContext, fileName(), "application/zip") { backup.export(it) } }
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.backup_import)) },
            modifier = Modifier.clickable(
                enabled = !busy,
                onClick = dropUnlessResumed {
                    if (!picking) {
                        picking = true
                        importLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    }
                },
            ),
        )
        if (safetyExists) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.backup_restore_safety)) },
                supportingContent = { Text(stringResource(R.string.backup_restore_safety_summary)) },
                modifier = Modifier.clickable(enabled = !busy) { work(null) { backup.pendingImport.value = backup.prepareSafetyRestore() } },
            )
        }
        if (folderSetting != Loading) ListItem(
            headlineContent = { Text(stringResource(R.string.auto_backup)) },
            supportingContent = {
                Column {
                    if (folder == null) Text(stringResource(R.string.auto_backup_hint))
                    folder?.let { Text(stringResource(R.string.auto_backup_folder, Uri.parse(it).lastPathSegment?.substringAfter(':').orEmpty())) }
                    if (folder != null) {
                        Text(lastAt?.let { stringResource(R.string.auto_backup_last, Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(formatter)) }
                            ?: stringResource(R.string.auto_backup_never))
                    }
                    lastError?.let { code ->
                        val reason = when (code) {
                            AutoBackup.ERROR_FOLDER -> errorFolderText
                            AutoBackup.ERROR_STORAGE_FULL -> storageFullText
                            AutoBackup.ERROR_DAMAGED -> stringResource(R.string.auto_backup_error_damaged)
                            else -> errorFailedText
                        }
                        Text(stringResource(R.string.auto_backup_error, reason), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            trailingContent = {
                Switch(checked = folder != null, enabled = !busy, onCheckedChange = { on ->
                    if (on) {
                        folderLauncher.launch(null)
                    } else {
                        container.saving.save {
                            settings.setAutoBackupFolder(null) // first: if it can't be stored, the backup stays on and keeps its folder
                            folder?.let { SafBackupFolder.release(appContext, Uri.parse(it)) }
                            AutoBackupWorker.schedule(appContext, enabled = false)
                        }
                    }
                })
            },
        )
        if (folder != null) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                TextButton(enabled = !busy, onClick = {
                    container.appScope.launch { try { AutoBackupWorker.runNow(appContext) } catch (e: Exception) { showFailure(e) } }
                }) { Text(stringResource(R.string.auto_backup_now)) }
                if (lastError != null) {
                    TextButton(enabled = !busy, onClick = { folderLauncher.launch(null) }) { Text(stringResource(R.string.auto_backup_choose_folder)) }
                }
            }
        }
        Text(
            stringResource(R.string.backup_phone_switch), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }

    plan?.let { p ->
        AlertDialog(
            onDismissRequest = backup::cancelImport,
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = {
                Text(stringResource(R.string.backup_confirm_text, p.counts["project"] ?: 0, p.counts["pattern"] ?: 0, p.counts["person"] ?: 0, p.counts["photo"] ?: 0, p.counts["purchase"] ?: 0))
            },
            confirmButton = {
                TextButton(onClick = { backup.pendingImport.value = null; work(restoredText) { backup.import(p) } }) { Text(stringResource(R.string.backup_replace)) }
            },
            dismissButton = { TextButton(onClick = backup::cancelImport) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
