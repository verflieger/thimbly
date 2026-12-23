package at.mtr.sewfar.data

import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.undoPhotoEdit
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoRepositoryTest {
    private lateinit var t: TestDb
    private val image = TestDb.jpeg(120, 80)

    @Before fun setUp() = runTest {
        t = TestDb()
        // Real time: orphan cleanup compares against file modification times.
        t.time.now = System.currentTimeMillis()
    }

    @After fun tearDown() = t.close()

    /** The file dated by the test clock, however long the test took to get here. */
    private suspend fun addPhoto(projectId: String) = t.photos.add(PhotoOwner.PROJECT, projectId) { image.inputStream() }
        .also { t.photoFiles.file(it).setLastModified(t.time.now) }

    private suspend fun photosOf(owner: PhotoOwner, id: String) = t.photos.observe(owner, id).first()

    /** The cover by [coverOf], checked against the SQL of "Used in" (SPEC 4.1), which must pick the same photo. */
    private suspend fun cover(projectId: String): String? {
        val expected = coverOf(photosOf(PhotoOwner.PROJECT, projectId), t.projects.get(projectId)!!.coverPhotoId)
        val pattern = t.patterns.create("Probe")
        t.projects.addPattern(projectId, pattern)
        assertEquals("Used in shows the same cover", expected, t.patterns.observeProjects(pattern).first().single().coverPhotoId)
        return expected
    }

    @Test
    fun finePhotosSettingReachesTheStoredFile() = runTest {
        val fine = PhotoRepository(t.db, t.deleter, t.photoFiles, t.time, t.projects) { at.mtr.sewfar.data.photos.ImageProcessor.FineEdge }
        val id = fine.add(PhotoOwner.PROJECT, t.projects.create("Coat")) { TestDb.jpeg(5000, 2500).inputStream() }
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(t.photoFiles.file(id).path, bounds)
        assertEquals(4096, bounds.outWidth)
    }

    @Test
    fun projectPhotosAreStoredInOrderAndTouchProject() = runTest {
        val projectId = t.projects.create("Dress")
        val before = t.projects.get(projectId)!!.lastActivityAt
        t.time.advance()

        val a = addPhoto(projectId)
        val b = addPhoto(projectId)

        assertEquals(listOf(b, a), photosOf(PhotoOwner.PROJECT, projectId).map { it.id })
        assertTrue(t.photoFiles.file(a).exists())
        assertTrue(t.projects.get(projectId)!!.lastActivityAt > before)
    }

    /** SPEC 3.5: a caption is trimmed, can be emptied again and counts as activity on the project. */
    @Test
    fun captionIsStoredAndTouchesTheProject() = runTest {
        val projectId = t.projects.create("Skirt")
        val photo = addPhoto(projectId)
        val before = t.projects.observe(projectId).first()!!.lastActivityAt
        t.time.advance(1_000)
        t.photos.setCaption(photo, " First fitting ")
        assertEquals("First fitting", photosOf(PhotoOwner.PROJECT, projectId).single().caption)
        assertTrue(t.projects.observe(projectId).first()!!.lastActivityAt > before)
        t.photos.setCaption(photo, "")
        assertEquals("", photosOf(PhotoOwner.PROJECT, projectId).single().caption)
    }

    @Test
    fun coverIsNewestPhotoUntilPinned() = runTest {
        val projectId = t.projects.create("Dress")
        val first = addPhoto(projectId)
        assertEquals(first, cover(projectId))
        val newest = addPhoto(projectId)
        assertEquals(newest, cover(projectId))

        val before = t.projects.get(projectId)!!.lastActivityAt
        t.time.now += 1_000
        t.photos.setCover(PhotoOwner.PROJECT, projectId, first)
        assertEquals(first, cover(projectId))
        assertTrue("pinning counts as activity", t.projects.get(projectId)!!.lastActivityAt > before)

        t.photos.delete(first)
        assertEquals("pinned photo deleted: automatic again", newest, cover(projectId))
    }

    @Test
    fun patternCoverIsOldestPhotoUntilPinned() = runTest {
        val raglan = t.patterns.create("Raglan")
        val dress = t.patterns.create("Dress")
        val add = { id: String -> suspend { t.photos.add(PhotoOwner.PATTERN, id) { image.inputStream() } } }
        val envelope = add(raglan)()
        val finished = add(raglan)()
        val dressPhoto = add(dress)()
        val noPhoto = t.patterns.create("Skirt")
        val covers = suspend { patternCovers(t.patterns.observeAll().first(), t.photos.observeAllOfType(PhotoOwner.PATTERN).first()) }
        assertEquals(mapOf(raglan to envelope, dress to dressPhoto), covers())
        assertEquals(null, covers()[noPhoto])

        t.photos.setCover(PhotoOwner.PATTERN, raglan, finished)
        assertEquals(finished, covers()[raglan])

        t.photos.delete(finished)
        assertEquals("pinned photo deleted: oldest again", envelope, covers()[raglan])
    }

    @Test
    fun patternGalleryShowsLivePhotosOfLinkedProjectsNewestFirst() = runTest {
        val pattern = t.patterns.create("Raglan")
        val dress = t.projects.create("Dress")
        val shirt = t.projects.create("Shirt")
        val unlinked = t.projects.create("Coat")
        t.projects.addPattern(dress, pattern)
        t.projects.addPattern(shirt, pattern)
        val dressPhoto = addPhoto(dress)
        t.time.advance()
        val shirtPhoto = addPhoto(shirt)
        t.time.advance()
        val deletedPhoto = addPhoto(shirt)
        t.photos.delete(deletedPhoto)
        addPhoto(unlinked)
        t.photos.add(PhotoOwner.PATTERN, pattern) { image.inputStream() } // the pattern's own photo is not a project photo

        val gallery = { runBlocking { t.patterns.observeProjectPhotos(pattern).first() } }
        assertEquals(listOf(shirtPhoto to "Shirt", dressPhoto to "Dress"), gallery().map { it.photoId to it.projectName })

        t.projects.delete(shirt)
        assertEquals(listOf(dressPhoto), gallery().map { it.photoId })
    }

    @Test
    fun filesOfDeletedPhotosGoOnlyAfterUndoWindow() = runTest {
        val projectId = t.projects.create("Dress")
        val photo = addPhoto(projectId)
        val token = t.photos.delete(photo)!!

        t.purge()
        assertTrue("still inside the Undo window", t.photoFiles.file(photo).exists())
        t.deleter.undo(token)
        assertEquals(listOf(photo), photosOf(PhotoOwner.PROJECT, projectId).map { it.id })

        t.photos.delete(photo)
        t.time.advance(SoftDeleter.UndoWindowMillis + 1_000)
        t.purge()
        assertFalse(t.photoFiles.file(photo).exists())
    }

    @Test
    fun cascadeDeletedPhotoFilesArePurgedToo() = runTest {
        val projectId = t.projects.create("Dress")
        val photo = addPhoto(projectId)
        t.projects.delete(projectId)

        t.time.advance(SoftDeleter.UndoWindowMillis + 1_000)
        t.purge()

        assertFalse(t.photoFiles.file(photo).exists())
    }

    @Test
    fun oldOrphanFilesArePurgedFreshOnesKept() = runTest {
        t.photoFiles.write("orphan-old") { image.inputStream() }
        t.photoFiles.file("orphan-old").setLastModified(t.time.now - SoftDeleter.UndoWindowMillis - 10_000)
        t.photoFiles.write("orphan-fresh") { image.inputStream() }

        t.purge()

        assertFalse(t.photoFiles.file("orphan-old").exists())
        assertTrue("may belong to an import in progress", t.photoFiles.file("orphan-fresh").exists())
    }

    @Test
    fun failedImportStoresNothing() = runTest {
        val projectId = t.projects.create("Dress")
        val result = runCatching { t.photos.add(PhotoOwner.PROJECT, projectId) { "nope".byteInputStream() } }

        assertTrue(result.isFailure)
        assertEquals(0, photosOf(PhotoOwner.PROJECT, projectId).size)
        assertEquals(emptyMap<String, Long>(), t.photoFiles.stored())
    }

    /** SPEC 3.5: an edit turns and crops into a new photo in the original's place; Undo brings the original back. */
    @Test
    fun editReplacesThePhotoAndUndoRestoresIt() = runTest {
        val projectId = t.projects.create("Blouse")
        // Left half red, right half blue.
        val bitmap = android.graphics.Bitmap.createBitmap(120, 80, android.graphics.Bitmap.Config.ARGB_8888).apply {
            android.graphics.Canvas(this).apply {
                drawColor(android.graphics.Color.BLUE)
                drawRect(0f, 0f, 60f, 80f, android.graphics.Paint().apply { color = android.graphics.Color.RED })
            }
        }
        val bytes = java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        val older = addPhoto(projectId)
        val photo = t.photos.add(PhotoOwner.PROJECT, projectId) { bytes.inputStream() }
        val newer = addPhoto(projectId)
        t.photos.setCaption(photo, "Cut out")
        t.photos.setCover(PhotoOwner.PROJECT, projectId, photo)
        val original = photosOf(PhotoOwner.PROJECT, projectId).single { it.id == photo }

        // A quarter turn clockwise puts the red left half on top; keep the top half.
        val edited = t.photos.edit(photo, at.mtr.sewfar.data.photos.PhotoEdit(1, 0f, 0f, 1f, 0.5f))!!

        val photos = photosOf(PhotoOwner.PROJECT, projectId)
        assertEquals("same position", listOf(newer, edited.editedId, older), photos.map { it.id })
        val copy = photos[1]
        assertEquals(original.copy(id = copy.id, updatedAt = copy.updatedAt), copy)
        assertEquals("pin follows", edited.editedId, t.projects.get(projectId)!!.coverPhotoId)
        val stored = android.graphics.BitmapFactory.decodeFile(t.photoFiles.file(edited.editedId).path)
        assertEquals(80 to 60, stored.width to stored.height)
        val pixel = stored.getPixel(40, 30)
        assertTrue("red", android.graphics.Color.red(pixel) > 200 && android.graphics.Color.blue(pixel) < 60)

        undoPhotoEdit(t.db, t.deleter, t.photos, edited)
        assertEquals(listOf(newer, photo, older), photosOf(PhotoOwner.PROJECT, projectId).map { it.id })
        assertEquals("pin back", photo, t.projects.get(projectId)!!.coverPhotoId)
    }

    /** SPEC 3.5: a failed edit (here: an unreadable file) keeps the original and stores nothing new. */
    @Test
    fun failedEditKeepsTheOriginal() = runTest {
        val projectId = t.projects.create("Vest")
        val photo = addPhoto(projectId)
        t.photoFiles.file(photo).writeText("not a JPEG")
        assertTrue(runCatching { t.photos.edit(photo, at.mtr.sewfar.data.photos.PhotoEdit.None.turned()) }.isFailure)
        assertEquals(listOf(photo), photosOf(PhotoOwner.PROJECT, projectId).map { it.id })
        assertEquals(setOf(photo), t.photoFiles.stored().keys)
    }
}
