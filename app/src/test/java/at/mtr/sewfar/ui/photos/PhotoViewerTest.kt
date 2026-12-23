package at.mtr.sewfar.ui.photos

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.photos.PhotoFiles
import at.mtr.sewfar.data.photos.PhotoLoader
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5: full-screen viewer swipes between photos and closes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en")
class PhotoViewerTest {
    @get:Rule val compose = createComposeRule()

    private val files = PhotoFiles(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "viewer-test"))
    private val ids = listOf("p1", "p2", "p3").onEach { id -> files.write(id) { TestDb.jpeg(60, 40).inputStream() } }

    @After fun tearDown() { files.dir.deleteRecursively() }

    private fun show(initial: String?, onClose: () -> Unit = {}) = compose.setContent {
        CompositionLocalProvider(LocalPhotoLoader provides PhotoLoader(files)) {
            PhotoViewerScreen(ids, initial, onClose)
        }
    }

    @Test
    fun swipesBetweenPhotos() {
        show(initial = null)
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        compose.onNodeWithTag("photoPager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("2 / 3").assertIsDisplayed()
    }

    /** The 3:2 photo fits the width; zoomed in, a drag stops at its edges, and it stays centred where it is smaller. */
    @Test
    fun aZoomedPhotoStaysOnTheScreen() {
        show(initial = null)
        val photo = compose.onNodeWithContentDescription("Photo")
        // Decoded on another thread, which the test clock doesn't wait for; before that, a drag has no edges to stop at and moves nothing.
        compose.waitUntil(5_000) { photo.isDisplayed() }
        compose.onNodeWithTag("photoPager").performTouchInput { doubleClick() }
        val pager = compose.onNodeWithTag("photoPager").fetchSemanticsNode().size
        fun drag(towards: TouchInjectionScope.() -> Unit) {
            repeat(6) { compose.onNodeWithTag("photoPager").performTouchInput(towards) }
            compose.waitForIdle()
        }
        // The zoomed image node is 2.5 times the pager; the photo in it is as wide and lies centred.
        drag { swipeRight() }
        drag { swipeDown() }
        val shown = photo.fetchSemanticsNode().positionInRoot
        assertEquals(0f, shown.x, 1f)
        val zoomedHeight = pager.width / 1.5f * 2.5f
        val restingY = pager.height * (1 - 2.5f) / 2
        assertEquals(restingY + maxOf(0f, (zoomedHeight - pager.height) / 2), shown.y, 1f)
        drag { swipeLeft() }
        assertEquals(pager.width * (1 - 2.5f), photo.fetchSemanticsNode().positionInRoot.x, 1f)
    }

    @Test
    fun deletesAndPinsTheShownPhoto() {
        var deleted: String? = null
        var pinned: String? = null
        compose.setContent {
            CompositionLocalProvider(LocalPhotoLoader provides PhotoLoader(files)) {
                PhotoViewerScreen(ids, "p2", onClose = {}, onDelete = { deleted = it }, pinnedId = "p2", onSetCover = { pinned = it ?: "auto" })
            }
        }
        compose.onNodeWithTag("photoDelete").performClick()
        compose.onNodeWithContentDescription("Choose cover automatically").performClick() // p2 is pinned: unpin
        assertEquals("p2" to "auto", deleted to pinned)
    }

    @Test
    fun galleryIsReadOnlyAndCaptionOpensTheProject() {
        var opened: String? = null
        compose.setContent {
            CompositionLocalProvider(LocalPhotoLoader provides PhotoLoader(files)) {
                PhotoViewerScreen(ids, "p2", onClose = {}, captionOf = { "Project of $it" }, onCaption = { opened = it })
            }
        }
        compose.onNodeWithTag("photoDelete").assertDoesNotExist()
        compose.onNodeWithTag("photoCover").assertDoesNotExist()
        compose.onNodeWithText("Project of p2").performClick()
        assertEquals("p2", opened)
    }

    @Test
    fun sharesTheShownPhoto() {
        var shared: String? = null
        compose.setContent {
            CompositionLocalProvider(LocalPhotoLoader provides PhotoLoader(files)) {
                PhotoViewerScreen(ids, "p3", onClose = {}, onShare = { shared = it })
            }
        }
        compose.onNodeWithContentDescription("Share photo").performClick()
        assertEquals("p3", shared)
    }

    @Test
    fun opensAtInitialPhotoAndCloses() {
        var closed = false
        show(initial = "p3") { closed = true }
        compose.onNodeWithText("3 / 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        assertTrue(closed)
    }

    /** SPEC 3.5: "Edit photo" opens the editor; Rotate then Done reports a quarter turn, Done alone nothing. */
    @Test
    fun editorRotatesAndReportsTheEdit() {
        var edit: at.mtr.sewfar.data.photos.PhotoEdit? = null
        var dismissed = 0
        compose.setContent {
            CompositionLocalProvider(LocalPhotoLoader provides PhotoLoader(files)) {
                var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
                PhotoViewerScreen(ids, "p2", onClose = {}, onEdit = { open = it })
                open?.let { PhotoEditDialog(it, onDone = { e -> edit = e; open = null }, onDismiss = { dismissed++; open = null }) }
            }
        }
        compose.onNodeWithContentDescription("Edit photo").performClick()
        compose.onNodeWithTag("photoEditDone").performClick()
        assertEquals(1 to null, dismissed to edit)

        compose.onNodeWithTag("photoEdit").performClick()
        compose.onNodeWithContentDescription("Rotate").performClick()
        compose.onNodeWithText("Done").performClick()
        assertEquals(at.mtr.sewfar.data.photos.PhotoEdit.None.turned(), edit)
    }
}
