package at.mtr.sewfar.ui.photos

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.system.OsConstants
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.ShadowStorage
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.ui.openRoomList
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5: what the user sees when adding photos works or fails, in each place, with the system's gallery and camera faked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en")
class AddPhotoFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container
    private val full = "Not enough storage space. Free some up and try again."

    /** It keeps the folders of the test before, which are gone. */
    @Before fun forgetFileProviderFolders() =
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()

    private fun waitForTag(tag: String) = compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForText(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun openForm(list: String) {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList(list)
        compose.onNodeWithTag("add").performClick()
    }

    /** Opens the gallery or camera from the tile and answers with [result]. */
    private fun answer(item: String, result: (Intent) -> Intent) {
        waitForTag("addPhoto")
        compose.onAllNodesWithTag("addPhoto").onLast().performScrollTo().performClick() // a form's, not the page's behind it
        compose.onNodeWithText(item).performClick()
        compose.runOnUiThread {
            val started = shadowOf(compose.activity).nextStartedActivityForResult
            shadowOf(compose.activity).receiveResult(started.intent, Activity.RESULT_OK, result(started.intent))
        }
    }

    private fun pick(vararg photos: ByteArray, before: () -> Unit = {}) = answer("From gallery") {
        val uris = photos.mapIndexed { i, bytes ->
            Uri.parse("content://gallery/$i").also { shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(it) { before(); bytes.inputStream() } }
        }
        Intent().apply { clipData = ClipData.newRawUri("", uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }; data = uris.first() }
    }

    private val good get() = TestDb.jpeg(60, 40)
    private val unreadable = "text".toByteArray()

    /** Holds the first read of a photo until the activity was recreated. */
    private fun recreateWhilePreparing(add: (before: () -> Unit) -> Unit) {
        val reading = CountDownLatch(1)
        val recreated = CountDownLatch(1)
        add { reading.countDown(); recreated.await() }
        compose.waitUntil(10_000) { reading.count == 0L }
        compose.activityRule.scenario.recreate()
        recreated.countDown()
        waitForTag("stagedPhoto")
        compose.onNodeWithTag("batchNotes").assertDoesNotExist()
    }

    @Test
    fun aFormSaysWhatFailedUntilTheNextPhoto() {
        openForm("PATTERNS")
        pick(unreadable)
        waitForTag("batchNotes")
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 photo could not be added")
        pick(good)
        waitForTag("stagedPhoto")
        compose.onNodeWithTag("batchNotes").assertDoesNotExist()
    }

    @Test
    fun aGalleryPhotoSurvivesRecreation() {
        openForm("FABRICS")
        recreateWhilePreparing { before -> pick(good, before = before) }
    }

    @Test
    fun aCameraPhotoSurvivesRecreation() {
        openForm("FABRICS")
        recreateWhilePreparing { before ->
            answer("Take photo") { intent ->
                val uri = IntentCompat.getParcelableExtra(intent, MediaStore.EXTRA_OUTPUT, Uri::class.java)!!
                val file = File(compose.activity.cacheDir, "camera/${uri.lastPathSegment}").apply { writeBytes(good) }
                shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(Uri.fromFile(file)) { before(); file.inputStream() }
                Intent()
            }
        }
        assertEquals(0, File(compose.activity.cacheDir, "camera").list().orEmpty().size)
    }

    @Test
    fun withoutACameraAppTheFormSaysSoAndKeepsWhatWasTyped() {
        openForm("PATTERNS")
        compose.onNodeWithTag("dialogText").performTextInput("Raglan")
        shadowOf(compose.activity.application).checkActivities(true) // an intent that no app takes throws, as on a phone
        compose.onNodeWithTag("addPhoto").performScrollTo().performClick()
        compose.onNodeWithText("Take photo").performClick()
        waitForTag("batchNotes")
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 photo could not be added")
        compose.onNodeWithTag("dialogText").assertTextContains("Raglan")
    }

    @Test
    fun aRecordIsSavedWithoutAPhotoThatCannotBeStored() {
        openForm("PATTERNS")
        compose.onNodeWithTag("dialogText").performTextInput("Raglan")
        pick(good)
        waitForTag("stagedPhoto")
        ShadowStorage.fsyncError = OsConstants.ENOSPC
        try {
            compose.onNodeWithTag("dialogSave").performClick()
            waitForText("1 photo could not be added\n$full")
        } finally {
            ShadowStorage.fsyncError = 0
        }
        val pattern = runBlocking { c.patterns.observeAll().first().single() }
        assertEquals("Raglan", pattern.name)
        assertEquals(0, runBlocking { c.photos.observe(PhotoOwner.PATTERN, pattern.id).first().size })
        assertEquals(0, File(compose.activity.cacheDir, "staged").list().orEmpty().size)
    }

    @Test
    fun aProjectsNewFabricIsSavedAndLinkedWithoutAPhotoThatCannotBeStored() {
        val project = runBlocking { c.projects.create("Skirt") }
        waitForText("Skirt")
        compose.onNodeWithText("Skirt").performClick()
        waitForTag("addFabric")
        compose.onNodeWithTag("addFabric").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Linen")
        compose.onNodeWithText("Create “Linen”").performClick()
        pick(good)
        waitForTag("stagedPhoto")
        ShadowStorage.fsyncError = OsConstants.ENOSPC
        try {
            compose.onNodeWithTag("dialogSave").performClick()
            waitForText("1 photo could not be added\n$full")
        } finally {
            ShadowStorage.fsyncError = 0
        }
        val fabric = runBlocking { c.fabrics.observeAll().first().single().fabric }
        assertEquals("Linen", fabric.name)
        assertEquals(listOf(project), runBlocking { c.fabrics.observeProjects(fabric.id).first().map { it.id } })
        assertEquals(0, runBlocking { c.photos.observe(PhotoOwner.FABRIC, fabric.id).first().size })
    }

    @Test
    fun thePhotoRowSaysHowManyFailed() {
        val project = runBlocking { c.projects.create("Skirt") }
        waitForText("Skirt")
        compose.onNodeWithText("Skirt").performClick()
        pick(good, unreadable, good, unreadable)
        waitForText("2 photos could not be added")
        assertEquals(2, runBlocking { c.photos.observe(PhotoOwner.PROJECT, project).first().size })
    }
}
