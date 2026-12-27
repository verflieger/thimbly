package at.mtr.sewfar

import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.NewPattern
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import at.mtr.sewfar.data.FabricRepository
import at.mtr.sewfar.data.MachineRepository
import at.mtr.sewfar.data.PatternRepository
import at.mtr.sewfar.data.PersonRepository
import at.mtr.sewfar.data.PhotoEdited
import at.mtr.sewfar.data.PhotoRepository
import at.mtr.sewfar.data.ProjectPage
import at.mtr.sewfar.data.ProjectRepository
import at.mtr.sewfar.data.PurchaseRepository
import at.mtr.sewfar.data.SettingsRepository
import at.mtr.sewfar.data.TimeSource
import at.mtr.sewfar.data.backup.AutoBackupWorker
import at.mtr.sewfar.data.backup.BackupRepository
import at.mtr.sewfar.data.backup.SafBackupFolder
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.data.photos.ImageProcessor
import at.mtr.sewfar.data.photos.PhotoFiles
import at.mtr.sewfar.data.photos.PhotoIntake
import at.mtr.sewfar.data.photos.PhotoLoader
import at.mtr.sewfar.data.photos.PhotoResult
import at.mtr.sewfar.ui.common.Messages
import at.mtr.sewfar.ui.common.Saving
import at.mtr.sewfar.ui.common.removeOldShares
import at.mtr.sewfar.ui.photos.problem
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.PhotoOwner
import java.io.File
import java.util.Optional
import java.io.IOException

