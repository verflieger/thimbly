package at.mtr.sewfar.ui.photos

import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.data.coverOf
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.data.oldestCovers
import at.mtr.sewfar.data.photos.PhotoEdit
import at.mtr.sewfar.data.photos.PhotoImportException
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The photos of one project, pattern or fabric (SPEC 3.5): the list (null until loaded), the pinned and the shown
 * cover, and the photo strip's and viewer's actions. Writes run in the app scope, so they survive leaving the page.
 */
class OwnerPhotos(private val container: AppContainer, private val owner: PhotoOwner, private val ownerId: String, scope: CoroutineScope) {
    private val repo = container.photos

    val photos: StateFlow<List<PhotoEntity>?> = repo.observe(owner, ownerId).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    val pinnedId: StateFlow<String?> = repo.observePinned(owner, ownerId).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** A project shows its newest photo, a pattern or fabric its oldest (usually the envelope or the first shot). */
    val coverId: StateFlow<String?> = combine(photos, pinnedId) { ps, pin ->
        val list = ps.orEmpty()
        if (owner == PhotoOwner.PROJECT) coverOf(list, pin) else oldestCovers(mapOf(ownerId to pin), list)[ownerId]
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** Adds photos and says which failed, or calls [onAdded] if none did, also when the page was left or recreated meanwhile. */
    fun add(picked: List<PickedPhoto>, onAdded: () -> Unit = {}) {
        container.appScope.launch {
            val result = container.photoIntake.addTo(owner, ownerId, picked)
            if (result.failed > 0) container.showPhotoProblem(result) else withContext(Dispatchers.Main) { onAdded() }
        }
    }

    /** Deletes with Undo (SPEC 6). */
    fun delete(photoId: String) {
        container.saving.delete(R.string.photo_deleted) { repo.delete(photoId) }
    }

    /** Rotates and crops with Undo (SPEC 3.5). */
    fun edit(photoId: String, edit: PhotoEdit) {
        container.saving.withUndo({ container.string(R.string.photo_edited) }, undo = container::undo, failed = R.string.photo_edit_failed) {
            try {
                repo.edit(photoId, edit) ?: throw PhotoImportException("The photo is gone")
            } catch (e: OutOfMemoryError) {
                throw PhotoImportException("Too large to edit", e)
            }
        }
    }

    fun setCaption(photoId: String, caption: String) {
        container.saving.save { repo.setCaption(photoId, caption) }
    }

    /** Pins [photoId] as the cover; null returns to the automatic one. */
    fun setCover(photoId: String?) {
        container.saving.save { repo.setCover(owner, ownerId, photoId) }
    }
}
