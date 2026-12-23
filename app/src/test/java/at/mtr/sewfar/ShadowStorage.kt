package at.mtr.sewfar

import android.system.ErrnoException
import android.system.OsConstants
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLinux

/**
 * For `syncToStorage`, in every test (robolectric.properties): Robolectric's own can't open a file only to read, open a folder or fail an fsync.
 */
@Implements(className = "libcore.io.Linux", isInAndroidSdk = false)
class ShadowStorage : ShadowLinux() {
    @Implementation
    override fun open(path: String, flags: Int, mode: Int): FileDescriptor {
        if (flags != OsConstants.O_RDONLY) return super.open(path, flags, mode)
        val file = File(path)
        if (!file.canRead()) throw ErrnoException("open", if (file.exists()) OsConstants.EACCES else OsConstants.ENOENT)
        return FileInputStream(if (file.isDirectory) "/dev/null" else path).fd
    }

    @Implementation
    fun fsync(@Suppress("UNUSED_PARAMETER") fd: FileDescriptor) {
        if (fsyncError != 0) throw ErrnoException("fsync", fsyncError)
    }

    companion object {
        /** The error code every fsync fails with; 0 = none. A test that sets it sets it back. */
        @Volatile var fsyncError = 0
    }
}
