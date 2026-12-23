package at.mtr.sewfar.ui.photos

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import at.mtr.sewfar.data.photos.ImageProcessor
import kotlinx.coroutines.Dispatchers
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens an input stream on a picked or captured image; called several times by the pipeline. */
typealias ImageSource = () -> InputStream

internal fun Context.source(uri: Uri): ImageSource = { requireNotNull(contentResolver.openInputStream(uri)) { "Cannot open $uri" } }

/**
 * Camera via the system camera app (SPEC 3.5): no CAMERA permission. The photo goes to a temp file in the cache,
 * which is deleted after [onPhoto] returns or when capture is cancelled. Returns the launcher.
 */
@Composable
fun rememberTakePhoto(onPhoto: suspend (ImageSource) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Survives the activity being recreated while the camera app is in front.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingPath?.let(::File) ?: return@rememberLauncherForActivityResult
        pendingPath = null
        if (success && file.length() > 0) {
            scope.launch {
                try {
                    // Leaving the screen cancels its scope; finish storing the photo before the temp file goes.
                    withContext(NonCancellable) { onPhoto { file.inputStream() } }
                } finally {
                    file.delete()
                }
            }
        } else {
            file.delete()
        }
    }
    return {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        pendingPath = file.path
        launcher.launch(FileProvider.getUriForFile(context, "${context.packageName}.camera", file))
    }
}

/** Gallery via the system Photo Picker (no storage permission). [multiple] allows picking several at once. */
@Composable
fun rememberPickPhotos(multiple: Boolean, onPhotos: suspend (List<ImageSource>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    if (multiple) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            if (uris.isNotEmpty()) scope.launch { onPhotos(uris.map(context::source)) }
        }
        return { launcher.launch(request) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { onPhotos(listOf(context.source(uri))) }
    }
    return { launcher.launch(request) }
}

/** Gallery like [rememberPickPhotos], up to [max] photos, as URIs, which a form can keep while it is recreated (SPEC 4.4). */
@Composable
private fun rememberPickUris(max: Int, onPicked: (List<Uri>) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max)) { if (it.isNotEmpty()) onPicked(it) }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Several gallery photos in a [StagedPhotoField] (SPEC 4.4): at most [max], announced by [hint] beside the empty tile. [onPicked] gets two or more. */
class SeveralPhotos(val max: Int, val hint: String, val onPicked: (List<Uri>) -> Unit)

/**
 * The photo of a "New …" form (SPEC 4.4, 4.1): "Add photo" (take or pick), then the chosen photo with ×. [stage]
 * processes it into the cache and its path goes to [onPath]; [staging] (hoisted, so Save can wait for it) is true meanwhile.
 * With [several] the gallery offers more than one photo; a single one is used as always.
 */
@Composable
fun StagedPhotoField(
    path: String?, staging: Boolean, stage: suspend (ImageSource) -> String, onStaging: (Boolean) -> Unit,
    several: SeveralPhotos? = null, onPath: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun use(source: ImageSource) {
        onStaging(true)
        // NonCancellable: a field's dialog replacing the form must not cancel this and leave Save waiting forever.
        scope.launch(NonCancellable) {
            val staged = runCatching { stage(source) }.getOrNull()
            withContext(Dispatchers.Main) { staged?.let(onPath); onStaging(false) }
        }
    }
    // The camera's temp file is gone once this returns, so the photo is staged right here.
    val takePhoto = rememberTakePhoto { source ->
        onStaging(true)
        runCatching { stage(source) }.getOrNull()?.let(onPath)
        onStaging(false)
    }
    val pickPhoto = if (several == null) rememberPickPhotos(multiple = false) { sources -> sources.firstOrNull()?.let(::use) }
    else rememberPickUris(several.max) { uris -> uris.singleOrNull()?.let { use(context.source(it)) } ?: several.onPicked(uris) }
    when {
        staging -> Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        path == null -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AddPhotoTile(takePhoto, pickPhoto)
            several?.let { Text(it.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        else -> Box {
            StagedThumbnail(path)
            // On a tonal circle, so the × stays visible on any photo.
            IconButton(onClick = { File(path).delete(); onPath(null) }, modifier = Modifier.align(Alignment.TopEnd).testTag("removeStagedPhoto")) {
                Icon(
                    Icons.Outlined.Close, stringResource(R.string.action_remove),
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f), CircleShape).padding(4.dp),
                )
            }
        }
    }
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

