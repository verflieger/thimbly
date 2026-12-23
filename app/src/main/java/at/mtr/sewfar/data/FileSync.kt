package at.mtr.sewfar.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException

/**
 * Forces a file's data, or a directory's entries (new files, renames), to storage. Without it, a crash or power loss
 * seconds after a write can leave the file empty or missing while the database row naming it survives (SPEC 3.5, 8.2).
 * Uses [Os], as `FileChannel.force` reports a full storage only as text, without the error code.
 */
fun File.syncToStorage() {
    try {
        val fd = Os.open(path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(fd)
        } finally {
            Os.close(fd)
        }
    } catch (e: ErrnoException) {
        throw IOException("Could not force $name to storage", e)
    }
}
