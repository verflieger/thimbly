package at.mtr.sewfar.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import at.mtr.sewfar.data.syncToStorage
import java.io.File

private const val Damaged = ".damaged-"

/** Room's usual database, except that a damaged one is renamed instead of deleted (SPEC 7). */
internal val KeepDamaged = keepDamaged {}

/** [KeepDamaged] that runs [beforeUpdate] with the old version before a migration. */
internal fun keepDamaged(beforeUpdate: (from: Int) -> Unit) = SupportSQLiteOpenHelper.Factory { config ->
    val room = config.callback
    val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
        override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
        override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
            beforeUpdate(oldVersion)
            room.onUpgrade(db, oldVersion, newVersion)
        }
        override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
        override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)

        override fun onCorruption(db: SupportSQLiteDatabase) {
            if (db.isOpen) runCatching { db.close() } // not if the damage was found while opening: Android still uses the object
            val file = config.context.getDatabasePath(config.name)
            val kept = "${file.path}$Damaged${System.currentTimeMillis()}" // a new name each time, so nothing is overwritten
            // The database last: a kill in between must not leave its -wal beside a new database, which would delete it.
            listOf("-wal", "-shm", "-journal", "").all { File(file.path + it).run { !exists() || renameTo(File(kept + it)) } }
            runCatching { file.parentFile?.syncToStorage() }
        }
    }
    FrameworkSQLiteOpenHelperFactory().create(
        Configuration(config.context, config.name, callback, config.useNoBackupDirectory, config.allowDataLossOnRecovery),
    )
}

/** The files of damaged databases, kept until a restore (SPEC 7). Opens the database first, as that may find the damage. */
fun SewFarDatabase.damagedFiles(): List<File> {
    val file = File(openHelper.writableDatabase.path.orEmpty())
    return file.parentFile?.listFiles { f -> f.name.startsWith(file.name + Damaged) }.orEmpty().toList()
}

/** When the database was last found damaged; null once a backup is restored. */
fun SewFarDatabase.damagedAt(): Long? = damagedFiles().maxOfOrNull { it.name.substringAfter(Damaged).substringBefore('-').toLong() }

/** The database was damaged and nothing has been restored or entered since. */
fun SewFarDatabase.isLost(): Boolean = damagedFiles().isNotEmpty() &&
    SoftDeleter.AllTables.none { table -> openHelper.readableDatabase.query("SELECT 1 FROM $table LIMIT 1").use { it.moveToFirst() } }
