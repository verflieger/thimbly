package at.mtr.sewfar.ui.photos

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.ShadowStorage
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.photos.PhotoResult
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.domain.PhotoOwner
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5: adding photos, through the interface of PhotoIntake and [FormPhotos]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoIntakeTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<SewFarApp>()
    private val c = app.container
    private lateinit var form: FormPhotos

    private fun gallery(name: String, open: () -> InputStream) = PickedPhoto("content://gallery/$name").also {
        shadowOf((app as Context).contentResolver).registerInputStreamSupplier(Uri.parse(it.uri), open)
    }

    private fun good(name: String) = gallery(name) { TestDb.jpeg(60, 40).inputStream() }
    private fun unreadable(name: String) = gallery(name) { "text".byteInputStream() }
    private fun camera() = c.photoIntake.cameraFile().apply { writeBytes(TestDb.jpeg(60, 40)) }

    /** What is left in the cache. */
    private fun files() = listOf("staged", "camera").flatMap { File(app.cacheDir, it).list().orEmpty().toList() }

    private fun showForm(prepare: suspend (PickedPhoto) -> String = c.photoIntake::prepare) =
        StateRestorationTester(compose).apply { setContent { form = rememberFormPhotos(prepare) } }

    private fun add(photos: List<PickedPhoto>) {
        compose.runOnIdle { form.add(photos) }
        compose.waitForIdle() // starts preparing
    }

    private fun waitUntilPrepared() = compose.waitUntil(10_000) { !form.preparing }

    @Test
    fun aRecordKeepsTheGoodPhotosInOrderAndCountsTheOthers() = runBlocking {
        val fabric = c.fabrics.create(NewFabric("Linen"))
        val result = c.photoIntake.addTo(PhotoOwner.FABRIC, fabric, listOf(good("1"), unreadable("2"), PickedPhoto.temp(camera()), unreadable("4")))
        assertEquals(2 to false, result.failed to result.storageFull)
        assertEquals(result.ready, c.photos.observe(PhotoOwner.FABRIC, fabric).first().sortedBy { it.sortOrder }.map { it.id })
        assertEquals(2, result.ready.size)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aFullStorageIsRecognised() = runBlocking {
        val fabric = c.fabrics.create(NewFabric("Linen"))
        ShadowStorage.fsyncError = OsConstants.ENOSPC
        val result = try { c.photoIntake.addTo(PhotoOwner.FABRIC, fabric, listOf(good("1"))) } finally { ShadowStorage.fsyncError = 0 }
        assertEquals(PhotoResult<String>(failed = 1, storageFull = true), result)
    }

    @Test
    fun aFormKeepsTheGoodPhotosInOrderUntilTheNextOnes() {
        showForm()
        val picked = listOf(good("1"), unreadable("2"), good("3"), gallery("4") { throw IOException(ErrnoException("write", OsConstants.ENOSPC)) })
        add(picked)
        waitUntilPrepared()
        assertEquals(picked.filterIndexed { i, _ -> i % 2 == 0 }.map { it.id }, form.result.ready.map { File(it).nameWithoutExtension })
        assertEquals(2 to true, form.result.failed to form.result.storageFull)
        add(listOf(good("5")))
        waitUntilPrepared()
        assertEquals(1, files().size)
        assertEquals(0 to false, form.result.failed to form.result.storageFull)
        compose.runOnIdle { form.clear() }
        assertEquals(emptyList<String>(), files())
    }

    /** The camera's file stays until the photo is ready, however often the form is recreated meanwhile. */
    @Test
    fun aRecreatedFormPreparesAgain() {
        var gate = CompletableDeferred<Unit>()
        val restoration = showForm { photo -> gate.await(); c.photoIntake.prepare(photo) }
        val taken = camera()
        add(listOf(PickedPhoto.temp(taken)))
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertTrue(form.preparing && taken.exists())
        gate.complete(Unit)
        waitUntilPrepared()
        assertEquals(1 to 0, form.result.ready.size to form.result.failed)
        assertFalse(taken.exists())
        assertEquals(1, files().size)
    }

    /** After process death: what can't be read any more, prepared or not, counts as failed and blocks nothing. */
    @Test
    fun aLostPhotoCountsAsFailed() {
        val gate = CompletableDeferred<Unit>()
        val restoration = showForm { photo -> if (photo.temp) gate.await(); c.photoIntake.prepare(photo) }
        val taken = camera()
        add(listOf(good("1"), PickedPhoto.temp(taken)))
        compose.waitUntil(10_000) { form.result.ready.size == 1 }
        File(form.result.ready.single()).delete()
        taken.delete()
        gate.complete(Unit)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        waitUntilPrepared()
        assertEquals(PhotoResult<String>(failed = 2), form.result)
    }

    /** Closing or replacing while a photo is prepared leaves neither its file nor its result. */
    @Test
    fun aReplacedPhotoLeavesNothing() {
        val gate = CompletableDeferred<Unit>()
        showForm { photo -> c.photoIntake.prepare(photo).also { if (photo.temp) gate.await() } }
        add(listOf(PickedPhoto.temp(camera())))
        compose.waitUntil(10_000) { File(app.cacheDir, "staged").list().orEmpty().any { it.endsWith(".jpg") } }
        val next = good("2")
        add(listOf(next))
        gate.complete(Unit)
        waitUntilPrepared()
        assertEquals(listOf("${next.id}.jpg"), files())
        assertEquals(next.id, File(form.result.ready.single()).nameWithoutExtension)
    }

    /** SPEC 3.5: a form's photo is prepared in its final size (2048 px without "Fine photos") and moved into place as it is. */
    @Test
    fun aFormsPhotoIsProcessedOnlyOnce() = runBlocking {
        val path = c.photoIntake.prepare(gallery("large") { TestDb.jpeg(3000, 100).inputStream() })
        assertEquals(2048, BitmapFactory.decodeFile(path).width)
        val prepared = File(path).readBytes()
        val fabric = c.createFabric(NewFabric("Linen"), path)
        val stored = c.photos.observe(PhotoOwner.FABRIC, fabric).first().single()
        assertArrayEquals(prepared, c.photoFiles.file(stored.id).readBytes())
        assertEquals(emptyList<String>(), files())
    }

    /** Preparing the same photo again returns the finished file; a cancelled or failed call leaves none. */
    @Test
    fun preparingIsRepeatableAndCleansUp() = runBlocking {
        val photo = PickedPhoto.temp(camera())
        val path = c.photoIntake.prepare(photo)
        photo.release()
        assertEquals(path, c.photoIntake.prepare(photo))
        File(path).delete()
        assertTrue(runCatching { c.photoIntake.prepare(unreadable("1")) }.isFailure)

        val reading = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val slow = gallery("2") { reading.countDown(); goOn.await(); ByteArrayInputStream(TestDb.jpeg(60, 40)) }
        val job = async(Dispatchers.Default) { c.photoIntake.prepare(slow) }
        reading.await()
        job.cancel()
        goOn.countDown()
        job.cancelAndJoin()
        assertEquals(emptyList<String>(), files())
    }
}
