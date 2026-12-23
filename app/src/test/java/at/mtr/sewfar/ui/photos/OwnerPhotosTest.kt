package at.mtr.sewfar.ui.photos

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.photos.PhotoEdit
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5, 4.4: an owner's cover is the pinned photo, else the newest (project) or the oldest (pattern, fabric). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnerPhotosTest {
    private val c = ApplicationProvider.getApplicationContext<SewFarApp>().container

    private fun coverOf(owner: PhotoOwner, id: String, expected: String) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            withTimeout(5_000) { OwnerPhotos(c, owner, id, scope).coverId.first { it == expected } }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun coverFollowsEachOwnersRuleAndThePin() = runBlocking {
        val add = { owner: PhotoOwner, id: String -> suspend { c.photos.add(owner, id) { TestDb.jpeg(60, 40).inputStream() } } }
        for ((owner, id) in listOf(
            PhotoOwner.PROJECT to c.projects.create("Skirt"),
            PhotoOwner.PATTERN to c.patterns.create("Raglan"),
            PhotoOwner.FABRIC to c.fabrics.create(at.mtr.sewfar.data.NewFabric(name = "Jersey")),
        )) {
            val first = add(owner, id)()
            val second = add(owner, id)()
            coverOf(owner, id, if (owner == PhotoOwner.PROJECT) second else first)
            val other = if (owner == PhotoOwner.PROJECT) first else second
            c.photos.setCover(owner, id, other)
            coverOf(owner, id, other)
            assertEquals(other, c.photos.observePinned(owner, id).first())
        }
    }

    /** SPEC 3.5: the deletion wins over an edit still being stored, leaves no file of it, and its Undo brings the original back. */
    @Test
    fun aPhotoDeletedWhileItsEditIsStoredStaysDeleted() = runBlocking {
        val project = c.projects.create("Skirt")
        val photo = c.photos.add(PhotoOwner.PROJECT, project) { TestDb.jpeg(60, 40).inputStream() }
        val holding = CompletableDeferred<Unit>()
        // Deleted in a transaction that the edit has to wait for, once its file is written.
        val deleting = async(Dispatchers.IO) {
            c.database.withTransaction {
                holding.complete(Unit)
                withTimeout(5_000) { while (c.photoFiles.stored().size < 2) delay(10) }
                c.photos.delete(photo)!!
            }
        }
        holding.await()
        val edited = c.photos.edit(photo, PhotoEdit.None.turned())
        val token = deleting.await()
        assertNull(edited)
        assertEquals(emptyList<String>(), c.photos.observe(PhotoOwner.PROJECT, project).first().map { it.id })
        assertEquals(setOf(photo), c.photoFiles.stored().keys)
        c.undo(token)
        assertEquals(listOf(photo), c.photos.observe(PhotoOwner.PROJECT, project).first().map { it.id })
        assertEquals(60, BitmapFactory.decodeFile(c.photoFiles.file(photo).path).width)
    }
}
