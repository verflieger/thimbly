package at.mtr.sewfar.ui.photos

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import at.mtr.sewfar.R
import at.mtr.sewfar.ui.common.bottomBarPadding

private const val MaxZoom = 5f
private const val DoubleTapZoom = 2.5f

/**
 * Full-screen viewer (SPEC 3.5): swipe between [photoIds], pinch or double-tap to zoom.
 * Panning is only active while zoomed, so swipes at normal size go to the pager.
 * Top right: share (with [onShare]), rotate and crop (with [onEdit]), "Use as cover" (with [onSetCover]; filled while the shown photo is [pinnedId]) and delete (with [onDelete]).
 * With [captionOf], the shown photo's caption sits at the bottom with its day ([dayOf]); a tap calls [onCaption]
 * (photos of a project or pattern: edits it, [captionHint] while empty; gallery: opens the project). Hidden while zoomed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoViewerScreen(
    photoIds: List<String>,
    initialPhotoId: String?,
    onClose: () -> Unit,
    onDelete: ((String) -> Unit)? = null,
    pinnedId: String? = null,
    onSetCover: ((String?) -> Unit)? = null,
    captionOf: ((String) -> String)? = null,
    dayOf: ((String) -> String)? = null,
    captionHint: String? = null,
    onCaption: (String) -> Unit = {},
    onShare: ((String) -> Unit)? = null,
    onEdit: ((String) -> Unit)? = null,
) {
    if (photoIds.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val pager = rememberPagerState(initialPage = photoIds.indexOf(initialPhotoId).coerceAtLeast(0)) { photoIds.size }
    var zoomed by remember { mutableStateOf(false) }
    // Always dark, like a photo app, regardless of the theme; so the status bar's icons are light until the viewer is left.
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, modifier = Modifier.fillMaxSize().testTag("photoPager"), key = { photoIds[it] }) { page ->
            ZoomablePhoto(photoIds[page], active = pager.currentPage == page, onZoomed = { zoomed = it })
        }
        if (captionOf != null && !zoomed) {
            val current = photoIds[pager.currentPage.coerceAtMost(photoIds.lastIndex)]
            val caption = captionOf(current)
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f), Color.Black.copy(alpha = 0.75f))))
                    .clickable(onClickLabel = captionHint ?: caption, role = Role.Button) { onCaption(current) }
                    .bottomBarPadding().padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("photoCaption"),
            ) {
                if (caption.isNotBlank() || captionHint == null) {
                    Text(caption, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Edit, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(captionHint, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                dayOf?.let { Text(it(current), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall) }
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            // The counter sits next to ×, not centred, so large text never runs into the buttons on the right.
            Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = Color.White)
                }
                if (photoIds.size > 1) Text(stringResource(R.string.photo_counter, pager.currentPage + 1, photoIds.size), color = Color.White)
            }
            val current = photoIds[pager.currentPage.coerceAtMost(photoIds.lastIndex)]
            Row(Modifier.align(Alignment.TopEnd)) {
                if (onShare != null) {
                    IconButton(onClick = { onShare(current) }, modifier = Modifier.testTag("photoShare")) {
                        Icon(Icons.Outlined.Share, stringResource(R.string.photo_share), tint = Color.White)
                    }
                }
                if (onSetCover != null) {
                    val pinned = current == pinnedId
                    IconButton(onClick = { onSetCover(if (pinned) null else current) }, modifier = Modifier.testTag("photoCover")) {
                        Icon(
                            if (pinned) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            stringResource(if (pinned) R.string.photo_unpin_cover else R.string.photo_set_cover), tint = Color.White,
                        )
                    }
                }
                if (onEdit != null) {
                    IconButton(onClick = { onEdit(current) }, modifier = Modifier.testTag("photoEdit")) {
                        Icon(Icons.Outlined.Crop, stringResource(R.string.photo_edit), tint = Color.White)
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = { onDelete(current) }, modifier = Modifier.testTag("photoDelete")) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.photo_delete), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhoto(photoId: String, active: Boolean, onZoomed: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Leaving a page resets its zoom.
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }
    val isZoomed = scale > 1f
    LaunchedEffect(active, isZoomed) { if (active) onZoomed(isZoomed) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    var photo by remember { mutableStateOf(IntSize.Zero) }
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, MaxZoom)
        // The photo moves until its edge meets the screen's; where it is smaller than the screen it stays centred.
        val fit = if (photo == IntSize.Zero) 0f else minOf(screen.width / photo.width.toFloat(), screen.height / photo.height.toFloat())
        val maxX = ((photo.width * fit * scale - screen.width) / 2).coerceAtLeast(0f)
        val maxY = ((photo.height * fit * scale - screen.height) / 2).coerceAtLeast(0f)
        offset = Offset((offset.x + panChange.x).coerceIn(-maxX, maxX), (offset.y + panChange.y).coerceIn(-maxY, maxY))
    }
    PhotoImage(
        photoId,
        minEdgePx = Int.MAX_VALUE, // full stored size (at most 4096 px with fine photos)
        contentScale = ContentScale.Fit,
        onLoaded = { photo = it },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { screen = it }
            .pointerInput(photoId) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = DoubleTapZoom
                    }
                })
            }
            .transformable(transform, canPan = { scale > 1f })
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}
