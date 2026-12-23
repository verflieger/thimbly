package at.mtr.sewfar.ui.photos

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.R
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.photos.ImageProcessor
import at.mtr.sewfar.data.photos.PhotoResult
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.ui.common.LocalMessages
import kotlinx.coroutines.Dispatchers
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.FileProvider
import java.io.File
import java.io.Serializable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Camera via the system camera app (SPEC 3.5): no CAMERA permission. The photo goes to a temp file in the cache, which whoever
 * gets it in [onPhoto] releases; a cancelled capture leaves none. Returns the launcher.
 */
@Composable
fun rememberTakePhoto(onPhoto: (PickedPhoto) -> Unit): () -> Unit {
    val context = LocalContext.current
    // Survives the activity being recreated while the camera app is in front.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingPath?.let(::File) ?: return@rememberLauncherForActivityResult
        pendingPath = null
        // An empty file, too, is a photo that could not be added.
        if (success) onPhoto(PickedPhoto.temp(file)) else file.delete()
    }
    return {
        val file = (context.applicationContext as SewFarApp).container.photoIntake.cameraFile()
        pendingPath = file.path
        launcher.launch(FileProvider.getUriForFile(context, "${context.packageName}.camera", file))
    }
}

/** Gallery via the system Photo Picker (no storage permission): up to [max] photos, null = as many as it allows. */
@Composable
fun rememberPickPhotos(max: Int?, onPhotos: (List<PickedPhoto>) -> Unit): () -> Unit {
    val use = { uris: List<Uri> -> if (uris.isNotEmpty()) onPhotos(uris.map { PickedPhoto(it.toString()) }) }
    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    if (max == 1) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { use(listOfNotNull(it)) }
        return { launcher.launch(request) }
    }
    val contract = remember(max) { if (max == null) ActivityResultContracts.PickMultipleVisualMedia() else ActivityResultContracts.PickMultipleVisualMedia(max) }
    val launcher = rememberLauncherForActivityResult(contract) { use(it) }
    return { launcher.launch(request) }
}

/** What went wrong, in the user's words (SPEC 3.5): how many photos failed and, if so, that the storage is full; null if nothing did. */
fun PhotoResult<*>.problem(res: Resources): String? = if (failed == 0) null else listOfNotNull(
    res.getQuantityString(R.plurals.photos_failed, failed, failed),
    if (storageFull) res.getString(R.string.backup_error_storage_full) else null,
).joinToString("\n")

/** Shows a result's [problem], if any, in the message bar; may be called after the screen is gone. */
@Composable
fun photoProblemMessage(): (PhotoResult<*>) -> Unit {
    val messages = LocalMessages.current
    val res = LocalResources.current
    return { result -> result.problem(res)?.let(messages::show) }
}

/**
 * The photos of a "New …" form (SPEC 3.5), from [rememberFormPhotos]: [add] what was chosen, wait while [preparing], then take the prepared
 * files from [result]. Everything survives a recreated activity: what was still waiting is prepared again.
 */
@Stable
class FormPhotos internal constructor(saved: Saved) {
    internal data class Saved(
        val result: PhotoResult<String> = PhotoResult(), val waiting: List<PickedPhoto> = emptyList(), val picked: Int = 0, val cut: Boolean = false,
    ) : Serializable

    internal var state by mutableStateOf(saved)
        private set

    /** The prepared files so far, and what went wrong since the last [add]. */
    val result get() = state.result
    val preparing get() = state.waiting.isNotEmpty()

    /** Prepared or still waiting. */
    val count get() = result.ready.size + state.waiting.size

    /** Starts over with [photos], at most [max] of them, and without the last ones' messages. */
    fun add(photos: List<PickedPhoto>, max: Int = photos.size) {
        clear()
        val taken = photos.take(max)
        state = Saved(waiting = taken.map { it.copy(several = taken.size > 1) }, picked = taken.size, cut = photos.size > max)
    }

