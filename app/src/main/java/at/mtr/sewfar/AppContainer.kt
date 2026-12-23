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
import at.mtr.sewfar.data.backup.isStorageFull
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.data.photos.ImageProcessor
import at.mtr.sewfar.data.photos.PhotoFiles
import at.mtr.sewfar.data.photos.PhotoLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.PhotoOwner
import java.io.File
import java.io.InputStream

/** Creates and owns long-lived objects (database, repositories, settings). */
class AppContainer(private val context: Context) {
    /** Lives as long as the app process; for work that must not be cancelled with a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val time = TimeSource()

    val database: SewFarDatabase by lazy { SewFarDatabase.create(context) }

    private val deleter: SoftDeleter by lazy { SoftDeleter(database, time, onDelete = ::schedulePurge) }

    val projects: ProjectRepository by lazy { ProjectRepository(database, deleter, time) { settings.addPendingLongStops(it) } }
    val patterns: PatternRepository by lazy { PatternRepository(database, deleter, time) }
    val persons: PersonRepository by lazy { PersonRepository(database, deleter, time) }
    val machines: MachineRepository by lazy { MachineRepository(database, deleter, time) }
    val purchases: PurchaseRepository by lazy { PurchaseRepository(database, deleter, time, ::pinCurrency) }
    val fabrics: FabricRepository by lazy { FabricRepository(database, deleter, time, ::pinCurrency) }

    val photoFiles: PhotoFiles by lazy { PhotoFiles(context.filesDir) }
    val photos: PhotoRepository by lazy {
        PhotoRepository(database, deleter, photoFiles, time, projects, ::photoEdge)
    }
    val projectPage: ProjectPage by lazy { ProjectPage(database, projects, persons, patterns, machines, fabrics, photos) }
    val photoLoader: PhotoLoader by lazy { PhotoLoader(photoFiles) }
    val timerNotification: TimerNotification by lazy { TimerNotification(context, projects.observeRunning()) }

    val backup: BackupRepository by lazy {
        BackupRepository(
            database, photoFiles, context.filesDir, context.cacheDir, time, versionName, settings,
        )
    }

    val settings: SettingsRepository by lazy { SettingsRepository.create(context) }

    val versionName: String by lazy {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }

    /** A text in the app's language, for searches built outside the UI (the list's fabric types). */
    fun string(id: Int): String = context.getString(id)

    /** Restores everything one deletion removed (SPEC 6); runs in [appScope]. The only way to undo a deletion. */
    suspend fun undo(token: DeletionToken) = runInApp { deleter.undo(token) }

    /** Undoes a photo edit (SPEC 3.5): the original comes back, pin included, and the edited photo is deleted. */
    suspend fun undo(edit: PhotoEdited) = runInApp { undoPhotoEdit(database, deleter, photos, edit) }

