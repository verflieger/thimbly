package at.mtr.sewfar.ui

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5: a photo's caption is added and shown in the viewer; the row shows only the day. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en")
class PhotoCaptionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun captionIsAddedInTheViewerButNotShownInTheRow() {
        val c = (compose.activity.application as SewFarApp).container
        runBlocking {
            val project = c.projects.create("Skirt")
            c.photos.add(PhotoOwner.PROJECT, project) { TestDb.jpeg(60, 40).inputStream() }
        }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Skirt")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Skirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("status-DONE")).fetchSemanticsNodes().isNotEmpty() }
        // The cover above the sections opens the viewer like the row's thumbnail.
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Photo").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription("Photo").onFirst().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Add caption")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("photoCaption").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("First fitting")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("First fitting")).fetchSemanticsNodes().isNotEmpty() }
        Espresso.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("status-DONE")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("First fitting").assertDoesNotExist()
    }
}
