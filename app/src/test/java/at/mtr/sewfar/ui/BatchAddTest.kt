package at.mtr.sewfar.ui

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.system.OsConstants
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.ShadowStorage
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import androidx.room.withTransaction
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 4.4: a batch from the "+" of the list to the stored records, and its Undo. Photos are told apart by their width. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en")
class BatchAddTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun stored(): List<FabricEntity> = runBlocking { c.fabrics.observeAll().first().map { it.fabric } }

    private fun widthsOf(fabric: FabricEntity): List<Int> = runBlocking { c.photos.observe(PhotoOwner.FABRIC, fabric.id).first() }.map {
        BitmapFactory.decodeFile(c.photoFiles.file(it.id).path).width
    }

    private fun staged() = File(compose.activity.cacheDir, "staged").list().orEmpty().toList()

    private suspend fun prepared(photo: ByteArray): String {
        val uri = Uri.parse("content://gallery/prepared")
        shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(uri) { photo.inputStream() }
        return c.photoIntake.prepare(PickedPhoto(uri.toString(), several = true))
    }

    private fun waitForTag(tag: String) = compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    /** Photos 60, 61, … pixels wide from the system's picker. */
    private fun pick(count: Int) {
        val uris = (0 until count).map { i ->
            Uri.parse("content://gallery/$i").also { shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(it) { TestDb.jpeg(60 + i, 40).inputStream() } }
        }
        waitForTag("addPhoto")
        compose.onNodeWithTag("addPhoto").performScrollTo().performClick()
        compose.onNodeWithText("From gallery").performClick()
        val clip = ClipData.newRawUri("", uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        compose.runOnUiThread {
            val started = shadowOf(compose.activity).nextStartedActivityForResult
            shadowOf(compose.activity).receiveResult(started.intent, Activity.RESULT_OK, Intent().apply { clipData = clip })
        }
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("batchRemove-${count - 1}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("dialogSave").assertIsEnabled()
    }

    @Test
    fun eightPhotosBecomeEightFabricsOnTopOfTheClearedListAndUndoRemovesThem() {
        val old = runBlocking { c.fabrics.create(NewFabric("Old linen", colour = FabricColour.RED.name)) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitForTag("filter-colour")
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-RED").performClick()
        compose.onNodeWithTag("librarySearch").performClick()
        compose.onNodeWithTag("search").performTextInput("linen")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("fabricTypeField").performClick()
        compose.onNodeWithTag("fabricTypeItem-JERSEY").performScrollTo().performClick()
        pick(8)
        for (i in 0 until 8 step 2) compose.onNodeWithTag("batchAmount-$i").performScrollTo().performTextInput("${i + 1}")
        // Two quick taps, the second before the form has gone.
        val save = compose.onNodeWithTag("dialogSave").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { save(); save() }

        compose.waitUntil(10_000) { compose.onAllNodes(hasText("8 fabrics added")).fetchSemanticsNodes().isNotEmpty() }
        val added = stored()
        assertEquals(9, added.size)
        assertEquals("the first photo on top", (60..67).map(::listOf), added.dropLast(1).map(::widthsOf))
        assertEquals(listOf(100, null, 300, null, 500, null, 700, null), added.dropLast(1).map { it.amountCm })
        assertTrue(added.dropLast(1).all { it.type == FabricType.JERSEY && it.name.isEmpty() && it.notionKind == null })
        assertEquals(emptyList<String>(), staged())
        // Search and filter are gone, and the first photo's fabric is in sight.
        waitForTag("fabric-${added.first().id}")
        compose.onNodeWithTag("search").assertDoesNotExist()
        compose.onNodeWithTag("filter-colour").assertIsNotSelected()

        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { stored().map { it.id } == listOf(old) }
    }

    @Test
    fun aNotionBatchIsStoredWithItsKind() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("NOTIONS")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("notionKindField").performClick()
        compose.onNodeWithTag("notionKindItem-BUTTONS").performScrollTo().performClick()
        pick(2)
        compose.onNodeWithTag("batchAmount-1").performScrollTo().performTextInput("8")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("2 notions added")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(NotionKind.BUTTONS to null, NotionKind.BUTTONS to 8), stored().map { it.notionKind to it.amountCm })
    }

    /** SPEC 4.4: rotating while the batch is stored loses neither Undo nor the count of failed photos. */
    @Test
    fun rotatingWhileSavingStillShowsUndoAndTheFailedPhotos() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        compose.onNodeWithTag("add").performClick()
        pick(3)
        File(compose.activity.cacheDir, "staged").listFiles()!!.first().delete()
        // A transaction of our own makes the batch wait for its rows.
        val done = CompletableDeferred<Unit>()
        val holding = CountDownLatch(1)
        val container = c
        container.appScope.launch { container.database.withTransaction { holding.countDown(); done.await() } }
        holding.await()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        done.complete(Unit)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("2 fabrics added\n1 photo could not be added")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, stored().size)
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { stored().isEmpty() }
    }

    /** Prepared long before Save: the purge must not take it for a leftover while its row is on the way. */
    @Test
    fun aStoredPhotoIsMovedAndSafeFromThePurge() = runBlocking {
        val staged = File(prepared(TestDb.jpeg(60, 40)))
        staged.setLastModified(System.currentTimeMillis() - 10 * 60_000)
        val id = c.photos.storeProcessed(staged)
        assertTrue(!staged.exists())
        c.photos.purgeFiles()
        assertTrue(c.photoFiles.file(id).exists())
    }

    /** A photo that can't be stored leaves no record behind. */
    @Test
    fun aFailedPhotoLeavesNoRecord() = runBlocking {
        val good = prepared(TestDb.jpeg(60, 40))
        val batch = listOf(NewFabric(amountCm = 100) to "/gone.jpg", NewFabric(amountCm = 200, notionKind = NotionKind.ELASTIC) to good)
        val added = c.createFabrics(batch)
        assertEquals(1 to false, added.failed to added.storageFull)
        assertEquals(listOf(200), stored().map { it.amountCm })
        assertEquals(added.ready, stored().map { it.id })
        assertEquals(listOf(60), widthsOf(stored().single()))
    }

    @Test
    fun aFullStorageIsToldApart() = runBlocking {
        val photo = prepared(TestDb.jpeg(60, 40))
        ShadowStorage.fsyncError = OsConstants.ENOSPC
        val added = try { c.createFabrics(listOf(NewFabric() to photo)) } finally { ShadowStorage.fsyncError = 0 }
        assertEquals(1 to true, added.failed to added.storageFull)
        assertEquals(emptyList<FabricEntity>(), stored())
    }

    /** A photo that can't be read leaves no file in the cache. */
    @Test
    fun aFailedPreparationLeavesNoFile() = runBlocking {
        assertTrue(runCatching { prepared("text".toByteArray()) }.isFailure)
        assertEquals(emptyList<String>(), staged())
    }
}