    /**
     * Runs [block] in [appScope] and waits for it: the write finishes even if the calling screen goes away
     * (CLAUDE.md, "UI conventions").
     */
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
        }
    }.onFailure { Log.w("SewFar", "Could not use the backup folder", it) }.isSuccess

    /**
     * "New fabric", "New pattern" (SPEC 4.4, 4.1): processes the chosen photo into the cache, where it waits until the fabric exists
     * (oriented, so its thumbnail shows upright; storing it re-encodes once more, a small loss accepted for that);
     * returns its path. Leftovers older than a day are removed; a failed or cancelled photo leaves no file.
     */
    suspend fun stagePhoto(open: () -> InputStream, edge: Int = ImageProcessor.FineEdge): String {
        val dir = File(context.cacheDir, "staged")
        val file = File(dir, "${Ids.random()}.jpg")
        try {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                dir.listFiles().orEmpty().filter { it.lastModified() < time.nowMillis() - 86_400_000L }.forEach { it.delete() }
                ImageProcessor.process(open, file, edge)
            }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        return file.path
    }

    /** One photo of a batch (SPEC 4.4), processed as it will be stored, so saving 30 of them takes no second encoding. */
    suspend fun stageBatchPhoto(open: () -> InputStream): String = stagePhoto(open, photoEdge())

    /** Long edge for new photos (SPEC 3.5). */
    private suspend fun photoEdge(): Int = if (settings.finePhotos.first()) ImageProcessor.FineEdge else ImageProcessor.MaxEdge

    /** Stores the phone's currency when an expense is first saved or edited, so a later region change doesn't relabel the amounts (SPEC 4.3). */
    private suspend fun pinCurrency() {
        if (settings.currency.first() == null) settings.setCurrency(at.mtr.sewfar.ui.common.currencyOf(null).currencyCode)
    }

    /**
     * Creates a fabric with its staged photo (SPEC 4.4), linked to [projectId] when created from a project's picker;
     * returns its ID. A photo that can't be stored leaves the fabric without one.
     */
    suspend fun createFabric(fabric: NewFabric, photoPath: String?, projectId: String? = null): String = runInApp {
        val id = if (projectId != null) projectPage.createFabric(projectId, fabric) else fabrics.create(fabric)
        addStaged(PhotoOwner.FABRIC, id, photoPath)
        id
    }

    /**
     * Creates one fabric or notion per photo from [stageBatchPhoto] (SPEC 4.4), the first one newest. The files are stored first,
     * then all rows in one transaction, so none is ever left without its photo; one whose photo can't be stored is not created.
     */
    suspend fun createFabrics(batch: List<Pair<NewFabric, String>>): FabricsAdded = runInApp {
        var storageFull = false
        fun failed(e: Throwable) {
            Log.w("SewFar", "Batch photo not stored", e)
            storageFull = storageFull || e.isStorageFull()
        }
        val stored = batch.mapNotNull { (fabric, path) ->
            runCatching { fabric to photos.storeProcessed(File(path)) }.onFailure(::failed).getOrNull()
        }
        val ids = runCatching {
            database.withTransaction {
                val now = time.nowMillis()
                stored.mapIndexed { i, (fabric, photoId) -> fabrics.create(fabric, now - i).also { photos.insert(PhotoOwner.FABRIC, it, photoId) } }
            }
        }.onFailure(::failed).getOrDefault(emptyList())
        batch.forEach { (_, path) -> File(path).delete() }
        FabricsAdded(ids, batch.size - ids.size, storageFull)
    }

    /** Creates a pattern with its staged photo (SPEC 4.1), like [createFabric]. */
    suspend fun createPattern(pattern: NewPattern, photoPath: String?, projectId: String? = null): String = runInApp {
        val id = if (projectId != null) projectPage.createPattern(projectId, pattern) else patterns.create(pattern)
        addStaged(PhotoOwner.PATTERN, id, photoPath)
        id
    }

    private suspend fun addStaged(owner: PhotoOwner, id: String, photoPath: String?) {
        photoPath?.let(::File)?.let { file ->
            runCatching { photos.add(owner, id) { file.inputStream() } }.onFailure { Log.w("SewFar", "Staged photo not stored", it) }
            file.delete()
        }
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
     * deleted before the Undo window (SPEC 6), then remove what a killed restore left. Order matters: the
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

/** What [AppContainer.createFabrics] did: the new fabrics, how many photos failed, and whether the storage was full. */
class FabricsAdded(val ids: List<String>, val failed: Int, val storageFull: Boolean)

/** [AppContainer.undo] of a photo edit; separate so tests can run it against a [SewFarDatabase] of their own. */
internal suspend fun undoPhotoEdit(db: SewFarDatabase, deleter: SoftDeleter, photos: PhotoRepository, edit: PhotoEdited) =
    db.withTransaction {
        deleter.undo(edit.token)
        photos.delete(edit.editedId)
        if (edit.wasPinned) photos.setCover(edit.original.ownerType, edit.original.ownerId, edit.original.id)
    }
