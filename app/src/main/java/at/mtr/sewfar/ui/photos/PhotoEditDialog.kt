package at.mtr.sewfar.ui.photos

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.mtr.sewfar.R
import at.mtr.sewfar.data.photos.PhotoEdit
import at.mtr.sewfar.ui.common.IgnoreSecondTap
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MinSide = 0.1f
private const val EditorEdgePx = 2048

private val EditSaver = Saver<PhotoEdit, List<Float>>(
    save = { listOf(it.quarterTurns.toFloat(), it.left, it.top, it.right, it.bottom) },
    restore = { PhotoEdit(it[0].toInt(), it[1], it[2], it[3], it[4]) },
)

/**
 * Rotate and crop (SPEC 3.5): the whole photo with a crop frame (corners resize, inside moves), "Rotate" turns photo
 * and frame clockwise. "Done" calls [onDone] with the edit, or [onDismiss] without a change; ✕ or back discards.
 */
@Composable
fun PhotoEditDialog(photoId: String, onDone: (PhotoEdit) -> Unit, onDismiss: () -> Unit) {
    var edit by rememberSaveable(photoId, stateSaver = EditSaver) { mutableStateOf(PhotoEdit.None) }
    IgnoreSecondTap()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = Color.White) }
                Box(Modifier.weight(1f))
                IconButton(onClick = { edit = edit.turned() }, modifier = Modifier.testTag("photoRotate")) {
                    Icon(Icons.AutoMirrored.Outlined.RotateRight, stringResource(R.string.photo_rotate), tint = Color.White)
                }
                TextButton(onClick = { if (edit.isNoChange) onDismiss() else onDone(edit) }, modifier = Modifier.testTag("photoEditDone")) {
                    Text(stringResource(R.string.action_done), color = Color.White)
                }
            }
            val loader = LocalPhotoLoader.current
            val bitmap by produceState<Bitmap?>(null, photoId) { value = withContext(Dispatchers.IO) { loader.load(photoId, EditorEdgePx) } }
            bitmap?.let { CropArea(it, edit, { edit = it }, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp)) }
        }
    }
}

@Composable
private fun CropArea(bitmap: Bitmap, edit: PhotoEdit, onChange: (PhotoEdit) -> Unit, modifier: Modifier) {
    val image = bitmap.asImageBitmap()
    val current by rememberUpdatedState(edit)
    val change by rememberUpdatedState(onChange)
    // Where the turned photo sits in a box of [size], fitted and centred.
    fun shown(size: Size): Rect {
        val turned = current.quarterTurns % 2 == 1
        val w = if (turned) bitmap.height else bitmap.width
        val h = if (turned) bitmap.width else bitmap.height
        val scale = min(size.width / w, size.height / h)
        val topLeft = Offset((size.width - w * scale) / 2, (size.height - h * scale) / 2)
        return Rect(topLeft, Size(w * scale, h * scale))
    }
    Box(
        modifier
            .testTag("photoCropArea")
            // Corners near the screen edge would otherwise start the system back gesture and close the editor.
            .systemGestureExclusion()
            .pointerInput(Unit) {
                val grab = 32.dp.toPx()
                var corner: Int? = null // 0 top left, 1 top right, 2 bottom right, 3 bottom left; null moves the frame
                var active = false
                detectDragGestures(
                    onDragStart = { pos ->
                        val d = shown(Size(size.width.toFloat(), size.height.toFloat()))
                        val e = current
                        val corners = listOf(
                            Offset(d.left + e.left * d.width, d.top + e.top * d.height),
                            Offset(d.left + e.right * d.width, d.top + e.top * d.height),
                            Offset(d.left + e.right * d.width, d.top + e.bottom * d.height),
                            Offset(d.left + e.left * d.width, d.top + e.bottom * d.height),
                        )
                        // The nearest corner in reach: on a small frame the reach areas overlap.
                        corner = corners.indices.filter { abs(corners[it].x - pos.x) < grab && abs(corners[it].y - pos.y) < grab }
                            .minByOrNull { (corners[it] - pos).getDistance() }
                        val frame = Rect(corners[0], corners[2])
                        active = corner != null || frame.contains(pos)
                    },
                    onDrag = { pointer, drag ->
                        if (!active) return@detectDragGestures
                        pointer.consume()
                        val d = shown(Size(size.width.toFloat(), size.height.toFloat()))
                        change(dragged(current, corner, drag.x / d.width, drag.y / d.height))
                    },
                )
            }
            .drawBehind {
                val d = shown(size)
                val w = (if (current.quarterTurns % 2 == 1) d.height else d.width)
                val h = (if (current.quarterTurns % 2 == 1) d.width else d.height)
                rotate(90f * current.quarterTurns, d.center) {
                    drawImage(
                        image,
                        dstOffset = IntOffset((d.center.x - w / 2).roundToInt(), (d.center.y - h / 2).roundToInt()),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    )
                }
                val frame = Rect(
                    d.left + current.left * d.width, d.top + current.top * d.height,
                    d.left + current.right * d.width, d.top + current.bottom * d.height,
                )
                val dim = Color.Black.copy(alpha = 0.6f)
                drawRect(dim, d.topLeft, Size(d.width, frame.top - d.top))
                drawRect(dim, Offset(d.left, frame.bottom), Size(d.width, d.bottom - frame.bottom))
                drawRect(dim, Offset(d.left, frame.top), Size(frame.left - d.left, frame.height))
                drawRect(dim, Offset(frame.right, frame.top), Size(d.right - frame.right, frame.height))
                drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(2.dp.toPx()))
                val handle = 16.dp.toPx()
                val thick = 4.dp.toPx()
                listOf(frame.topLeft to Offset(1f, 1f), frame.topRight to Offset(-1f, 1f),
                    frame.bottomRight to Offset(-1f, -1f), frame.bottomLeft to Offset(1f, -1f)).forEach { (p, dir) ->
                    drawLine(Color.White, p, p + Offset(dir.x * handle, 0f), thick)
                    drawLine(Color.White, p, p + Offset(0f, dir.y * handle), thick)
                }
            },
    )
}

/** [edit] with its frame dragged by ([dx], [dy]) fractions: a [corner] (0–3 clockwise from top left) or, if null, the whole frame. */
internal fun dragged(edit: PhotoEdit, corner: Int?, dx: Float, dy: Float): PhotoEdit = with(edit) {
    when (corner) {
        null -> {
            val mx = dx.coerceIn(-left, 1 - right)
            val my = dy.coerceIn(-top, 1 - bottom)
            copy(left = left + mx, right = right + mx, top = top + my, bottom = bottom + my)
        }
        else -> {
            val l = if (corner == 0 || corner == 3) (left + dx).coerceIn(0f, right - MinSide) else left
            val r = if (corner == 1 || corner == 2) (right + dx).coerceIn(left + MinSide, 1f) else right
            val t = if (corner == 0 || corner == 1) (top + dy).coerceIn(0f, bottom - MinSide) else top
            val b = if (corner == 2 || corner == 3) (bottom + dy).coerceIn(top + MinSide, 1f) else bottom
            copy(left = l, right = r, top = t, bottom = b)
        }
    }
}