/** Creates and owns long-lived objects (database, repositories, settings). */
class AppContainer(private val context: Context) {
    /** Lives as long as the app process; for work that must not be cancelled with a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The app's snackbars; a message waits here until a screen is open. */
    val messages = Messages(SnackbarHostState(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { string(R.string.action_undo) }

    /** Stores changes, deletes and offers Undo: every write from a screen goes through it. */
    val saving = Saving(appScope, messages, ::string, ::undo)

    val time = TimeSource()

    val database: SewFarDatabase by lazy {
        // Just before the update that brought the units (SPEC 9), on the thread that opens the database: a kill in between repeats both.
        SewFarDatabase.create(context, beforeUpdate = { from ->
            if (from < 11) runCatching { runBlocking { settings.keepMetric() } }.onFailure { Log.w("SewFar", "Units not kept", it) }
        })
    }

    private val deleter: SoftDeleter by lazy { SoftDeleter(database, time, onDelete = ::schedulePurge) }

    val projects: ProjectRepository by lazy { ProjectRepository(database, deleter, time, ::rememberLongStops) }
    val patterns: PatternRepository by lazy { PatternRepository(database, deleter, time) }
    val persons: PersonRepository by lazy { PersonRepository(database, deleter, time) }
    val machines: MachineRepository by lazy { MachineRepository(database, deleter, time) }
    val purchases: PurchaseRepository by lazy { PurchaseRepository(database, deleter, time, ::pinCurrency) }
    val fabrics: FabricRepository by lazy { FabricRepository(database, deleter, time, ::pinCurrency) }

    val photoFiles: PhotoFiles by lazy { PhotoFiles(context.filesDir) }
    val photos: PhotoRepository by lazy {
        PhotoRepository(database, deleter, photoFiles, time, projects, ::photoEdge)
    }
    val photoIntake: PhotoIntake by lazy { PhotoIntake(context, photos, time, ::photoEdge) }
    val projectPage: ProjectPage by lazy { ProjectPage(database, projects, persons, patterns, machines, fabrics, photos) }
    val photoLoader: PhotoLoader by lazy { PhotoLoader(photoFiles) }
    val timerNotification: TimerNotification by lazy { TimerNotification(context, projects.observeRunning()) }

    val backup: BackupRepository by lazy {
        BackupRepository(
            database, photoFiles, context.filesDir, context.cacheDir, time, versionName, settings,
        )
    }

    val settings: SettingsRepository by lazy { SettingsRepository.create(context) }

    /** [SettingsRepository.units], known at once after a rotation; null = not read yet, empty = not chosen (SPEC 9). */
    val units: StateFlow<Optional<LengthUnits>?> = settings.units.map { Optional.ofNullable(it) }.stateIn(appScope, SharingStarted.Eagerly, null)

    val versionName: String by lazy {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }

    /** A text in the app's language, for searches built outside the UI (the list's fabric types). */
    fun string(id: Int): String = context.getString(id)

    /** Restores everything one deletion removed (SPEC 6), the only way to undo a deletion; [saving] calls it. */
    suspend fun undo(token: DeletionToken) = deleter.undo(token)

    /** Undoes a photo edit (SPEC 3.5): the original comes back, pin included, and the edited photo is deleted. */
    suspend fun undo(edit: PhotoEdited) = undoPhotoEdit(database, deleter, photos, edit)

    /** Runs [block] in [appScope] and waits for it, for a job that reports its own errors; everything else is stored through [saving]. */
    suspend fun <T> runInApp(block: suspend () -> T): T = appScope.async { block() }.await()

    /**
     * Turns the automatic backup on with [folder] (SPEC 8.2): from Settings or the home reminder. False if Android
     * refused the folder; the caller shows an error instead of crashing.
     */
    suspend fun useAutoBackupFolder(folder: Uri): Boolean = runCatching {
        runInApp {
            SafBackupFolder.persist(context, folder)
            val previous = settings.autoBackupFolder.first()
            settings.setAutoBackupFolder(folder.toString())
            previous?.let(Uri::parse)?.takeIf { it != folder }?.let { SafBackupFolder.release(context, it) }
            AutoBackupWorker.schedule(context, enabled = true) // in appScope: leaving the screen doesn't skip it
            if (previous != null) AutoBackupWorker.runNow(context) // the weekly schedule goes on, but the new folder is empty
        }
    }.onFailure { Log.w("SewFar", "Could not use the backup folder", it) }.isSuccess

    /**
     * Once per start: says that "Save backup" was cut off (SPEC 8.2) or the database was damaged (SPEC 7). Started by the first screen, as a start in the
     * background may end before anyone reads the message.
     */
    val cutOffSaveCheck = appScope.launch(start = CoroutineStart.LAZY) {
        runCatching {
            if (SettingsRepository.ManualBackup in settings.unfinishedBackups.first()) {
                messages.show(string(R.string.backup_unfinished))
                settings.noteBackupUnfinished(SettingsRepository.ManualBackup, false)
            }
        }.onFailure { Log.w("SewFar", "Could not check for a cut-off backup", it) }
        runCatching { if (backup.dataLost) messages.show(string(R.string.database_damaged)) }
            .onFailure { Log.w("SewFar", "Could not check for a damaged database", it) }
    }

    /** Runs a manual [save], noted as unfinished until it is saved or has failed (SPEC 8.2). */
    suspend fun noteSave(save: suspend () -> Unit) {
        cutOffSaveCheck.join() // or it could take this save for an old one
        settings.noteBackupUnfinished(SettingsRepository.ManualBackup, true)
        try { save() } finally { settings.noteBackupUnfinished(SettingsRepository.ManualBackup, false) }
    }

    /** The timers are already stopped: a question that can't be remembered (SPEC 3.3) must not read as a failed stop. */
    private suspend fun rememberLongStops(ids: List<String>) {
        try { settings.addPendingLongStops(ids) } catch (e: IOException) { Log.w("SewFar", "Long stop not remembered", e) }
    }

    /** Long edge for new photos (SPEC 3.5). */
    private suspend fun photoEdge(): Int = if (settings.finePhotos.first()) ImageProcessor.FineEdge else ImageProcessor.MaxEdge

    /** Stores the phone's currency when an expense is first saved or edited, so a later region change doesn't relabel the amounts (SPEC 4.3). */
    private suspend fun pinCurrency() {
        if (settings.currency.first() == null) settings.setCurrency(at.mtr.sewfar.ui.common.currencyOf(null).currencyCode)
    }

    /**
     * Creates a fabric with its prepared photo (SPEC 4.4), linked to [projectId] when created from a project's picker;
     * returns its ID. A photo that can't be stored leaves the fabric without one and shows the reason.
     */
    suspend fun createFabric(fabric: NewFabric, photoPath: String?, projectId: String? = null): String = createWithPhoto(PhotoOwner.FABRIC, photoPath) {
        if (projectId != null) projectPage.createFabric(projectId, fabric) else fabrics.create(fabric)
    }

    /**
     * Creates one fabric or notion per prepared photo (SPEC 4.4), the first one newest; returns their IDs. The files are stored first,
     * then all rows in one transaction, so none is ever left without its photo; one whose photo can't be stored is not created.
     */
    suspend fun createFabrics(batch: List<Pair<NewFabric, String>>): PhotoResult<String> {
        val stored = PhotoResult.each(batch) { (fabric, path) -> fabric to photos.storeProcessed(File(path)) }
        val added = PhotoResult<String>(failed = stored.failed, storageFull = stored.storageFull)
        return runCatching {
            database.withTransaction {
                val now = time.nowMillis()
                stored.ready.mapIndexed { i, (fabric, photoId) -> fabrics.create(fabric, now - i).also { photos.insert(PhotoOwner.FABRIC, it, photoId) } }
            }
        }.fold({ added.copy(ready = it) }, { added.failing(it, stored.ready.size) })
            .also { batch.forEach { (_, path) -> File(path).delete() } }
    }

    /** Creates a pattern with its prepared photo (SPEC 4.1), like [createFabric]. */
    suspend fun createPattern(pattern: NewPattern, photoPath: String?, projectId: String? = null): String = createWithPhoto(PhotoOwner.PATTERN, photoPath) {
        if (projectId != null) projectPage.createPattern(projectId, pattern) else patterns.create(pattern)
    }

    private suspend fun createWithPhoto(owner: PhotoOwner, photoPath: String?, create: suspend () -> String): String {
        val photo = photoPath?.let(::File)
        try {
            val id = create()
            if (photo != null) showPhotoProblem(PhotoResult.each(listOf(photo)) { photos.insert(owner, id, photos.storeProcessed(it)) })
            return id
        } finally {
            photo?.delete()
        }
    }

    /** Says which photos failed, if any (SPEC 3.5). */
    fun showPhotoProblem(result: PhotoResult<*>) {
        result.problem(context.resources)?.let(messages::show)
    }

    /** Re-applies the weekly auto-backup schedule on start (KEEP: an existing schedule stays as it is). */
    fun keepAutoBackupScheduled() {
        appScope.launch {
            val folder = settings.autoBackupFolder.first()
            // A start-up chore must never crash the app (e.g. WorkManager not initialised in tests).
            runCatching { AutoBackupWorker.schedule(context, enabled = folder != null) }
                .onFailure { android.util.Log.w("SewFar", "Could not schedule automatic backup", it) }
        }
    }

    /**
     * On start: finish or roll back a photo swap an interrupted import left behind (SPEC 8.2), then purge what was
     * deleted before the Undo window (SPEC 6), then remove old shared files and what a killed restore left. Order matters: the
     * file purge must see the final folder.
     */
    fun purgeInBackground() {
        appScope.launch {
            runCatching { backup.recoverPhotoSwap() }.onFailure { android.util.Log.e("SewFar", "Photo swap recovery failed", it) }
            runCatching { database.projectDao().foldLearnedIntoNotes(time.nowMillis()) }
                .onFailure { android.util.Log.e("SewFar", "Moving 'What I learned' to notes failed", it) }
            runCatching { database.projectDao().foldFabricIntoNotes(time.nowMillis()) }
                .onFailure { android.util.Log.e("SewFar", "Moving the fabric notes to notes failed", it) }
            purge()
            removeOldShares(context)
            runCatching { backup.removeLeftovers() }.onFailure { android.util.Log.e("SewFar", "Removing restore leftovers failed", it) }
        }
    }

    /** After a deletion: purge once its Undo window has passed (a restart before then purges on start). */
    private fun schedulePurge() {
        appScope.launch {
            delay(SoftDeleter.UndoWindowMillis + 1_000)
            purge()
        }
    }

    /** Removes deleted rows whose Undo window has passed, then the photo files left without a row (SPEC 6). */
    private suspend fun purge() {
        runCatching { deleter.purge(); if (!backup.photoSwapPending) photos.purgeFiles() }.onFailure { android.util.Log.e("SewFar", "Purge failed", it) }
    }
}

/** [AppContainer.undo] of a photo edit; separate so tests can run it against a [SewFarDatabase] of their own. */
internal suspend fun undoPhotoEdit(db: SewFarDatabase, deleter: SoftDeleter, photos: PhotoRepository, edit: PhotoEdited) =
    db.withTransaction {
        deleter.undo(edit.token)
        photos.delete(edit.editedId)
        if (edit.wasPinned) photos.setCover(edit.original.ownerType, edit.original.ownerId, edit.original.id)
    }
