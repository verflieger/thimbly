package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.data.db.PatternEntity
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.data.db.damagedFiles
import at.mtr.sewfar.data.photos.ImageProcessor
import at.mtr.sewfar.data.photos.PhotoEdit
import at.mtr.sewfar.data.photos.PhotoFiles
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.PhotoOwner
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Photos of projects, patterns and fabrics (SPEC 3.5). The image is processed and stored first, then the
 * row is inserted; a crash in between leaves only an orphan file, which [purgeFiles] removes. A deleted photo's
 * row is removed by the purge after the Undo window (SoftDeleter.purge), which makes its file an orphan too.
 */
class PhotoRepository(
    private val db: SewFarDatabase,
    private val deleter: SoftDeleter,
    private val files: PhotoFiles,
    private val time: TimeSource,
    private val projects: ProjectRepository,
    /** Long edge for new photos (SPEC 3.5): normal or fine, from the settings. */
    private val maxEdge: suspend () -> Int = { ImageProcessor.MaxEdge },
) {
    private val dao = db.photoDao()

    fun observe(ownerType: PhotoOwner, ownerId: String): Flow<List<PhotoEntity>> = dao.observeForOwner(ownerType, ownerId)

    fun observeAllOfType(ownerType: PhotoOwner): Flow<List<PhotoEntity>> = dao.observeAllOfType(ownerType)

    /** Adds a photo to a project or pattern (SPEC 3.5). */
    suspend fun add(ownerType: PhotoOwner, ownerId: String, open: () -> InputStream): String {
        val id = store(open)
        insert(ownerType, ownerId, id)
        return id
    }

    /** Stores an already processed JPEG as it is and returns its photo ID; [insert] must follow within the Undo window. */
    suspend fun storeProcessed(file: File): String = withContext(Dispatchers.IO) { Ids.random().also { files.writeProcessed(it, file) } }

    /** Adds the row of the stored photo [id]. */
    suspend fun insert(ownerType: PhotoOwner, ownerId: String, id: String) = db.withTransaction {
        val now = time.nowMillis()
        dao.insert(PhotoEntity(id, ownerType, ownerId, dao.nextOrder(ownerType, ownerId), createdAt = now, updatedAt = now))
        if (ownerType == PhotoOwner.PROJECT) db.projectDao().touch(ownerId, now)
    }

    /** Deletes a photo; row and file go once the Undo window has passed. */
    suspend fun delete(photoId: String): DeletionToken? = deleter.delete("photo", photoId)

    /**
     * Rotates and crops a photo (SPEC 3.5): the edited file becomes a new photo that takes the original's place
     * (caption, day, position, cover pin) and the original is deleted. Null, and nothing stored, if the photo is gone, also if it was deleted meanwhile.
     */
    suspend fun edit(photoId: String, edit: PhotoEdit): PhotoEdited? {
        suspend fun original() = dao.get(photoId)?.takeIf { it.deletedAt == null }
        if (original() == null) return null
        val editedId = Ids.random()
        withContext(Dispatchers.IO) { files.writeEdited(editedId, photoId, edit) }
        val edited = db.withTransaction {
            // Read again: writing the file takes a while, and the photo may have been deleted or changed.
            val original = original() ?: return@withTransaction null
            val now = time.nowMillis()
            dao.insert(original.copy(id = editedId, updatedAt = now))
            val pinned = pinnedOf(original.ownerType, original.ownerId) == photoId
            if (pinned) setCover(original.ownerType, original.ownerId, editedId)
            val token = checkNotNull(deleter.delete("photo", photoId)) // throws, so the insert rolls back
            PhotoEdited(original, editedId, token, pinned)
        }
        if (edited == null) withContext(Dispatchers.IO) { files.delete(editedId) }
        return edited
    }

    /**
     * The photo pinned as an owner's cover (SPEC 3.5), null while none is; with [pinnedOf] and [setCover] the only
     * code that knows which table holds the pin.
     */
    fun observePinned(ownerType: PhotoOwner, ownerId: String): Flow<String?> = when (ownerType) {
        PhotoOwner.PROJECT -> db.projectDao().observe(ownerId).map { it?.coverPhotoId }
        PhotoOwner.PATTERN -> db.patternDao().observeOne(ownerId).map { it?.coverPhotoId }
        PhotoOwner.FABRIC -> db.fabricDao().observeOne(ownerId).map { it?.fabric?.coverPhotoId }
    }

    private suspend fun pinnedOf(ownerType: PhotoOwner, ownerId: String): String? = when (ownerType) {
        PhotoOwner.PROJECT -> db.projectDao().get(ownerId)?.coverPhotoId
        PhotoOwner.PATTERN -> db.patternDao().get(ownerId)?.coverPhotoId
        PhotoOwner.FABRIC -> db.fabricDao().get(ownerId)?.coverPhotoId
    }

    /** A photo's caption (SPEC 3.5); empty removes it. */
    suspend fun setCaption(photoId: String, caption: String) = db.withTransaction {
        val photo = dao.get(photoId) ?: return@withTransaction
        val now = time.nowMillis()
        dao.update(photo.copy(caption = caption.trim(), updatedAt = now))
        if (photo.ownerType == PhotoOwner.PROJECT) db.projectDao().touch(photo.ownerId, now)
    }

    /** Pins the cover of a project or pattern (SPEC 3.5); null returns to the automatic cover. */
    suspend fun setCover(ownerType: PhotoOwner, ownerId: String, photoId: String?) = db.withTransaction {
        when (ownerType) {
            PhotoOwner.PROJECT -> projects.edit(ownerId) { it.copy(coverPhotoId = photoId) }
            PhotoOwner.PATTERN -> db.patternDao().get(ownerId)
                ?.let { db.patternDao().update(it.copy(coverPhotoId = photoId, updatedAt = time.nowMillis())) }
            PhotoOwner.FABRIC -> db.fabricDao().get(ownerId)
                ?.let { db.fabricDao().update(it.copy(coverPhotoId = photoId, updatedAt = time.nowMillis())) }
        }
    }

    /**
     * Removes photo files without a row (SPEC 3.5): photos purged after the Undo window, and files a crash left before
     * their row was inserted. Files younger than the Undo window stay, as their row may still be on its way. All stay
     * while a damaged database is kept, as it may hold their rows (SPEC 7).
     */
    suspend fun purgeFiles() = withContext(Dispatchers.IO) {
        val cutoff = time.nowMillis() - SoftDeleter.UndoWindowMillis
        val known = dao.allIds().toSet()
        if (db.damagedFiles().isNotEmpty()) return@withContext // asked after the IDs, which may come from a new, empty database
        files.stored().forEach { (id, modified) -> if (id !in known && modified < cutoff) files.delete(id) }
    }

    private suspend fun store(open: () -> InputStream): String {
        val edge = maxEdge()
        return withContext(Dispatchers.IO) { Ids.random().also { id -> files.write(id, edge, open) } }
    }
}

