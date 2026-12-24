package at.mtr.sewfar.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun shareDir(context: Context) = File(context.cacheDir, "exports")

/** Deletes shared files older than a day; on start, too, as a shared backup is a second copy of all photos (SPEC 8.2). */
fun removeOldShares(context: Context) =
    shareDir(context).listFiles().orEmpty().filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }.forEach { it.delete() }

/**
 * Writes [name] into the cache's share folder and opens the share sheet for it (backups SPEC 8.2, photos SPEC 3.5).
 * Older shares are removed after a day; a share still being read by another app stays intact.
 */
suspend fun shareFile(context: Context, name: String, mimeType: String, write: suspend (OutputStream) -> Unit) {
    val file = withContext(Dispatchers.IO) {
        removeOldShares(context)
        File(shareDir(context).apply { mkdirs() }, name).also { f ->
            try {
                f.outputStream().use { write(it) }
            } catch (e: Throwable) {
                f.delete() // e.g. storage full: the partial file would keep it full
                throw e
            }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera", file)
    val send = Intent(Intent.ACTION_SEND).setType(mimeType).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(null, uri) } // lets the share sheet show a preview
    withContext(Dispatchers.Main) { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
