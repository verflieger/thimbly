package at.mtr.sewfar.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.data.backup.AutoBackup
import at.mtr.sewfar.data.backup.BackupFolder
import at.mtr.sewfar.data.backup.BackupRepository
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.damagedAt
import at.mtr.sewfar.data.db.damagedFiles
import at.mtr.sewfar.data.db.isLost
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.PhotoOwner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDateTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC 7: a damaged database is kept under another name; everything else opens as before. A plain Application, as the app opens `sewfar2.db` too. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DamagedDatabaseTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), SewFarDatabase::class.java)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val appFile = context.getDatabasePath("sewfar2.db")
    private val file = context.getDatabasePath("test.db")
    private val base = File(context.cacheDir, "damaged-test").apply { mkdirs() }
    private val photoFiles get() = t.photoFiles
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(base, "settings.preferences_pb") })
    private val image = TestDb.jpeg(40, 30)
    private var t = TestDb(file.name)
    private var backup = repository()

    private fun repository() = BackupRepository(t.db, t.photoFiles, t.photoFiles.dir.parentFile!!, File(base, "cache").apply { mkdirs() }, t.time, "test", settings)

    @After fun tearDown() { scope.cancel(); t.close(); base.deleteRecursively() }

    /** A new process with the same files, after [damage] while the app was closed. */
    private fun restart(damage: () -> Unit = {}) {
        val photos = photoFiles.dir.parentFile!!.apply { mkdirs() }
        val kept = File(base, "kept").apply { deleteRecursively() }
        photos.copyRecursively(kept)
        t.close()
        damage()
        t = TestDb(file.name)
        kept.walk().filter { it.isFile }.forEach { it.copyTo(File(photoFiles.dir.parentFile!!, it.relativeTo(kept).path)).setLastModified(1) }
        backup = repository()
    }

    private val randomBytes = { file.writeBytes(Random(1).nextBytes(50_000)) }

    /** The pages of table `photo` and its index become noise: the file opens, and the damage shows only when the table is read. */
    private fun damageInTheMiddle(): () -> Unit {
        val pages = t.db.openHelper.readableDatabase.query("SELECT rootpage FROM sqlite_master WHERE tbl_name = 'photo'")
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        return { RandomAccessFile(file, "rw").use { f -> pages.forEach { f.seek((it - 1) * 4096); f.write(Random(2).nextBytes(4096)) } } }
    }

    private suspend fun projectWithPhoto(): Pair<String, String> {
        val project = t.projects.create("Shirt")
        return project to t.photos.add(PhotoOwner.PROJECT, project) { image.inputStream() }
    }

    private suspend fun zip() = ByteArrayOutputStream().also { backup.export(it) }.toByteArray()
    private suspend fun restore(zip: ByteArray) = backup.import(backup.prepareImport(zip.inputStream()))
    private fun names() = file.parentFile!!.list().orEmpty().filter { it.startsWith("test.db") }.toSet()

    @Test
    fun aHealthyDatabaseKeepsItsNameAndData() = runTest {
        repeat(3) {
            val db = SewFarDatabase.create(context)
            db.openHelper.writableDatabase.execSQL("INSERT INTO person (id, name, notes, createdAt, updatedAt) VALUES ('p$it', 'Josi', '', 1, 1)")
            db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM person").use { c -> c.moveToFirst(); assertEquals(it + 1, c.getInt(0)) }
            assertEquals(appFile.path, db.openHelper.writableDatabase.path)
            assertEquals(emptyList<File>(), db.damagedFiles())
            assertFalse(db.isLost())
            db.close()
        }
    }

    @Test
    fun anOldDatabaseMigrates() = runTest {
        helper.createDatabase(appFile.name, 1).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('p1', 'Raglan', 'Studio', 'M', 1, 2)")
        }
        val db = SewFarDatabase.create(context)
        assertEquals("Raglan", db.patternDao().get("p1")?.name)
        assertEquals(SewFarDatabase.VERSION, db.openHelper.writableDatabase.version)
        assertEquals(emptyList<File>(), db.damagedFiles())
        db.close()
    }

    /** SPEC 9: the update that brought the units keeps an app with data on metric, whatever the phone's region; once, and not a new one. */
    @Test
    fun onlyAnUpdateFromBeforeTheUnitsKeepsMetric() = runTest {
        val container = AppContainer(context)
        val units = container.settings.units
        try {
            container.settings.setUnits(null)
            container.database.openHelper.writableDatabase // a new installation
            assertNull(units.first())
            container.database.close()
            context.deleteDatabase(appFile.name)

            helper.createDatabase(appFile.name, 10).close()
            AppContainer(context).database.run { openHelper.writableDatabase; close() }
            assertEquals(LengthUnits.METRIC, units.first())

            container.settings.setUnits(LengthUnits.INCHES) // the choice stays on every later start
            AppContainer(context).database.run { openHelper.writableDatabase; close() }
            assertEquals(LengthUnits.INCHES, units.first())
        } finally {
            container.settings.setUnits(null)
        }
    }

    /** Not damage: the error goes on as before, and the file stays as it is. */
    @Test
    fun aDatabaseOfANewerAppIsNoDamage() = runTest {
        SewFarDatabase.create(context).run { openHelper.writableDatabase.version = 99; close() }
        val db = SewFarDatabase.create(context)
        assertTrue(runCatching { db.openHelper.writableDatabase }.exceptionOrNull() is IllegalStateException)
        db.close()
        assertEquals(listOf(appFile.name), appFile.parentFile!!.list().orEmpty().filter { it.startsWith(appFile.name) && !it.endsWith("-wal") && !it.endsWith("-shm") })
    }

    @Test
    fun randomBytesAreKept() = runTest {
        val (_, photo) = projectWithPhoto()
        restart(randomBytes)
        val bytes = file.readBytes()

        assertTrue(t.db.isLost())
        t.purge()

        assertArrayEquals(bytes, File("$file.damaged-${t.db.damagedAt()}").readBytes())
        assertTrue(photoFiles.file(photo).exists())
        t.projects.create("New") // the new database works
        assertFalse("the user has gone on", t.db.isLost())
        restart()
        t.purge()
        assertEquals(1, t.count("project"))
        assertTrue(photoFiles.file(photo).exists())
    }

    @Test
    fun damageInTheMiddleIsKeptToo() = runTest {
        val (_, photo) = projectWithPhoto()
        restart(damageInTheMiddle())
        assertEquals("it opens", 1, t.count("project"))
        assertTrue("found while reading", runCatching { t.photos.purgeFiles() }.exceptionOrNull() is SQLiteDatabaseCorruptException)
        assertEquals("already kept", 1, t.db.damagedFiles().count { it.name.matches(Regex(""".*\.damaged-\d+""")) })
        assertTrue(photoFiles.file(photo).exists())

        restart()

        t.purge()
        assertTrue(t.db.isLost())
        assertTrue(photoFiles.file(photo).exists())
    }

    /** SQLite removes the -wal file itself with the last connection; one more keeps it, as in an app that reads on several threads. */
    @Test
    fun theFilesBesideItAreKeptToo() = runTest {
        restart(damageInTheMiddle())
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { other ->
            t.persons.create("Josi")
            other.rawQuery("SELECT * FROM person", null).use { it.moveToFirst() }
            assertTrue(runCatching { t.photos.purgeFiles() }.isFailure)
            val kept = "$file.damaged-${t.db.damagedAt()}"
            assertTrue(File("$kept-wal").length() > 0)
            assertTrue(File("$kept-shm").exists())
        }
        assertTrue(t.db.isLost())
    }

    @Test
    fun aSecondDamageOverwritesNothing() = runTest {
        projectWithPhoto()
        restart(randomBytes)
        val first = t.db.damagedFiles().single { !it.name.endsWith("-wal") && !it.name.endsWith("-shm") }
        val bytes = first.readBytes()
        t.projects.create("New")
        restart { file.writeText("damaged again, and this is no database either") }

        assertTrue(t.db.isLost())
        assertArrayEquals(bytes, first.readBytes())
        assertEquals(2, t.db.damagedFiles().count { it.name.matches(Regex(""".*\.damaged-\d+""")) })
    }

    /** Killed after the -wal file was renamed, before the database was. */
    @Test
    fun aKillWhileRenamingIsFinishedByTheNextStart() = runTest {
        projectWithPhoto()
        restart { randomBytes(); File("$file.damaged-5-wal").writeText("wal") }

        assertTrue(t.db.isLost())
        assertEquals("wal", File("$file.damaged-5-wal").readText())
        assertTrue(names().any { it.matches(Regex(""".*\.damaged-\d{6,}""")) })
    }

    @Test
    fun aRestoreEndsIt() = runTest {
        val (project, photo) = projectWithPhoto()
        val zip = zip()
        val lost = t.photos.add(PhotoOwner.PROJECT, project) { image.inputStream() }
        restart(randomBytes)
        assertTrue(t.db.isLost())

        assertTrue(runCatching { restore("no zip".toByteArray()) }.isFailure)
        assertTrue("a failed restore changes nothing", t.db.isLost())
        assertTrue(photoFiles.file(lost).exists())
        restore(zip)

        assertNull(t.db.damagedAt())
        assertEquals(emptyList<String>(), names().filter { "damaged" in it })
        assertNotNull(t.projects.get(project))
        assertTrue(photoFiles.file(photo).exists())
        assertFalse(photoFiles.file(lost).exists())
        backup.import(backup.prepareSafetyRestore()) // back to the empty app: no longer damaged
        assertFalse(t.db.isLost())
    }

    @Test
    fun undoLastRestoreEndsItToo() = runTest {
        val empty = zip()
        val (project, photo) = projectWithPhoto()
        restore(empty)
        val safety = backup.safetyExport.readBytes()
        restart(randomBytes)
        assertTrue(t.db.isLost())
        backup.safetyExport.writeBytes(safety)

        backup.import(backup.prepareSafetyRestore())

        assertNull(t.db.damagedAt())
        assertNotNull(t.projects.get(project))
        assertTrue(photoFiles.file(photo).exists())
    }

    /** The restore's kill left the photos in photos.new and photos.old, and then the database was damaged. */
    @Test
    fun anUnfinishedPhotoSwapKeepsAllPhotos() = runTest {
        restart(randomBytes)
        val dir = photoFiles.dir.parentFile!!
        for (name in listOf("photos.new/a.jpg", "photos.old/b.jpg", "photo-swap.marker")) File(dir, name).apply { parentFile!!.mkdirs() }.writeText(name)

        backup.recoverPhotoSwap()
        t.purge()

        assertEquals("photos.new/a.jpg", photoFiles.file("a").readText())
        assertEquals("photos.old/b.jpg", photoFiles.file("b").readText())
    }

    @Test
    fun theAutomaticBackupKeepsTheGoodOnes() = runTest {
        val good = (1..5).map { "thimbly-auto-2026-01-0$it-120000.zip" }
        val files = good.toMutableList()
        val folder = object : BackupFolder {
            override fun isAccessible() = true
            override fun list() = files.toList()
            override fun create(name: String) = ByteArrayOutputStream().also { files += name }
            override fun delete(name: String) { files -= name }
        }
        restart(randomBytes)
        val next = LocalDateTime.now().plusDays(1)

        val error = runCatching { AutoBackup(backup, settings).run(folder, next) }.exceptionOrNull() as Exception
        assertEquals(AutoBackup.ERROR_DAMAGED, AutoBackup.errorCode(error))
        assertEquals("no empty backup", good, files)

        t.projects.create("New")
        repeat(7) { AutoBackup(backup, settings).run(folder, next.plusDays(it.toLong())) }
        assertEquals(good, files.take(5))
        assertEquals(5, files.size - good.size)
    }
}
