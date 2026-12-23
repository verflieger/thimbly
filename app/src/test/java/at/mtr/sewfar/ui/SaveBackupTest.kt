package at.mtr.sewfar.ui

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.OsConstants
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.ShadowStorage
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SPEC 8.2: a failed "Save backup" deletes its cut-off file, but never a file the person chose to replace. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class SaveBackupTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var storage: OneFileStorage
    private val file get() = storage.file

    @Before fun setUp() {
        storage = Robolectric.setupContentProvider(OneFileStorage::class.java, "test.storage")
        ShadowStorage.fsyncError = OsConstants.ENOSPC
    }

    @After fun tearDown() { ShadowStorage.fsyncError = 0 }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Taps "Save backup", lets [inPicker] act while the system's picker is open and waits for the save to fail. */
    private fun failingSave(inPicker: () -> Unit = {}) {
        compose.onNodeWithTag("settings").performClick()
        waitFor("Save backup")
        compose.onNodeWithText("Save backup").performScrollTo().performClick()
        compose.waitForIdle()
        val request = shadowOf(compose.activity).nextStartedActivityForResult.intent
        inPicker()
        compose.runOnUiThread {
            shadowOf(compose.activity).receiveResult(request, Activity.RESULT_OK, Intent().setData(Uri.parse("content://test.storage/document/1")))
        }
        waitFor("Not enough storage space. Free some up and try again.")
    }

    @Test
    fun aNewFileIsDeleted() {
        // A file system may round the time down to before the tap.
        failingSave { file.createNewFile(); file.setLastModified(System.currentTimeMillis()) }
        assertFalse(file.exists())
    }

    @Test
    fun aReplacedFileStays() {
        file.writeText("an older backup")
        file.setLastModified(System.currentTimeMillis() - 60_000)
        failingSave()
        assertTrue(file.exists())
    }

    @Test
    fun aReplacedFileStaysEvenIfItWasEmpty() {
        file.createNewFile()
        file.setLastModified(System.currentTimeMillis() - 60_000)
        failingSave()
        assertTrue(file.exists())
    }

    /** E.g. a sync app wrote it while the picker was open. */
    @Test
    fun aReplacedFileStaysEvenIfItJustChanged() {
        failingSave { file.writeText("an older backup") }
        assertTrue(file.exists())
    }

    @Test
    fun aFileStaysIfTheStorageAppDoesNotSayWhenItChanged() {
        storage.tellsTime = false
        failingSave { file.createNewFile() }
        assertTrue(file.exists())
    }
}

/** A storage app with one document. */
class OneFileStorage : ContentProvider() {
    val file get() = File(context!!.cacheDir, "picked.zip")
    var tellsTime = true

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor =
        MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED)).apply { addRow(arrayOf(if (tellsTime) file.lastModified() else null)) }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == "android:deleteDocument") file.delete()
        return Bundle()
    }

    override fun getType(uri: Uri) = "application/zip"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