    fun remove(path: String) {
        File(path).delete()
        state = state.copy(result = result.copy(ready = result.ready - path))
    }

    /** The form was closed without saving: its files go. */
    fun clear() {
        result.ready.forEach { File(it).delete() }
        state.waiting.forEach { it.release() }
        state = Saved()
    }

    internal suspend fun prepareAll(prepare: suspend (PickedPhoto) -> String) {
        // After the app was killed, the cache may have been cleared meanwhile.
        val gone = result.ready.filterNot { File(it).exists() }
        if (gone.isNotEmpty()) state = state.copy(result = result.copy(ready = result.ready - gone.toSet(), failed = result.failed + gone.size))
        while (true) {
            val photo = state.waiting.firstOrNull() ?: return
            val prepared = PhotoResult.each(listOf(photo)) { prepare(it) }
            currentCoroutineContext().ensureActive() // cancelled by a rotation: this photo is prepared again
            if (state.waiting.firstOrNull() == photo) {
                state = state.copy(result = result + prepared, waiting = state.waiting.drop(1))
                photo.release()
            } else prepared.ready.forEach { File(it).delete() } // closed or replaced meanwhile
        }
    }
}

/** A form's [FormPhotos]; call it outside the form's dialog. [prepare] is PhotoIntake.prepare. */
@Composable
fun rememberFormPhotos(prepare: suspend (PickedPhoto) -> String): FormPhotos {
    val photos = rememberSaveable(saver = Saver({ it.state }, ::FormPhotos)) { FormPhotos(FormPhotos.Saved()) }
    LaunchedEffect(photos, photos.preparing) { photos.prepareAll(prepare) }
    return photos
}

/** Several gallery photos in a [StagedPhotoField] (SPEC 4.4): at most [max], announced by [hint] beside the empty tile. */
class SeveralPhotos(val max: Int, val hint: String)

/**
 * The photo of a "New …" form (SPEC 4.4, 4.1): "Add photo" (take or pick), then the chosen photo with ×, and below it what went
 * wrong. With [several] the gallery offers more than one photo.
 */
@Composable
fun StagedPhotoField(photos: FormPhotos, several: SeveralPhotos? = null) {
    val takePhoto = rememberTakePhoto { photos.add(listOf(it)) }
    val max = several?.max ?: 1
    val pickPhotos = rememberPickPhotos(max) { photos.add(it, max) }
    val path = photos.result.ready.firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            photos.preparing -> Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            path == null -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AddPhotoTile(takePhoto, pickPhotos)
                several?.let { Text(it.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            else -> Box {
                StagedThumbnail(path)
                // On a tonal circle, so the × stays visible on any photo.
                IconButton(onClick = { photos.remove(path) }, modifier = Modifier.align(Alignment.TopEnd).testTag("removeStagedPhoto")) {
                    Icon(
                        Icons.Outlined.Close, stringResource(R.string.action_remove),
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f), CircleShape).padding(4.dp),
                    )
                }
            }
        }
        PhotoNotes(photos)
    }
}

/** Progress and problems of a form's photos, then [more] (SPEC 3.5, 4.4); nothing if there is nothing to say. */
@Composable
fun PhotoNotes(photos: FormPhotos, more: String? = null) {
    val (result, waiting, picked, cut) = photos.state
    val notes = listOfNotNull(
        if (waiting.isEmpty() || picked == 1) null else stringResource(R.string.batch_preparing, picked - waiting.size + 1, picked),
        result.problem(LocalResources.current),
        if (cut) stringResource(R.string.batch_cut, picked) else null,
        more,
    )
    if (notes.isNotEmpty()) Text(notes.joinToString("\n"), Modifier.testTag("batchNotes"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A staged photo, decoded small. */
@Composable
fun StagedThumbnail(path: String) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }
            val sample = ImageProcessor.sampleSize(bounds.outWidth, bounds.outHeight, 384)
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
    }
    Box(Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).testTag("stagedPhoto")) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

