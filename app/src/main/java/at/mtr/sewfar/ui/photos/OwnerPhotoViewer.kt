package at.mtr.sewfar.ui.photos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.TextDialog
import kotlinx.coroutines.launch

/**
 * The photo viewer of one project, pattern or fabric (SPEC 3.5), opened at [photoId]: captions and days, delete with
 * Undo, rotate and crop with Undo, pin the cover, share.
 */
@Composable
fun OwnerPhotoViewer(container: AppContainer, owner: PhotoOwner, ownerId: String, photoId: String?, onClose: () -> Unit, onShare: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val owned = remember(owner, ownerId) { OwnerPhotos(container, owner, ownerId, scope) }
    val photos by owned.photos.collectAsStateWithLifecycle()
    val pinnedId by owned.pinnedId.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val deletedText = stringResource(R.string.photo_deleted)
    val editedText = stringResource(R.string.photo_edited)
    val editFailedText = stringResource(R.string.photo_edit_failed)
    var editingCaption by rememberSaveable { mutableStateOf<String?>(null) }
    var editingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val list = photos ?: return
    val byId = list.associateBy { it.id }
    val days = list.associate { it.id to photoDay(it.createdAt) }
    PhotoViewerScreen(
        list.map { it.id }, photoId, onClose = onClose,
        captionOf = { id -> byId[id]?.caption.orEmpty() },
        dayOf = { id -> days[id].orEmpty() },
        captionHint = stringResource(R.string.photo_add_caption),
        onCaption = { id -> editingCaption = id },
        onDelete = { id -> scope.launch { owned.delete(id)?.let { messages.showUndo(deletedText, it) } } },
        pinnedId = pinnedId,
        onSetCover = owned::setCover,
        onShare = onShare,
        onEdit = { id -> editingPhoto = id },
    )
    editingPhoto?.let { id ->
        PhotoEditDialog(
            id,
            onDone = { edit ->
                editingPhoto = null
                // appScope: closing the viewer mid-save must not turn a saved edit into "could not be edited".
                container.appScope.launch {
                    val edited = runCatching { container.photos.edit(id, edit) }
                        .onFailure { android.util.Log.w("SewFar", "Photo edit failed", it) }.getOrNull()
                    if (edited != null) messages.showUndo(editedText) { container.undo(edited) } else messages.show(editFailedText)
                }
            },
            onDismiss = { editingPhoto = null },
        )
    }
    editingCaption?.let { id ->
        TextDialog(
            stringResource(R.string.photo_caption), stringResource(R.string.photo_caption),
            initial = byId[id]?.caption.orEmpty(), required = false,
            onSave = { text -> container.appScope.launch { container.photos.setCaption(id, text) }; editingCaption = null },
            onDismiss = { editingCaption = null },
        )
    }
}
