package at.mtr.sewfar.data.photos

import android.content.Context
import android.net.Uri
import android.util.Log
import at.mtr.sewfar.data.PhotoRepository
import at.mtr.sewfar.data.TimeSource
import at.mtr.sewfar.data.backup.isStorageFull
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.PhotoOwner
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.Serializable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What adding photos came to (SPEC 3.5), the same wherever photos are added: what became of the good ones ([ready], in the
 * order chosen), how many [failed], and whether the storage was full.
 */
data class PhotoResult<T>(val ready: List<T> = emptyList(), val failed: Int = 0, val storageFull: Boolean = false) : Serializable {
    operator fun plus(other: PhotoResult<T>) = PhotoResult(ready + other.ready, failed + other.failed, storageFull || other.storageFull)

    /** This result after [count] photos failed because of [e]. */
    fun failing(e: Throwable, count: Int = 1): PhotoResult<T> {
        Log.w("SewFar", "Photo not added", e)
        return copy(failed = failed + count, storageFull = storageFull || e.isStorageFull())
    }

    companion object {
        /** Runs [work] for each of [photos] in turn; one that throws is counted and the others go on. */
        inline fun <S, T> each(photos: List<S>, work: (S) -> T): PhotoResult<T> = photos.fold(PhotoResult()) { result, photo ->
            runCatching { work(photo) }.fold({ result + PhotoResult(listOf(it)) }, { result.failing(it) })
        }
    }
}

/**
 * A photo from the gallery or the camera that is still to be added. It can be saved with a form's state, and [id] keeps it
 * recognisable when the form is recreated. [temp]: the file is our own and goes once the photo is ready or has failed ([release]).
 * [several]: one of many, each for its own record.
 */
data class PickedPhoto(val uri: String, val temp: Boolean = false, val several: Boolean = false, val id: String = Ids.random()) : Serializable {
    fun release() {
        if (temp) Uri.parse(uri).path?.let { File(it).delete() }
    }

    companion object {
        /** A file of our own, deleted once it is added. */
        fun temp(file: File) = PickedPhoto(Uri.fromFile(file).toString(), temp = true)
    }
}

/** Takes in photos (SPEC 3.5): straight to a record that exists ([addTo]), or prepared for a form not saved yet ([prepare]). */
class PhotoIntake(private val context: Context, private val photos: PhotoRepository, private val time: TimeSource, private val edge: suspend () -> Int) {
    private val dir = File(context.cacheDir, "staged")

    /** Where the camera app puts a photo. */
    fun cameraFile() = File(File(context.cacheDir, "camera").apply { mkdirs() }, "${Ids.random()}.jpg")

    /** Stores [picked] as photos of a record; returns the photo IDs. Call it in the app scope: once begun, it isn't repeated. */
    suspend fun addTo(owner: PhotoOwner, ownerId: String, picked: List<PickedPhoto>): PhotoResult<String> =
        PhotoResult.each(picked) { photo ->
            try { photos.add(owner, ownerId, open(photo)) } finally { photo.release() }
        }

    /**
     * Processes a form's photo into the cache, where it waits until the record exists, and returns its path; throws if that fails.
     * One of [PickedPhoto.several] is processed as it will be stored, so saving 30 of them takes no second encoding. A single one is stored
     * by [addTo], which re-encodes once more (a small loss accepted for that). A failed or cancelled photo leaves no file, and calling
     * this again for the same photo is safe. Leftovers older than a day are removed.
     */
    suspend fun prepare(photo: PickedPhoto): String {
        val target = File(dir, "${photo.id}.jpg")
        // Finished after a form in the background had saved its state, which still has the photo waiting.
        if (target.exists()) return target.path
        val temp = File(dir, "${Ids.random()}.tmp")
        try {
            val maxEdge = if (photo.several) edge() else ImageProcessor.FineEdge
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                removeLeftovers()
                ImageProcessor.process(open(photo), temp, maxEdge)
            }
            // Only here, where a cancelled call no longer gets: the next one for this photo may be under way.
            if (!temp.renameTo(target)) throw IOException("Could not keep the prepared photo")
        } finally {
            temp.delete()
        }
        return target.path
    }

    private fun removeLeftovers() = listOf(dir, File(context.cacheDir, "camera")).flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.lastModified() < time.nowMillis() - 86_400_000L }.forEach { it.delete() }

    private fun open(photo: PickedPhoto): () -> InputStream =
        { requireNotNull(context.contentResolver.openInputStream(Uri.parse(photo.uri))) { "Cannot open ${photo.uri}" } }
}