/** What [PhotoRepository.edit] did, for its Undo (AppContainer.undo). */
data class PhotoEdited(val original: PhotoEntity, val editedId: String, val token: DeletionToken, val wasPinned: Boolean)

/** The cover of a project (SPEC 3.5): the pinned photo if it still exists, else the newest one. */
fun coverOf(photos: List<PhotoEntity>, pinnedId: String?): String? =
    photos.firstOrNull { it.id == pinnedId }?.id ?: photos.maxByOrNull { it.sortOrder }?.id

/**
 * Pattern ID → cover photo ID (SPEC 3.5): the pinned photo if it still exists, else the oldest one (usually the
 * envelope, taken first). Patterns without photos have no entry.
 */
fun patternCovers(patterns: List<PatternEntity>, photos: List<PhotoEntity>): Map<String, String> =
    oldestCovers(patterns.associate { it.id to it.coverPhotoId }, photos)

/** Fabric ID → cover photo ID, like patterns (SPEC 4.4). */
fun fabricCovers(fabrics: List<FabricWithUse>, photos: List<PhotoEntity>): Map<String, String> =
    oldestCovers(fabrics.associate { it.fabric.id to it.fabric.coverPhotoId }, photos)

/**
 * Owner ID → cover photo ID for patterns and fabrics (SPEC 3.5, 4.4): the pinned photo ([pinned] owner ID → pinned
 * photo ID) if it still exists, else the oldest one. Owners without photos have no entry.
 */
fun oldestCovers(pinned: Map<String, String?>, photos: List<PhotoEntity>): Map<String, String> {
    val byOwner = photos.groupBy { it.ownerId }
    return pinned.mapNotNull { (id, pin) ->
        val own = byOwner[id] ?: return@mapNotNull null
        id to (own.firstOrNull { it.id == pin } ?: own.minBy { it.sortOrder }).id
    }.toMap()
}
