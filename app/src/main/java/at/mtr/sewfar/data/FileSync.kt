package at.mtr.sewfar.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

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

/**
 * Forces what was written so far to storage, if this is a file: in a shared folder (Downloads), Android accepts writes
 * a full storage has no room for and reports that only here, else the file is silently cut off (SPEC 8.2).
 */
fun OutputStream.syncToStorage() {
    if (this !is FileOutputStream) return
    try {
        Os.fsync(fd)
    } catch (e: ErrnoException) {
        // EINVAL: a pipe, e.g. to a cloud app, can't be forced.
        if (e.errno != OsConstants.EINVAL) throw IOException("Could not force the file to storage", e)
    }
}
