package at.mtr.sewfar.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.domain.PhotoOwner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SPEC 8.2: "Restore backup" in Settings, from the picked file on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class RestoreFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as SewFarApp
    private val importCopy get() = File(app.cacheDir, "import-pending.zip")

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Taps "Restore backup" and answers the system's file picker with [content]. */
    private fun pick(content: InputStream) {
        val uri = Uri.parse("content://test/backup.zip")
        shadowOf(app.contentResolver).registerInputStream(uri, content)
        compose.onNodeWithTag("settings").performClick()
        waitFor("Restore backup")
        compose.onNodeWithText("Restore backup").performScrollTo().performClick()
        compose.waitForIdle()
        val request = shadowOf(compose.activity).nextStartedActivityForResult.intent
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(request, Activity.RESULT_OK, Intent().setData(uri)) }
    }

    @Test
    fun cancelDeletesTheCopyButRotatingKeepsIt() {
        val zip = runBlocking { ByteArrayOutputStream().also { app.container.backup.export(it) }.toByteArray() }
        pick(zip.inputStream())
        waitFor("Replace all data?")
        compose.activityRule.scenario.recreate()
        waitFor("Replace all data?")
        assertTrue(importCopy.exists())
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Replace all data?").assertDoesNotExist()
        assertFalse(importCopy.exists())
    }

    private fun tapRestore() {
        waitFor("Restore backup")
        compose.onNodeWithText("Restore backup").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun pickersOpened() = generateSequence { shadowOf(compose.activity).nextStartedActivityForResult }.count()

    @Test
    fun aDoubleTapOpensOnePickerAndTheButtonWorksAgainAfterwards() {
        compose.onNodeWithTag("settings").performClick()
        tapRestore()
        tapRestore()
        assertEquals(1, pickersOpened())

        // The picker covers the app and is cancelled.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        tapRestore()
        assertEquals(1, pickersOpened())

        // Rotated, or recreated after process death, while the picker is open.
        compose.activityRule.scenario.recreate()
        tapRestore()
        assertEquals(1, pickersOpened())
    }

    private fun failing(cause: Exception) = object : InputStream() {
        override fun read(): Int = throw IOException("write failed", cause)
    }

    @Test
    fun aFullStorageIsNamed() {
        pick(failing(ErrnoException("write", OsConstants.ENOSPC)))
        waitFor("Not enough storage space. Free some up and try again.")
    }

    @Test
    fun otherErrorsKeepTheirMessage() {
        pick(failing(ErrnoException("write", OsConstants.EIO)))
        waitFor("That didn't work")
    }

    @Test
    fun theAppStartRemovesTheCopyOfAKilledRestore() {
        importCopy.writeText("x")
        app.container.purgeInBackground() // what SewFarApp does on start
        compose.waitUntil(5_000) { !importCopy.exists() }
    }

    /** SPEC 8.2: another app may still be reading a newer one. */
    @Test
    fun theAppStartRemovesSharedBackupsOlderThanADay() {
        val (old, new) = listOf("old.zip", "new.zip").map { File(app.cacheDir, "exports/$it").apply { parentFile!!.mkdirs(); writeText("x") } }
        old.setLastModified(System.currentTimeMillis() - 86_460_000)
        app.container.purgeInBackground()
        compose.waitUntil(5_000) { !old.exists() }
        assertTrue(new.exists())
    }

    /** SPEC 8.2: while a photo swap is unfinished, the purge on start leaves photo files without a row alone. */
    @Test
    fun theAppStartKeepsPhotoFilesOfAnUnfinishedSwap() {
        val photos = app.container.photoFiles.dir
        val old = File(photos, "old.jpg").apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(0) }
        // The swap can't be finished: a folder with a file in it is in the photo's place.
        File(photos, "new.jpg/x").mkdirs()
        File(app.filesDir, "photos.new").mkdirs()
        File(app.filesDir, "photos.new/new.jpg").writeText("x")
        val marker = File(app.filesDir, "photo-swap.marker").apply { writeText("") }
        runBlocking { app.container.database.photoDao().insert(PhotoEntity(id = "new", ownerType = PhotoOwner.PROJECT, ownerId = "p", sortOrder = 0, createdAt = 1, updatedAt = 1)) }
        fun start() {
            importCopy.writeText("x")
            app.container.purgeInBackground()
            compose.waitUntil(5_000) { !importCopy.exists() } // its last step
        }

        start()
        assertTrue(old.exists())

        File(photos, "new.jpg").deleteRecursively()
        start()
        compose.waitUntil(5_000) { !marker.exists() && !old.exists() }
    }
}
