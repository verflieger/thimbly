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
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.ShadowStorage
import at.mtr.sewfar.data.SettingsRepository
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

    @After fun tearDown() { ShadowStorage.fsyncError = 0; container.clearNote() }

    private val container get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Taps "Save backup", lets [inPicker] act while the system's picker is open and waits for the save to fail. */
    private fun failingSave(inPicker: () -> Unit = {}) {
        save(inPicker)
        waitFor("Not enough storage space. Free some up and try again.")
    }

    private fun save(inPicker: () -> Unit = {}) {
        compose.onNodeWithTag("settings").performClick()
        waitFor("Save backup")
        compose.onNodeWithText("Save backup").performScrollTo().performClick()
        compose.waitForIdle()
        val request = shadowOf(compose.activity).nextStartedActivityForResult.intent
        inPicker()
        compose.runOnUiThread {
            shadowOf(compose.activity).receiveResult(request, Activity.RESULT_OK, Intent().setData(Uri.parse("content://test.storage/document/1")))
        }
    }

    /** SPEC 8.2: noted while it runs, so that the next start can tell if Android cut it off. */
    @Test
    fun aRunningSaveIsNotTakenForACutOffOneWhenTheScreenIsRecreated() {
        ShadowStorage.fsyncError = 0
        storage.writable = CountDownLatch(1)
        save()
        compose.waitUntil(5_000) { container.isNoted() }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithText(CutOff).assertDoesNotExist()
        assertTrue(container.isNoted())

        storage.writable.countDown()
        waitFor("Backup saved")
        compose.waitUntil(5_000) { !container.isNoted() }
    }

    @Test
    fun aFailedSaveIsNoLongerNoted() {
        storage.writable = CountDownLatch(1)
        save()
        compose.waitUntil(5_000) { container.isNoted() }
        storage.writable.countDown()
        waitFor("Not enough storage space. Free some up and try again.")
        compose.waitUntil(5_000) { !container.isNoted() }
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

private const val CutOff = "The last backup was not finished. Please save it again."

private fun AppContainer.isNoted() = runBlocking { SettingsRepository.ManualBackup in settings.unfinishedBackups.first() }

/** The app's DataStore outlives a test in Robolectric's process. */
private fun AppContainer.clearNote() = runBlocking { settings.noteBackupUnfinished(SettingsRepository.ManualBackup, false) }

/** SPEC 8.2: the start after Android closed the app during "Save backup". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class CutOffSaveTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val container = ApplicationProvider.getApplicationContext<SewFarApp>().container

    @Before fun setUp() = runBlocking { container.settings.noteBackupUnfinished(SettingsRepository.ManualBackup, true) }
    @After fun tearDown() = container.clearNote()

    private fun waitForMessage() =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(CutOff)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theNextStartSaysSoOnce() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForMessage()
            compose.waitUntil(5_000) { !container.isNoted() }
        }
    }

    /** Android closed the app behind the system's picker, whose answer starts a save at once. */
    @Test
    fun aSaveRightAfterTheStartKeepsItsOwnNote() {
        var noted = false
        runBlocking { container.noteSave { noted = container.isNoted() } }
        assertTrue(noted)
        assertFalse(container.isNoted())
        ActivityScenario.launch(MainActivity::class.java).use { waitForMessage() }
    }
}

/** A storage app with one document. */
class OneFileStorage : ContentProvider() {
    val file get() = File(context!!.cacheDir, "picked.zip")
    var tellsTime = true

    /** Writing waits for it. */
    var writable = CountDownLatch(0)

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor =
        MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED)).apply { addRow(arrayOf(if (tellsTime) file.lastModified() else null)) }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if ("w" in mode) writable.await()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == "android:deleteDocument") file.delete()
        return Bundle()
    }

    override fun getType(uri: Uri) = "application/zip"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
