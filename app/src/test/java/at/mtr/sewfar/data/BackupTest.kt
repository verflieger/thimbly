package at.mtr.sewfar.data

import at.mtr.sewfar.ShadowStorage
import at.mtr.sewfar.data.backup.AutoBackup
import at.mtr.sewfar.data.backup.BackupException
import at.mtr.sewfar.data.backup.BackupFolder
import at.mtr.sewfar.data.backup.BackupRepository
import at.mtr.sewfar.data.backup.isStorageFull
import at.mtr.sewfar.data.db.endedOn
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import android.system.ErrnoException
import android.system.OsConstants
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** SPEC 8. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupTest {
    private lateinit var t: TestDb
    private lateinit var backup: BackupRepository
    private lateinit var base: File
    private lateinit var settings: SettingsRepository
    private var settingsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val image = TestDb.jpeg(40, 30)

    @Before fun setUp() = open(TestDb())

    private fun open(db: TestDb) = runTest {
        t = db
        base = t.photoFiles.dir.parentFile!!.apply { mkdirs() }
        val cache = File(base, "cache").apply { mkdirs() }
        settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = settingsScope) { File(base, "settings.preferences_pb") })
        backup = BackupRepository(t.db, t.photoFiles, base, cache, t.time, "test", settings)
    }

    @After fun tearDown() { settingsScope.cancel(); t.close(); base.deleteRecursively() }

    private suspend fun exportBytes(): ByteArray = ByteArrayOutputStream().also { backup.export(it) }.toByteArray()

    /** backup.json of an export: compares complete table contents. */
    private fun tablesJson(zip: ByteArray): String = ZipInputStream(zip.inputStream()).use { z ->
        generateSequence { z.nextEntry }.first { it.name == "backup.json" }
        Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject.getValue("tables").toString()
    }

    private suspend fun sampleData(): Pair<String, String> {
        val person = t.persons.create("Josi")
        val pattern = t.patterns.create("Raglan")
        val project = t.projects.create("Shirt")
        t.projects.edit(project) { it.copy(personId = person) }
        t.projects.addPattern(project, pattern)
        t.patterns.edit(pattern) { it.copy(garmentType = at.mtr.sewfar.domain.GarmentType.TOP) }
        t.projects.addTag(project, "Gift")
        t.projects.addTime(project, t.time.day, 30)
        val gone = t.projects.observeTime(project).first().single().id
        t.projects.deleteTime(gone) // deleted: not part of the backup
        val photo = t.photos.add(PhotoOwner.PROJECT, project) { image.inputStream() }
        return project to photo
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): File {
        val file = File(base, "custom-${entries.size}-${System.nanoTime()}.zip")
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
        return file
    }

    @Test
    fun roundTripRestoresTablesAndPhotos() = runTest {
        val (project, photo) = sampleData()
        val zip = exportBytes()
        val before = tablesJson(zip)

        // Change everything after the export.
        t.projects.delete(project)
        t.patterns.create("Another")
        t.photoFiles.delete(photo)

        backup.import(backup.prepareImport(zip.inputStream()))

        assertEquals(before, tablesJson(exportBytes()))
        assertTrue(t.photoFiles.file(photo).readBytes().contentEquals(image) || t.photoFiles.file(photo).length() > 0)
        assertTrue(photoBytes(zip, photo).contentEquals(t.photoFiles.file(photo).readBytes()))
        assertNotNull(t.projects.get(project))
    }

    @Test
    fun importMovesWhatILearnedToTheNotes() = runTest {
        val id = t.projects.create("Skirt")
        t.projects.edit(id) { it.copy(notes = "Fits", learned = "Grade the seams") } // as in a backup before SPEC 3.4
        backup.import(backup.prepareImport(exportBytes().inputStream()))
        assertEquals("Fits\n\nGrade the seams", t.projects.get(id)!!.notes)
    }

    /** SPEC 3.2: a backup that still has fabric notes restores them at the end of the notes. */
    @Test
    fun importMovesTheFabricNotesToTheNotes() = runTest {
        val project = t.projects.create("Dress")
        t.projects.edit(project) { it.copy(notes = "Lined", fabric = "2 m linen") }
        val zip = exportBytes()
        backup.import(backup.prepareImport(zip.inputStream()))
        val restored = t.projects.get(project)!!
        assertEquals(listOf("Lined\n\n2 m linen", ""), listOf(restored.notes, restored.fabric))
    }

    @Test
    fun exportHoldsLiveRowsAndTheDeletionLog() = runTest {
        val (project, _) = sampleData()
        val person = t.projects.get(project)!!.personId!!
        val purged = t.patterns.create("Old")
        t.patterns.delete(purged)
        t.time.advance(at.mtr.sewfar.data.db.SoftDeleter.UndoWindowMillis + 1_000)
        t.deleter.purge()
        t.persons.delete(person) // still inside the Undo window: left out, and the project no longer points at it

        val tables = Json.parseToJsonElement(tablesJson(exportBytes())).jsonObject
        assertEquals(0, tables.getValue("time_entry").jsonArray.size)
        assertEquals(0, tables.getValue("person").jsonArray.size)
        assertEquals(JsonNull, tables.getValue("project").jsonArray.single().jsonObject["personId"])
        // The pattern and the time entry deleted in sampleData, both past the Undo window.
        val logged = tables.getValue("deletion_log").jsonArray.map { it.jsonObject.getValue("rowId").jsonPrimitive.content }
        assertEquals(2, logged.size)
        assertTrue(purged in logged)

        backup.import(backup.prepareImport(exportBytes().inputStream()))
        assertEquals(2, t.count("deletion_log", live = false))
    }

    @Test
    fun importSkipsDeletedRowsOfOlderBackups() = runTest {
        val (project, photo) = sampleData()
        val zip = exportBytes()
        // An older backup: the pattern is marked deleted (its project link then has no parent).
        val root = ZipInputStream(zip.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "backup.json" }; z.readBytes() }
            .decodeToString().let { Json.parseToJsonElement(it).jsonObject }
        val tables = root.getValue("tables").jsonObject
        val deletedPattern = JsonObject(tables.getValue("pattern").jsonArray.single().jsonObject + ("deletedAt" to JsonPrimitive(5L)))
        val older = JsonObject(root + ("tables" to JsonObject(tables + ("pattern" to JsonArray(listOf(deletedPattern))))))
        val file = zipOf("backup.json" to older.toString().toByteArray(), "photos/$photo.jpg" to image)

        backup.import(backup.prepareImport(file.inputStream()))

        assertNotNull(t.projects.get(project))
        assertEquals(0, t.count("pattern", live = false))
        assertEquals(0, t.count("project_pattern", live = false))
    }

    @Test
    fun importKeepsSafetyExportForUndo() = runTest {
        val (project, _) = sampleData()
        val withShirt = exportBytes()
        t.projects.delete(project)
        val withoutShirt = exportBytes()

        backup.import(backup.prepareImport(withShirt.inputStream()))
        assertNotNull(t.projects.get(project))
        assertTrue(backup.safetyExport.exists())

        backup.import(backup.prepareSafetyRestore())
        assertEquals(null, t.projects.get(project))
        assertEquals(tablesJson(withoutShirt), tablesJson(exportBytes()))

        // Undo works like a toggle: the data replaced by the undo is itself kept as the new safety export.
        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))
    }

    private fun photoBytes(zip: ByteArray, id: String): ByteArray = ZipInputStream(zip.inputStream()).use { z ->
        generateSequence { z.nextEntry }.first { it.name == "photos/$id.jpg" }
        z.readBytes()
    }

    @Test
    fun backupWithMissingPhotoFileStillRestores() = runTest {
        val (project, photo) = sampleData()
        t.photoFiles.delete(photo) // a lost file must not make the backup unrestorable
        val zip = exportBytes()
        t.projects.delete(project)

        backup.import(backup.prepareImport(zip.inputStream()))

        assertNotNull(t.projects.get(project))
        assertEquals(listOf(photo), t.photos.observe(PhotoOwner.PROJECT, project).first().map { it.id })
        assertFalse(t.photoFiles.file(photo).exists())
    }

    /** The released format must stay importable (SPEC 8.1). Every table has a row in the fixture. */
    @Test
    fun formatOneFixtureImports() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format1.zip")!!
        backup.import(backup.prepareImport(fixture))
        val project = t.projects.observeAll().first().single()
        assertEquals("Fixture shirt", project.name)
        assertEquals("122", project.size)
        assertEquals("Fixture pattern", t.projects.observePatterns(project.id).first().single().name)
        assertEquals("Fixture person", t.persons.observe(project.personId!!).first()?.name)
        assertEquals(1, t.projects.observeTime(project.id).first().size)
        val photos = t.photos.observe(PhotoOwner.PROJECT, project.id).first()
        assertEquals(1, photos.size)
        assertTrue(photos.all { t.photoFiles.file(it.id).exists() })
        val setup = t.projects.observeSetups(project.id).first().single()
        assertEquals("1.3", t.machines.observeValues(setup.setupId).first().single().value)
        assertEquals(mapOf("waist" to 74.5), t.persons.observeMeasurements(project.personId!!).first().single().valuesCm)
        // Tables added later (format 3: project_tag) are empty after restoring format 1.
        for (table in at.mtr.sewfar.data.db.SoftDeleter.AllTables - "project_tag" - "purchase" - "fabric" - "project_fabric") assertTrue(table, t.count(table) > 0)
        assertEquals("format 1 has no pinned pattern cover", null, t.patterns.observeAll().first().single().coverPhotoId)
    }

    /** Format 2 adds the pinned pattern cover (SPEC 8.1); the fixture pins the newer of two pattern photos. */
    @Test
    fun formatTwoFixtureKeepsPinnedPatternCover() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format2.zip")!!
        backup.import(backup.prepareImport(fixture))
        val pattern = t.patterns.observeAll().first().single()
        val photos = t.photos.observe(PhotoOwner.PATTERN, pattern.id).first()
        assertEquals(2, photos.size)
        assertTrue(photos.all { t.photoFiles.file(it.id).exists() })
        assertEquals("60bddf07-e804-4122-b6c9-4e7cd824ea89", pattern.coverPhotoId)
        assertEquals(pattern.coverPhotoId, patternCovers(listOf(pattern), photos)[pattern.id])
    }

    /** Format 3 adds the garment type and tags (SPEC 8.1). */
    @Test
    fun formatThreeFixtureKeepsTypeAndTags() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format3.zip")!!
        backup.import(backup.prepareImport(fixture))
        assertEquals(at.mtr.sewfar.domain.GarmentType.DRESS, t.patterns.observeAll().first().single().garmentType)
        val project = t.projects.observeAll().first().single()
        assertEquals(listOf("Fixture tag"), t.projects.observeTags(project.id).first().map { it.name })
        for (table in at.mtr.sewfar.data.db.SoftDeleter.AllTables - "purchase" - "fabric" - "project_fabric") assertTrue(table, t.count(table) > 0)
    }

    /** Format 4 adds purchases (SPEC 8.1). */
    @Test
    fun formatFourFixtureKeepsPurchases() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format4.zip")!!
        backup.import(backup.prepareImport(fixture))
        val purchase = t.purchases.observeAll().first().single()
        assertEquals(listOf("Fixture jersey", at.mtr.sewfar.domain.PurchaseCategory.FABRIC, 1850L, java.time.LocalDate.of(2026, 11, 28)),
            listOf(purchase.name, purchase.category, purchase.priceCents, purchase.boughtOn))
        assertEquals("format 4 has no purchase notes", "", purchase.notes)
        for (table in at.mtr.sewfar.data.db.SoftDeleter.AllTables - "fabric" - "project_fabric") assertTrue(table, t.count(table) > 0)
    }

    /** Format 5 adds notes on purchases (SPEC 8.1). */
    @Test
    fun formatFiveFixtureKeepsPurchaseNotes() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format5.zip")!!
        backup.import(backup.prepareImport(fixture))
        assertEquals("Fixture note", t.purchases.observeAll().first().single().notes)
    }

    /** Format 6 adds the settings (SPEC 8.1). */
    @Test
    fun formatSixFixtureRestoresSettings() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format6.zip")!!
        backup.import(backup.prepareImport(fixture))
        assertEquals("Fixture note", t.purchases.observeAll().first().single().notes)
        assertEquals(listOf(true, "CHF", false, true, setOf(ProjectStatus.PLANNED, ProjectStatus.ABANDONED)), currentSettings()) // no Abandoned yet: collapsed
    }

    /** Format 7 adds photo captions and size and adjustments per linked pattern (SPEC 8.1). */
    @Test
    fun formatSevenFixtureKeepsCaptionsAndPatternDetails() = runTest {
        val fixture = javaClass.classLoader!!.getResourceAsStream("backup/format7.zip")!!
        backup.import(backup.prepareImport(fixture))
        val project = t.projects.observeAll().first().single()
        val link = t.projects.observePatterns(project.id).first().single()
        assertEquals(listOf("128", "Fixture adjustment"), listOf(link.size, link.adjustments))
        assertTrue(t.photos.observe(PhotoOwner.PROJECT, project.id).first().all { it.caption == "Fixture caption" })
    }

    /** Format 8 adds the fabric stash, fabrics per project and fabric photos (SPEC 8.1); every table has a row. */
    @Test
    fun formatEightFixtureKeepsFabrics() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format8.zip")!!))
        for (table in at.mtr.sewfar.data.db.SoftDeleter.AllTables) assertTrue(table, t.count(table) > 0)
        val fabric = t.fabrics.observeAll().first().single()
        assertEquals(
            listOf("Fixture fabric", at.mtr.sewfar.domain.FabricType.JERSEY, 300.0, 150, 220, "BLUE", "STRIPES", "Shelf 2"),
            with(fabric.fabric) { listOf(name, type, amountCm, widthCm, weightGsm, colour, print, location) },
        )
        assertEquals(180.0, fabric.remainingCm) // 3 m minus 1.2 m used by the Done project
        val photos = t.photos.observe(PhotoOwner.FABRIC, fabric.fabric.id).first()
        assertEquals(fabric.fabric.coverPhotoId, photos.single().id)
        assertTrue(t.photoFiles.file(photos.single().id).exists())
        val project = t.projects.observeAll().first().single()
        assertEquals(120.0, t.projects.observeFabrics(project.id).first().single().usedCm)
        // The fixture's old fabric text moved to the notes (SPEC 3.2).
        assertEquals(listOf("", "Fixture notes"), listOf(project.fabric, project.notes))
    }

    /** Format 9 adds where an expense was bought (SPEC 8.1); the fixture's fabric keeps its expense. */
    @Test
    fun formatNineFixtureKeepsTheShop() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format9.zip")!!))
        val purchase = t.purchases.observeAll().first().single()
        assertEquals("Fixture shop", purchase.shop)
        assertEquals(purchase.id, t.fabrics.observeAll().first().single().fabric.purchaseId)
    }

    /** Format 10 adds a pattern's link (SPEC 8.1); format 9 restores patterns without one. */
    @Test
    fun formatTenFixtureKeepsTheLink() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format10.zip")!!))
        assertEquals("fadenkaefer.de/lotte", t.patterns.observeAll().first().single().url)
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format9.zip")!!))
        assertEquals("", t.patterns.observeAll().first().single().url)
    }

    /** Format 11 adds the fabric types silk and boiled wool / loden (SPEC 8.1); silk is a material since 2026-12-23 (SPEC 4.4). */
    @Test
    fun formatElevenFixtureRestoresSilkAsAMaterial() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format11.zip")!!))
        assertEquals(null to FabricMaterial.SILK, t.fabrics.observeAll().first().single().fabric.let { it.type to it.material })
    }

    /** Format 12 adds notions, a fabric's material and the fabric types interfacing and woven (SPEC 8.1). */
    @Test
    fun formatTwelveFixtureKeepsNotionsAndTheMaterial() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format12.zip")!!))
        val (notions, fabrics) = t.fabrics.observeAll().first().partition { it.fabric.notionKind != null }
        assertEquals(FabricType.INTERFACING to FabricMaterial.COTTON, fabrics.single().fabric.let { it.type to it.material })
        assertEquals("BLUE,WHITE,RED", fabrics.single().fabric.colour) // several colours (SPEC 4.4)
        assertEquals("RED", notions.single().fabric.colour)
        val buttons = notions.single()
        assertEquals(listOf("Fixture buttons", NotionKind.BUTTONS, "11.5 mm", 12.0, 8.0), with(buttons) { listOf(fabric.name, fabric.notionKind, fabric.size, fabric.amountCm, remainingCm) })
    }

    /** Format 13 adds the status Abandoned (SPEC 8.1). */
    @Test
    fun formatThirteenFixtureKeepsTheAbandonedProject() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format13.zip")!!))
        assertEquals(ProjectStatus.ABANDONED to LocalDate.of(2026, 11, 23), t.projects.observeAll().first().single().let { it.status to it.endedOn })
        assertEquals(setOf(ProjectStatus.ABANDONED), settings.collapsedSections.first())
        // Amounts have decimals: 3 yd minus 1.2 m; pieces stay whole.
        val (notions, fabrics) = t.fabrics.observeAll().first().partition { it.fabric.notionKind != null }
        assertEquals(listOf(154.32, 8.0), listOf(fabrics.single().remainingCm, notions.single().remainingCm))
        assertEquals(LengthUnits.INCHES, settings.units.first())
    }

    /** SPEC 4.4, 8.1: a deleted project's decimals are taken off in a backup within the Undo window as in the purge. */
    @Test
    fun decimalsAreTakenOffInABackupAndInThePurge() = runTest {
        val fabric = t.fabrics.create(NewFabric("Linen", amountCm = 274.32)) // 3 yd
        val projects = listOf(148.59, 125.73).map { used -> // 1 5/8 and 1 3/8 yd: exactly all of it
            t.projects.create("P").also { p ->
                t.projects.addFabric(p, fabric)
                t.projects.setFabricUsed(t.projects.observeFabrics(p).first().single().linkId, used)
                t.projects.setStatus(p, ProjectStatus.DONE)
            }
        }
        suspend fun left() = t.fabrics.observe(fabric).first()!!.let { it.remainingCm to it.usedUp }
        assertEquals(0.0 to true, left())
        t.projects.delete(projects[0])
        val zip = exportBytes()
        t.time.advance(120_000)
        t.deleter.purge()
        assertEquals(0.0 to true, left())
        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals(0.0 to true, left())
    }

    /** SPEC 8.1: the units travel with the backup, also "by the phone's region"; an unreadable one keeps the current units, one from before the setting
     * sets metric unless units were chosen. */
    @Test
    fun theUnitsRoundTripAndAnOlderBackupMeansMetric() = runTest {
        for (units in LengthUnits.entries + null) {
            settings.setUnits(units)
            val zip = exportBytes()
            settings.setUnits(if (units == LengthUnits.INCHES) LengthUnits.METRIC else LengthUnits.INCHES)
            backup.import(backup.prepareImport(zip.inputStream()))
            assertEquals(units, settings.units.first())
        }
        for (units in listOf(LengthUnits.INCHES, null)) {
            for (format in listOf(1, 5, 6, 12)) { // 1 to 5 have no settings
                settings.setUnits(units)
                backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format$format.zip")!!))
                assertEquals("format $format", units ?: LengthUnits.METRIC, settings.units.first())
                backup.import(backup.prepareSafetyRestore()) // "Undo last restore"
                assertEquals("format $format", units, settings.units.first())
            }
            backup.import(backup.prepareImport(zipOf("backup.json" to """{"format":13,"tables":{},"settings":{"units":"FEET"}}""".toByteArray()).inputStream()))
            assertEquals(units, settings.units.first())
        }
    }

    /** SPEC 3.1, 8.1: the project and its section's state travel with the backup; an older one restores with the section collapsed. */
    @Test
    fun anAbandonedProjectAndItsSectionSurviveTheRoundTrip() = runTest {
        val id = t.projects.create("T-shirt")
        t.projects.setStatus(id, ProjectStatus.IN_PROGRESS)
        t.projects.abandon(id)
        val abandoned = t.projects.get(id)
        settings.setSectionCollapsed(ProjectStatus.ABANDONED, false)
        val zip = exportBytes()

        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format12.zip")!!))
        assertEquals(ProjectStatus.DONE, t.projects.observeAll().first().single().status)
        assertEquals(setOf(ProjectStatus.DONE, ProjectStatus.ABANDONED), settings.collapsedSections.first())

        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals(abandoned, t.projects.observeAll().first().single())
        assertEquals(setOf(ProjectStatus.DONE), settings.collapsedSections.first())
    }

    private fun backupJson(zip: java.io.InputStream): JsonObject = ZipInputStream(zip).use { z ->
        generateSequence { z.nextEntry }.first { it.name == "backup.json" }
        Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject
    }

    /** [root] with its fabrics changed by [change]. */
    private fun withFabrics(root: JsonObject, change: (List<JsonObject>) -> List<JsonObject>): JsonObject {
        val tables = root.getValue("tables").jsonObject
        return JsonObject(root + ("tables" to JsonObject(tables + ("fabric" to JsonArray(change(tables.getValue("fabric").jsonArray.map { it.jsonObject }))))))
    }

    /**
     * SPEC 4.4, 8.1: a restore sorts every old fabric type, whatever the backup's format, also format 12 from before the
     * material was added; the rest of each fabric stays, and no stored type loses a fabric.
     */
    @Test
    fun everyRestoreSortsTheOldFabricTypes() = runTest {
        for (format in 8..13) {
            val root = withFabrics(backupJson(javaClass.classLoader!!.getResourceAsStream("backup/format$format.zip")!!)) { fabrics ->
                // One per old type, without a material, like a backup from before; the first keeps the fixture's ID for its links.
                val old = JsonObject(fabrics.first() - "material")
                OldFabricTypes.keys.mapIndexed { i, type ->
                    JsonObject(old + ("type" to JsonPrimitive(type)) + if (i == 0) emptyMap() else mapOf("id" to JsonPrimitive("f$i"), "name" to JsonPrimitive("")))
                } + fabrics.drop(1).map { JsonObject(it - "material") }
            }
            backup.import(backup.prepareImport(zipOf("backup.json" to root.toString().toByteArray()).inputStream()))

            fun rows(json: JsonObject) = json.getValue("tables").jsonObject.getValue("fabric").jsonArray.map { it.jsonObject }.associateBy { it.getValue("id").jsonPrimitive.content }
            // Before format 13 an amount was a whole number; it stays the same number.
            val given = rows(root).mapValues { (_, row) -> JsonObject(row + ("amountCm" to JsonPrimitive(row.getValue("amountCm").jsonPrimitive.double))) }
            val restored = rows(backupJson(exportBytes().inputStream()))
            assertEquals("format $format", given.keys, restored.keys)
            for ((id, row) in given) {
                val got = restored.getValue(id)
                val expected = OldFabricTypes.getValue(row.getValue("type").jsonPrimitive.contentOrNull)
                assertEquals("format $format, $row", expected, got.getValue("type").jsonPrimitive.contentOrNull to got.getValue("material").jsonPrimitive.contentOrNull)
                assertEquals("format $format", row - "type", got.filterKeys { it in row && it != "type" })
            }
            assertEquals("every fabric can be read", given.size, t.fabrics.observeAll().first().size)
            assertEquals(120.0, t.projects.observeFabrics(t.projects.observeAll().first().single().id).first().first().usedCm)
        }
    }

    @Test
    fun aMaterialSurvivesTheRoundTrip() = runTest {
        t.fabrics.create(NewFabric("Dino", FabricType.JERSEY, FabricMaterial.COTTON))
        t.fabrics.create(NewFabric(type = FabricType.WOVEN))
        t.fabrics.create(NewFabric(material = FabricMaterial.LINEN))
        val zip = exportBytes()
        t.fabrics.observeAll().first().forEach { f -> t.fabrics.edit(f.fabric.id) { it.copy(type = null, material = null) } }
        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals(tablesJson(zip), tablesJson(exportBytes()))
        assertEquals(
            setOf(FabricType.JERSEY to FabricMaterial.COTTON, FabricType.WOVEN to null, null to FabricMaterial.LINEN),
            t.fabrics.observeAll().first().map { it.fabric.type to it.fabric.material }.toSet(),
        )
    }

    /** SPEC 4.4: an amount in a Planned project of an older backup restores as planned, no longer as used. */
    @Test
    fun anOlderBackupsPlannedAmountIsPlanned() = runTest {
        val json = ZipInputStream(javaClass.classLoader!!.getResourceAsStream("backup/format8.zip")!!).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "backup.json" }
            z.readBytes().decodeToString()
        }
        val planned = json.replace("\"status\":\"DONE\"", "\"status\":\"PLANNED\"")
        assertTrue(planned != json)
        backup.import(backup.prepareImport(zipOf("backup.json" to planned.toByteArray()).inputStream()))
        assertEquals(300.0 to 120.0, t.fabrics.observeAll().first().single().let { it.remainingCm to it.plannedTotalCm })
    }

    /** SPEC 8.1: a backup made while a deletion can be undone leaves the project out, but not what it used. */
    @Test
    fun aBackupInTheUndoWindowKeepsADeletedProjectsFabricUsed() = runTest {
        val ids = listOf(300.0, 100.0, null).map { t.fabrics.create(NewFabric("Fabric", amountCm = it)) }
        suspend fun project(status: ProjectStatus): String = t.projects.create("P").also { p ->
            ids.forEach { t.projects.addFabric(p, it) }
            t.projects.observeFabrics(p).first().forEach { t.projects.setFabricUsed(it.linkId, 120.0) }
            t.projects.setStatus(p, status)
        }
        project(ProjectStatus.PLANNED)
        t.projects.delete(project(ProjectStatus.PLANNED))
        val token = t.projects.delete(project(ProjectStatus.DONE))!!
        suspend fun state() = ids.map { id -> t.fabrics.observe(id).first()!!.let { it.remainingCm to it.plannedTotalCm } }
        val before = listOf(180.0 to 120.0, -20.0 to 120.0, null to 120.0)
        assertEquals(before, state())
        val zip = exportBytes()
        assertEquals("the export changes nothing", before, state())
        t.deleter.undo(token)
        assertEquals(before, state())
        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals(before, state())
        assertEquals(1, t.count("project", live = false))
        t.time.advance(120_000)
        t.deleter.purge() // the restored backup has nothing left to take off
        assertEquals(before, state())
    }

    /** SPEC 8.1: every older format still restores, and its fabrics stay fabrics. */
    @Test
    fun fabricsOfOlderFormatsStayFabrics() = runTest {
        for (format in 1..11) {
            backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format$format.zip")!!))
            assertTrue("format $format", t.count("project") > 0)
            val fabrics = t.fabrics.observeAll().first()
            assertEquals("format $format", if (format < 8) 0 else 1, fabrics.size)
            for (f in fabrics) assertEquals("format $format", listOf(null, ""), listOf(f.fabric.notionKind, f.fabric.size))
        }
    }

    /** SPEC 8.1: a backup older than format 7 restores like the schema 6 migration: the project's size on its patterns. */
    @Test
    fun olderBackupsCopyTheProjectSizeOntoItsPatterns() = runTest {
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format6.zip")!!))
        val project = t.projects.observeAll().first().single()
        val link = t.projects.observePatterns(project.id).first().single()
        assertEquals(listOf(project.size, ""), listOf(link.size, link.adjustments))
        assertTrue(project.size.isNotEmpty())
        assertTrue(t.photos.observe(PhotoOwner.PROJECT, project.id).first().all { it.caption == "" })
    }

    private suspend fun currentSettings() = listOf(
        settings.dynamicColor.first(), settings.currency.first(), settings.trackTime.first(), settings.finePhotos.first(),
        settings.collapsedSections.first(),
    )

    /** SPEC 8.1: the settings travel with the backup, the automatic backup's folder stays with the phone. */
    @Test
    fun settingsRoundTripWithoutTheBackupFolder() = runTest {
        sampleData()
        settings.restore(true, "GBP", false, true, setOf(ProjectStatus.IN_PROGRESS))
        settings.setAutoBackupFolder("content://old-phone")
        val zip = exportBytes()
        settings.restore(false, "EUR", true, false, emptySet())
        settings.setAutoBackupFolder("content://this-phone")
        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals(listOf(true, "GBP", false, true, setOf(ProjectStatus.IN_PROGRESS)), currentSettings())
        assertEquals("content://this-phone", settings.autoBackupFolder.first())
    }

    /** SPEC 8.2: "Undo last restore" brings the settings from before the restore back. */
    @Test
    fun undoLastRestoreBringsBackTheSettings() = runTest {
        sampleData()
        settings.restore(true, "GBP", false, true, setOf(ProjectStatus.IN_PROGRESS))
        val zip = exportBytes()
        settings.restore(false, "EUR", true, false, emptySet())
        backup.import(backup.prepareImport(zip.inputStream()))
        backup.import(backup.prepareSafetyRestore())
        assertEquals(listOf(false, "EUR", true, false, emptySet<ProjectStatus>()), currentSettings())

        // Never chose a currency ("the phone's"): Undo goes back to that, not to the backup's.
        settings.clearCurrency()
        backup.import(backup.prepareImport(zip.inputStream()))
        assertEquals("GBP", settings.currency.first())
        backup.import(backup.prepareSafetyRestore())
        assertEquals(null, settings.currency.first())
    }

    /** SPEC 8.1: older formats keep every setting; a missing or unreadable value keeps the current one. */
    @Test
    fun olderBackupsAndBadValuesKeepCurrentSettings() = runTest {
        settings.restore(false, "EUR", false, false, setOf(ProjectStatus.DONE))
        backup.import(backup.prepareImport(javaClass.classLoader!!.getResourceAsStream("backup/format5.zip")!!))
        assertEquals(listOf(false, "EUR", false, false, setOf(ProjectStatus.DONE)), currentSettings())

        val json = """{"format":6,"tables":{},"settings":{"dynamicColor":true,"currency":"NOPE","trackTime":"yes","collapsedSections":"DONE"}}"""
        backup.import(backup.prepareImport(zipOf("backup.json" to json.toByteArray()).inputStream()))
        assertEquals(listOf(true, "EUR", false, false, setOf(ProjectStatus.DONE)), currentSettings())
    }

    @Test
    fun prototypeBackupIsRejected() = runTest {
        sampleData()
        val json = """{"format":1,"tables":{"project":[],"log_entry":[]}}"""
        assertRejected(BackupException.Reason.PROTOTYPE, zipOf("backup.json" to json.toByteArray()))
    }

    @Test
    fun restoringIsSetOnlyWhileAnImportRuns() = runTest {
        sampleData()
        val plan = backup.prepareImport(exportBytes().inputStream())
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch(Dispatchers.Unconfined) { backup.restoring.collect { seen += it } }
        backup.import(plan)
        assertEquals(listOf(false, true, false), seen)
        // A failed import clears it too.
        runCatching { backup.import(plan.copy(file = File(base, "missing.zip"))) }
        assertFalse(backup.restoring.value)
    }

    /** The current data as a backup that is only rejected while the tables are replaced: it holds a project twice. */
    private suspend fun damagedZip(photo: String): File {
        val root = ZipInputStream(exportBytes().inputStream()).use { z -> z.nextEntry; Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject }
        val tables = root.getValue("tables").jsonObject
        val projects = tables.getValue("project").jsonArray
        val damaged = JsonObject(root + ("tables" to JsonObject(tables + ("project" to JsonArray(projects + projects)))))
        return zipOf("backup.json" to damaged.toString().toByteArray(), "photos/$photo.jpg" to image)
    }

    private fun emptyZip() = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray())

    /** As on the next start: a new process, so a new repository. */
    private suspend fun restart() {
        t.onQuery = {}
        backup = BackupRepository(t.db, t.photoFiles, base, File(base, "cache"), t.time, "test", settings)
        backup.recoverPhotoSwap()
        backup.removeLeftovers()
        assertFalse(File(base, "import-safety.zip.tmp").exists())
    }

    /** SPEC 8.2: "Undo last restore" still goes back to before the first restore when a second one is rejected last. */
    @Test
    fun aRestoreRejectedWhileReplacingTheTablesKeepsTheOldSafetyExport() = runTest {
        val (project, photo) = sampleData()
        val damaged = damagedZip(photo)
        backup.import(backup.prepareImport(emptyZip().inputStream())) // the wrong backup
        val error = runCatching { backup.import(backup.prepareImport(damaged.inputStream())) }.exceptionOrNull()
        assertEquals("Backup data is inconsistent", error?.message)
        assertFalse(File(base, "import-safety.zip.tmp").exists())

        backup.import(backup.prepareSafetyRestore())

        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    @Test
    fun aRestoreKilledBeforeTheTablesAreReplacedKeepsTheOldSafetyExport() = runTest {
        val (project, photo) = sampleData()
        val damaged = damagedZip(photo)
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        t.patterns.create("Raglan") // the data now; it must not end up in the safety export
        val temp = File(base, "import-safety.zip.tmp")
        val atKill = File(base, "at-kill.zip")
        t.onQuery = { sql -> if (sql == "DELETE FROM project") temp.copyTo(atKill) }
        assertTrue(runCatching { backup.import(backup.prepareImport(damaged.inputStream())) }.isFailure)
        // The tables are rolled back; a kill would also have left these files.
        assertTrue(atKill.renameTo(temp))
        File(base, "photo-swap.marker").writeText("")

        restart()

        assertEquals(1, t.count("pattern"))
        assertEquals(0, t.count("project"))
        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))
    }

    /** Restores an empty backup, stopped between replacing the tables and replacing the old safety export. */
    private suspend fun stopBeforeTheNewSafetyExport() {
        val old = File(base, "old-safety.zip")
        // A folder in the place of the old one stops the move.
        t.onQuery = { sql ->
            if (sql == "DELETE FROM project") {
                backup.safetyExport.renameTo(old)
                File(backup.safetyExport, "x").mkdirs()
            }
        }
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        t.onQuery = {}
        backup.safetyExport.deleteRecursively()
        old.renameTo(backup.safetyExport)
        assertEquals(0, t.count("project"))
        assertTrue("left as by a kill", File(base, "import-safety.zip.tmp").exists())
    }

    @Test
    fun aRestoreKilledAfterTheTablesAreReplacedGetsTheNewSafetyExport() = runTest {
        backup.import(backup.prepareImport(emptyZip().inputStream())) // for an old safety export, without the project
        val (project, photo) = sampleData()
        stopBeforeTheNewSafetyExport()

        restart()
        t.patterns.create("Another")
        restart() // done only once

        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    private val dbFile get() = ApplicationProvider.getApplicationContext<Context>().getDatabasePath("test.db")

    /** Like the app: a database file in WAL mode. */
    private fun useDatabaseFile() {
        t.close()
        base.deleteRecursively()
        settingsScope.cancel()
        settingsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        open(TestDb(dbFile.name))
    }

    /** The first value of [sql] after the worst power loss now: all commits not yet forced to storage are gone. */
    private fun afterPowerLoss(sql: String): Int {
        val left = File(base, "left.db")
        dbFile.copyTo(left, overwrite = true) // without the -wal file
        return SQLiteDatabase.openDatabase(left.path, null, SQLiteDatabase.OPEN_READWRITE)
            .use { db -> db.rawQuery(sql, null).use { it.moveToFirst(); it.getInt(0) } }
    }

    /** SPEC 8.2: the old copy and the old photos go only once a power loss can't bring the old tables back. */
    @Test
    fun theReplacedTablesAreOnStorageBeforeTheOldFilesGo() = runTest {
        useDatabaseFile()
        sampleData()
        var projects = -1
        t.onQuery = { sql -> if (sql == "PRAGMA application_id = 0") projects = afterPowerLoss("SELECT COUNT(*) FROM project") }
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        assertEquals("the old safety export was already replaced", 0, projects)
    }

    /** Else the next start would take a half-written safety export for a finished one. */
    @Test
    fun theMarkOfAFinishedRestoreIsOffStorageBeforeTheNextSafetyExport() = runTest {
        useDatabaseFile()
        sampleData()
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        // As if only the last commit was lost: the mark is still on storage.
        t.db.openHelper.writableDatabase.execSQL("PRAGMA application_id = 1")
        t.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        assertEquals(1, afterPowerLoss("PRAGMA application_id"))
        t.db.openHelper.writableDatabase.execSQL("PRAGMA application_id = 0")

        var mark = -1
        t.onQuery = { sql -> if (sql == "SELECT * FROM photo" && mark == -1) mark = afterPowerLoss("PRAGMA application_id") }
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        assertEquals(0, mark)
    }

    /** A long read stops the database from being forced to storage: the restore counts, the old files stay for later. */
    @Test
    fun aRestoreThatCantBeForcedToStorageKeepsTheOldFiles() = runTest {
        useDatabaseFile()
        backup.import(backup.prepareImport(emptyZip().inputStream()))
        val old = backup.safetyExport.readBytes()
        val (project, photo) = sampleData()
        val temp = File(base, "import-safety.zip.tmp")
        val oldPhoto = File(base, "photos.old/$photo.jpg")

        val reader = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
        val plan = backup.prepareImport(emptyZip().inputStream())
        reader.beginTransactionReadOnly()
        reader.rawQuery("SELECT * FROM project", null).use { it.moveToFirst() }
        backup.import(plan)

        assertEquals(0, t.count("project"))
        assertTrue("the old one stays", old.contentEquals(backup.safetyExport.readBytes()))
        val new = temp.readBytes()
        assertTrue("the old photo stays", oldPhoto.exists())
        assertTrue(backup.photoSwapPending)

        // The next restore stops before it writes over the new safety export, and the recovery keeps the old photos.
        assertTrue(runCatching { backup.import(backup.prepareImport(emptyZip().inputStream())) }.exceptionOrNull() is IOException)
        assertTrue(new.contentEquals(temp.readBytes()))
        assertTrue(runCatching { backup.recoverPhotoSwap() }.exceptionOrNull() is IOException)
        assertTrue(oldPhoto.exists())

        reader.endTransaction()
        reader.close()
        restart()
        assertFalse(backup.photoSwapPending)
        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** Android leaves the transaction open when the commit itself fails, and every later write would then fail. */
    @Test
    fun aBrokenForeignKeyIsRejectedAndTheAppCanStillWrite() = runTest {
        val (project, photo) = sampleData()
        // The text "true" is taken for the same id as the value true, which is stored as 1.
        val root = ZipInputStream(exportBytes().inputStream()).use { z -> z.nextEntry; Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject }
        val tables = root.getValue("tables").jsonObject
        val person = JsonObject(tables.getValue("person").jsonArray.single().jsonObject + ("id" to JsonPrimitive("true")))
        val shirt = JsonObject(tables.getValue("project").jsonArray.single().jsonObject + ("personId" to JsonPrimitive(true)))
        val broken = JsonObject(root + ("tables" to JsonObject(tables + ("person" to JsonArray(listOf(person))) + ("project" to JsonArray(listOf(shirt))))))
        val file = zipOf("backup.json" to broken.toString().toByteArray())

        val error = runCatching { backup.import(backup.prepareImport(file.inputStream())) }.exceptionOrNull()

        assertEquals("Backup data is inconsistent", error?.message)
        t.patterns.create("Another")
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** The same without a restart: "Undo last restore" and the next restore first finish what is left. */
    @Test
    fun theNextRestoreFirstPutsTheSafetyExportInPlace() = runTest {
        val (project, photo) = sampleData()
        val damaged = damagedZip(photo)
        stopBeforeTheNewSafetyExport()
        assertTrue(runCatching { backup.import(backup.prepareImport(damaged.inputStream())) }.isFailure)
        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))

        stopBeforeTheNewSafetyExport()
        backup.import(backup.prepareSafetyRestore())
        assertNotNull(t.projects.get(project))
    }

    @Test
    fun aFailedInsertKeepsOldDataAndPhotos() = runTest {
        val (project, photo) = sampleData()
        val broken = damagedZip(photo)
        val error = runCatching { backup.import(backup.prepareImport(broken.inputStream())) }.exceptionOrNull()

        assertTrue("expected rollback, got $error", (error as? BackupException)?.message == "Backup data is inconsistent")
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
        assertFalse(File(base, "photos.new").exists())
        assertFalse(File(base, "photo-swap.marker").exists())
    }

    /** SPEC 8.2: a restore that fails before the tables are replaced (e.g. storage full) leaves no files behind. */
    @Test
    fun failedExtractionLeavesNoFiles() = runTest {
        val (project, photo) = sampleData()
        val json = ZipInputStream(exportBytes().inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "backup.json" }; z.readBytes() }
        // The second photo can't be stored: its name is longer than a file system allows.
        val zip = zipOf("backup.json" to json, "photos/$photo.jpg" to image, "photos/${"a".repeat(300)}.jpg" to image)
        assertTrue(runCatching { backup.import(backup.prepareImport(zip.inputStream())) }.exceptionOrNull() is IOException)
        assertFalse(File(base, "photos.new").exists())
        assertFalse(File(base, "import-safety.zip.tmp").exists())
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    @Test
    fun aFailedRenameKeepsTheOldSafetyExport() = runTest {
        backup.import(backup.prepareImport(exportBytes().inputStream()))
        val old = backup.safetyExport.readBytes()
        val plan = backup.prepareImport(exportBytes().inputStream())
        val temp = File(base, "import-safety.zip.tmp")
        // A folder can't replace a file, so the rename fails (unless the old file is deleted first).
        t.onQuery = { sql -> if (sql == "SELECT * FROM photo" && temp.delete()) temp.mkdir() }

        backup.import(plan) // the data is replaced, so this is no failed restore

        assertTrue(backup.safetyExport.isFile)
        assertTrue(old.contentEquals(backup.safetyExport.readBytes()))
        assertTrue("kept for the next try", temp.exists())
    }

    /** SPEC 8.2: "Undo last restore" still goes back to before the first restore when a second one fails while unpacking. */
    @Test
    fun aRestoreThatFailsWhileUnpackingKeepsTheOldSafetyExport() = runTest {
        val (project, photo) = sampleData()
        val empty = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray())
        backup.import(backup.prepareImport(empty.inputStream())) // the wrong backup
        val tooLong = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray(), "photos/${"a".repeat(300)}.jpg" to image)
        assertTrue(runCatching { backup.import(backup.prepareImport(tooLong.inputStream())) }.exceptionOrNull() is IOException)
        assertFalse(File(base, "import-safety.zip.tmp").exists())

        backup.import(backup.prepareSafetyRestore())

        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** SPEC 8.2: the same when the marker can't be created, or is created but can't be forced to storage. */
    @Test
    fun aFailedMarkerLeavesNoFilesAndKeepsThePhotos() = runTest {
        val (project, photo) = sampleData()
        val before = t.photoFiles.file(photo).readBytes()
        val zip = exportBytes()
        val marker = File(base, "photo-swap.marker")
        suspend fun assertFailsCleanly() {
            val error = runCatching { backup.import(backup.prepareImport(zip.inputStream())) }.exceptionOrNull()
            assertTrue("expected an error, got $error", error is IOException && error !is BackupException)
            assertFalse(File(base, "photos.new").exists())
            assertFalse(marker.exists())
            backup.recoverPhotoSwap() // e.g. on the next start
            assertNotNull(t.projects.get(project))
            assertTrue(before.contentEquals(t.photoFiles.file(photo).readBytes()))
        }

        Files.createSymbolicLink(marker.toPath(), File(base, "missing/x").toPath()) // can't be written
        assertFailsCleanly()
        Files.deleteIfExists(marker.toPath())

        base.setReadable(false) // files can be created in the folder, but it can't be opened to sync it
        try {
            assertFailsCleanly()
        } finally {
            base.setReadable(true)
        }
    }

    /** Restores a photo whose file is gone, with a photo swap that fails: its only copy is then in `photos.new`. */
    private suspend fun restoreWithFailedSwap(): Pair<String, String> {
        val (project, photo) = sampleData()
        val zip = exportBytes()
        t.photoFiles.delete(photo)
        // photos.old can't be removed, so the current folder can't be moved aside.
        val locked = File(base, "photos.old/locked").apply { mkdirs() }
        File(locked, "x").writeText("x")
        locked.setWritable(false)
        val error = runCatching { backup.import(backup.prepareImport(zip.inputStream())) }.exceptionOrNull()
        locked.setWritable(true)
        assertEquals("Could not move photos aside", error?.message)
        assertTrue(File(base, "photos.new/$photo.jpg").exists())
        assertFalse(t.photoFiles.file(photo).exists())
        return project to photo
    }

    private fun photoNames(zip: ByteArray): Set<String> = ZipInputStream(zip.inputStream()).use { z ->
        generateSequence { z.nextEntry }.map { it.name }.filter { it.startsWith("photos/") }.toSet()
    }

    @Test
    fun aRestoreAfterAFailedSwapKeepsThePhotosInTheSafetyExport() = runTest {
        val (_, photo) = restoreWithFailedSwap()
        val empty = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray())

        backup.import(backup.prepareImport(empty.inputStream()))
        assertEquals(setOf("photos/$photo.jpg"), photoNames(backup.safetyExport.readBytes()))

        backup.import(backup.prepareSafetyRestore()) // "Undo last restore"
        assertTrue(t.photoFiles.file(photo).exists())
    }

    @Test
    fun anExportAfterAFailedSwapHasThePhotos() = runTest {
        val (_, photo) = restoreWithFailedSwap()
        assertEquals(setOf("photos/$photo.jpg"), photoNames(exportBytes()))
    }

    /** Photos added or deleted after the failed swap must not make the recovery take the restore for a rolled back one. */
    @Test
    fun aFailedSwapIsRecoveredAfterEdits() = runTest {
        val (project, photo) = restoreWithFailedSwap()
        val added = t.photos.add(PhotoOwner.PROJECT, project) { image.inputStream() }

        backup.recoverPhotoSwap()

        assertTrue(t.photoFiles.file(photo).exists())
        assertTrue(t.photoFiles.file(added).exists())
        for (left in listOf("photos.new", "photos.old", "photo-swap.marker")) assertFalse(left, File(base, left).exists())
    }

    @Test
    fun aRestoreStopsWhileAFailedSwapCantBeRecovered() = runTest {
        val (project, photo) = restoreWithFailedSwap()
        val safety = backup.safetyExport.readBytes()
        val empty = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray())
        t.photoFiles.dir.setWritable(false)
        val error = runCatching { backup.import(backup.prepareImport(empty.inputStream())) }.exceptionOrNull()
        t.photoFiles.dir.setWritable(true)

        assertTrue("expected an error, got $error", error is IOException)
        assertNotNull(t.projects.get(project))
        assertTrue(File(base, "photos.new/$photo.jpg").exists())
        assertTrue(File(base, "photo-swap.marker").exists())
        assertTrue(safety.contentEquals(backup.safetyExport.readBytes()))
        assertFalse(File(base, "import-safety.zip.tmp").exists())

        backup.recoverPhotoSwap() // e.g. on the next start
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** The recovery on start may meet the one of a backup job: the second waits, so they never move the same files. */
    @Test
    fun aSecondRecoveryWaitsForTheFirst() = runTest {
        val (_, photo) = restoreWithFailedSwap()
        var second: Job? = null
        var tried = false
        var secondFinished = false
        t.onQuery = { sql ->
            if (sql == "SELECT id FROM photo" && !tried) { // the first recovery is halfway
                tried = true
                second = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) { backup.recoverPhotoSwap() } // returns once it waits or is done
                secondFinished = second!!.isCompleted
            }
        }

        backup.recoverPhotoSwap()

        assertTrue(tried)
        second!!.join()
        assertFalse("the second recovery ran during the first", secondFinished)
        assertTrue(t.photoFiles.file(photo).exists())
    }

    @Test
    fun crashMidSwapIsCompleted() = runTest {
        val (_, photo) = sampleData()
        // DB committed with these photos; "photos" was already moved to photos.old, photos.new not yet renamed.
        val photosNew = File(base, "photos.new").apply { mkdirs() }
        t.photoFiles.file(photo).copyTo(File(photosNew, "$photo.jpg"))
        t.photoFiles.dir.renameTo(File(base, "photos.old"))
        File(base, "photo-swap.marker").writeText(photo)

        backup.recoverPhotoSwap()

        assertTrue(t.photoFiles.file(photo).exists())
        assertFalse(File(base, "photos.old").exists())
        assertFalse(photosNew.exists())
    }

    @Test
    fun onlyOneBackupJobRunsAtATime() = runTest {
        val ran = backup.exclusive {
            assertTrue(backup.busy.value)
            assertFalse("a second job must not start while one runs", backup.exclusive {})
        }
        assertTrue(ran)
        assertFalse(backup.busy.value)
        // A failed job frees the slot too.
        runCatching { backup.exclusive { throw IOException("disk full") } }
        assertTrue(backup.exclusive {})
    }

    @Test
    fun failedAutoBackupLeavesNoPartialFile() = runTest {
        val folder = object : BackupFolder {
            val files = mutableListOf<String>()
            override fun isAccessible() = true
            override fun list() = files.toList()
            override fun create(name: String): OutputStream {
                files += name
                return object : OutputStream() { override fun write(b: Int) = throw IOException("disk full") }
            }
            override fun delete(name: String) { files -= name }
        }
        val error = runCatching { AutoBackup(backup, settings).run(folder, LocalDateTime.of(2026, 3, 1, 8, 0)) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(emptyList<String>(), folder.files)
    }

    private val importCopy get() = File(base, "cache/import-pending.zip")

    /** SPEC 8.2: the copy of the picked file is as large as the backup, so it stays only while it is needed. */
    @Test
    fun theCopyOfTheZipGoesWhenCopyingFailsOrTheFileIsRejected() = runTest {
        val zip = exportBytes()
        val breaksOff = object : java.io.InputStream() {
            private val source = zip.inputStream()
            override fun read() = source.read().also { if (source.available() < zip.size / 2) throw IOException("disk full") }
        }
        assertTrue(runCatching { backup.prepareImport(breaksOff) }.exceptionOrNull() is IOException)
        assertFalse("after a failed copy", importCopy.exists())

        assertRejected(BackupException.Reason.NOT_A_BACKUP, zipOf("hello.txt" to ByteArray(10)))
        assertFalse("after a rejected file", importCopy.exists())
    }

    @Test
    fun theCopyOfTheZipGoesOnCancelAndAfterTheRestore() = runTest {
        val (_, photo) = sampleData()
        val zip = exportBytes()
        backup.pendingImport.value = backup.prepareImport(zip.inputStream())
        assertTrue("the dialog needs it", importCopy.exists())
        backup.cancelImport()
        assertFalse("after Cancel", importCopy.exists())
        assertEquals(null, backup.pendingImport.value)

        val confirmed = backup.prepareImport(zip.inputStream())
        backup.cancelImport() // e.g. a late dismiss after "Replace"
        backup.import(confirmed)
        assertFalse("after a restore", importCopy.exists())

        t.photoFiles.delete(photo)
        val tooLong = zipOf("backup.json" to """{"format":1,"tables":{}}""".toByteArray(), "photos/${"a".repeat(300)}.jpg" to image)
        assertTrue(runCatching { backup.import(backup.prepareImport(tooLong.inputStream())) }.exceptionOrNull() is IOException)
        assertFalse("after a failed restore", importCopy.exists())
    }

    /** SPEC 8.2: what a restore killed in the safety export or while extracting leaves goes on the next start. */
    @Test
    fun theStartRemovesWhatAKilledRestoreLeft() = runTest {
        val (_, photo) = sampleData()
        backup.import(backup.prepareImport(exportBytes().inputStream())) // for a safety export
        val left = listOf(importCopy, File(base, "import-safety.zip.tmp"), File(base, "photos.new/x.jpg"))
        left.forEach { it.parentFile!!.mkdirs(); it.writeText("x") }

        // As on the next start: a new process, so a new repository.
        BackupRepository(t.db, t.photoFiles, base, File(base, "cache"), t.time, "test", settings).removeLeftovers()

        left.forEach { assertFalse(it.name, it.exists()) }
        assertFalse(File(base, "photos.new").exists())
        assertTrue(t.photoFiles.file(photo).exists())
        assertTrue(backup.safetyExport.exists())
    }

    @Test
    fun theStartKeepsPhotosThatAnUnfinishedSwapNeeds() = runTest {
        val (_, photo) = restoreWithFailedSwap()
        backup.removeLeftovers()
        assertTrue(File(base, "photos.new/$photo.jpg").exists())
        assertTrue(File(base, "photo-swap.marker").exists())
        backup.recoverPhotoSwap()
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** The cleanup on start may meet a restore: it waits for a running one and keeps the copy for a confirmed one. */
    @Test
    fun theCleanupOnStartKeepsTheFilesOfARestore() = runTest {
        val (project, photo) = sampleData()
        val plan = backup.prepareImport(exportBytes().inputStream())
        t.projects.delete(project)
        backup.removeLeftovers()
        assertTrue("the restore still needs the copy", plan.file.exists())

        var cleanup: Job? = null
        var tried = false
        var finished = false
        t.onQuery = { sql ->
            if (sql == "SELECT * FROM photo" && !tried) { // the safety export is being written
                tried = true
                cleanup = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) { backup.removeLeftovers() } // returns once it waits or is done
                finished = cleanup!!.isCompleted
            }
        }
        assertTrue(backup.exclusive { backup.import(plan) })
        assertTrue(tried)
        cleanup!!.join()
        assertFalse("the cleanup ran during the restore", finished)
        assertNotNull(t.projects.get(project))
        assertTrue(t.photoFiles.file(photo).exists())
    }

    /** SQLite then rolls back by itself, so Android's own rollback fails and must not hide the cause. */
    @Test
    fun aStorageThatFillsUpWhileTheTablesAreReplacedIsNamed() = runTest {
        val project = t.projects.create("Shirt")
        val root = ZipInputStream(exportBytes().inputStream()).use { z ->
            z.nextEntry
            Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject
        }
        val tables = root.getValue("tables").jsonObject
        val row = tables.getValue("project").jsonArray.single().jsonObject
        val many = JsonArray((1..3_000).map { JsonObject(row + ("id" to JsonPrimitive("p$it"))) })
        val big = JsonObject(root + ("tables" to JsonObject(tables + ("project" to many))))
        val plan = backup.prepareImport(zipOf("backup.json" to big.toString().toByteArray()).inputStream())
        // SQLite never goes below the current size.
        t.db.openHelper.writableDatabase.query("PRAGMA max_page_count = 1").use { it.moveToFirst() }

        val failure = runCatching { backup.import(plan) }.exceptionOrNull()

        assertTrue("$failure, cause ${failure?.cause}", failure!!.isStorageFull())
        assertNotNull(t.projects.get(project))
        assertEquals(1, t.count("project"))
    }

    /** Android may notice a full storage only when a written file is forced to it. */
    @Test
    fun aFullStorageIsNamedWhenForcingAFileToStorageFails() = runTest {
        val (project, _) = sampleData()
        val plan = backup.prepareImport(exportBytes().inputStream())
        ShadowStorage.fsyncError = OsConstants.ENOSPC

        val failure = try {
            runCatching { backup.import(plan) }.exceptionOrNull()
        } finally {
            ShadowStorage.fsyncError = 0
        }

        assertTrue("$failure", failure is IOException && failure.isStorageFull())
        assertNotNull(t.projects.get(project))
    }

    /**
     * SPEC 8.2: writing into a shared folder succeeds on a full storage, only forcing the file to it fails. Without that
     * check a cut-off file counted as a backup.
     */
    @Test
    fun anAutomaticBackupThatDoesNotReachTheStorageIsRemovedAndNamesIt() = runTest {
        sampleData()
        val files = FakeFolder()
        val folder = object : BackupFolder by files {
            override fun create(name: String): OutputStream { files.create(name); return File.createTempFile("auto", ".zip").apply { deleteOnExit() }.outputStream() }
        }
        suspend fun run(fsyncError: Int): Throwable? = try {
            ShadowStorage.fsyncError = fsyncError
            runCatching { AutoBackup(backup, settings).run(folder, LocalDateTime.of(2026, 2, 1, 9, 30, 0)) }.exceptionOrNull()
        } finally {
            ShadowStorage.fsyncError = 0
        }

        val failure = run(OsConstants.ENOSPC)
        assertEquals("$failure", AutoBackup.ERROR_STORAGE_FULL, (failure as? Exception)?.let(AutoBackup::errorCode))
        assertEquals(emptyList<String>(), files.files)

        assertEquals(AutoBackup.ERROR_FAILED, (run(OsConstants.EIO) as? Exception)?.let(AutoBackup::errorCode))
        assertEquals(emptyList<String>(), files.files)

        assertEquals(null, run(OsConstants.EINVAL)) // a pipe to a cloud app can't be forced; the backup counts
        assertEquals(1, files.files.size)
    }

    /** SPEC 8.2: a full storage is told apart by its cause, also inside the error of a failed commit. */
    @Test
    fun aFullStorageIsRecognisedByItsCause() {
        val enospc = IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))
        assertTrue(enospc.isStorageFull())
        assertTrue(BackupException(BackupException.Reason.NOT_A_BACKUP, "commit", SQLiteFullException()).isStorageFull())
        assertFalse(IOException("write failed", ErrnoException("write", OsConstants.EIO)).isStorageFull())
        assertFalse(BackupException(BackupException.Reason.NOT_A_BACKUP, "commit", IOException("x")).isStorageFull())
    }

    private suspend fun assertRejected(reason: BackupException.Reason, file: File) {
        val projectsBefore = t.count("project")
        val error = runCatching { backup.prepareImport(file.inputStream()) }.exceptionOrNull()
        assertTrue("expected $reason, got $error", error is BackupException && error.reason == reason)
        assertEquals(projectsBefore, t.count("project"))
    }

    @Test
    fun rejectsBadZipsWithoutTouchingData() = runTest {
        sampleData()
        val good = exportBytes()
        val json = ZipInputStream(good.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "backup.json" }; z.readBytes() }

        assertRejected(BackupException.Reason.NOT_A_BACKUP, File(base, "junk.zip").apply { writeText("not a zip at all") })
        assertRejected(BackupException.Reason.NOT_A_BACKUP, zipOf("other.txt" to "x".toByteArray()))
        // ZipOutputStream refuses duplicate names: write "backup.jsoX" and patch the name bytes (same length).
        val duplicate = zipOf("backup.json" to json, "backup.jsoX" to json).apply {
            writeBytes(String(readBytes(), Charsets.ISO_8859_1).replace("backup.jsoX", "backup.json").toByteArray(Charsets.ISO_8859_1))
        }
        assertRejected(BackupException.Reason.NOT_A_BACKUP, duplicate)
        val newer = json.decodeToString().replaceFirst("\"format\":${BackupRepository.FORMAT}", "\"format\":99").toByteArray()
        assertRejected(BackupException.Reason.NEWER_FORMAT, zipOf("backup.json" to newer))
    }

    @Test
    fun zipSlipEntriesAreIgnored() = runTest {
        sampleData()
        val json = ZipInputStream(exportBytes().inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "backup.json" }; z.readBytes() }
        val evil = zipOf("backup.json" to json, "../evil.jpg" to byteArrayOf(1), "photos/../../evil.jpg" to byteArrayOf(1), "photos/a/b.jpg" to byteArrayOf(1))

        backup.import(backup.prepareImport(evil.inputStream()))

        assertEquals(1, t.count("project"))
        val written = base.parentFile!!.walk().filter { it.name == "evil.jpg" || it.name == "b.jpg" }.toList()
        assertEquals(emptyList<File>(), written)
    }

    @Test
    fun interruptedSwapIsCompletedWhenImportCommitted() = runTest {
        val (_, photo) = sampleData()
        // Simulate a crash after the DB commit: imported photos still in photos.new, old folder in place.
        val photosNew = File(base, "photos.new").apply { mkdirs() }
        t.photoFiles.file(photo).copyTo(File(photosNew, "$photo.jpg"))
        t.photoFiles.delete(photo)
        File(base, "photo-swap.marker").writeText(photo)

        backup.recoverPhotoSwap()

        assertTrue(t.photoFiles.file(photo).exists())
        assertFalse(photosNew.exists())
        assertFalse(File(base, "photo-swap.marker").exists())
    }

    @Test
    fun interruptedSwapIsRolledBackWhenImportDidNotCommit() = runTest {
        val (_, photo) = sampleData()
        // Crash before the commit: photos.new holds another backup's photos, the DB still has the old data.
        val photosNew = File(base, "photos.new").apply { mkdirs() }
        File(photosNew, "someone-else.jpg").writeBytes(image)
        File(base, "photo-swap.marker").writeText("someone-else")

        backup.recoverPhotoSwap()

        assertTrue(t.photoFiles.file(photo).exists())
        assertFalse(photosNew.exists())
        assertEquals(1, t.photos.observe(PhotoOwner.PROJECT, with(t) { t.projects.observeAllOnce() }.single()).first().size)
    }

    private class FakeFolder(var accessible: Boolean = true, names: List<String> = emptyList()) : BackupFolder {
        val files = names.toMutableList()
        override fun isAccessible() = accessible
        override fun list() = files.toList()
        override fun create(name: String): OutputStream { files += name; return ByteArrayOutputStream() }
        override fun delete(name: String) { files -= name }
    }

    @Test
    fun autoBackupKeepsNewestFiveAndTouchesNothingElse() = runTest {
        val old = (1..6).map { "thimbly-auto-2026-01-0$it-120000.zip" }
        val folder = FakeFolder(names = old + listOf("holiday.jpg", "thimbly-backup-2026-01-01-120000.zip", "thimbly-auto-notes.txt"))

        AutoBackup(backup, settings).run(folder, LocalDateTime.of(2026, 2, 1, 9, 30, 0))

        val autos = folder.files.filter { it.startsWith("thimbly-auto-2026") }.sorted()
        assertEquals(listOf("thimbly-auto-2026-01-03-120000.zip", "thimbly-auto-2026-01-04-120000.zip", "thimbly-auto-2026-01-05-120000.zip",
            "thimbly-auto-2026-01-06-120000.zip", "thimbly-auto-2026-02-01-093000.zip"), autos)
        assertTrue(folder.files.containsAll(listOf("holiday.jpg", "thimbly-backup-2026-01-01-120000.zip", "thimbly-auto-notes.txt")))
    }

    /** SPEC 8.2: Android kills the app while a backup is written, so nothing cleans up; the file has the newest name but one. */
    @Test
    fun anAutoBackupCutOffByAndroidIsRemovedAndNeverCounts() = runTest {
        val good = (1..5).map { "thimbly-auto-2026-01-0$it-120000.zip" }
        val cutOff = "thimbly-auto-2026-01-08-120000.zip"
        for (deletable in listOf(true, false)) {
            val files = FakeFolder(names = good)
            val folder = object : BackupFolder by files {
                override fun delete(name: String) = if (deletable || name != cutOff) files.delete(name) else throw IOException("refused")
            }
            val killed = object : BackupFolder by folder {
                override fun create(name: String) = files.create(name).also { throw IOException("killed") }
                override fun delete(name: String) = throw IOException("killed")
            }
            runCatching { AutoBackup(backup, settings).run(killed, LocalDateTime.of(2026, 1, 8, 12, 0, 0)) }
            assertEquals(good + cutOff, files.files)

            AutoBackup(backup, settings).run(folder, LocalDateTime.of(2026, 1, 15, 12, 0, 0))

            val kept = good.drop(1) + "thimbly-auto-2026-01-15-120000.zip"
            assertEquals(if (deletable) kept else (kept + cutOff).sorted(), files.files.sorted())
        }
    }

    /** Settings for the automatic backup alone; [onWrite] gets the number of each write and may fail it. */
    private inner class FlakyStore(
        private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = settingsScope) { File(base, "auto.preferences_pb") },
        private val onWrite: (Int) -> Unit,
    ) : DataStore<Preferences> by store {
        private var writes = 0
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            onWrite(++writes)
            return store.updateData(transform)
        }
    }

    private val oldAuto = "thimbly-auto-2026-01-08-120000.zip"
    private val newAuto = "thimbly-auto-2026-01-15-120000.zip"
    private val newAutoTime = LocalDateTime.of(2026, 1, 15, 12, 0, 0)

    /** SPEC 8.2: killed between completing the zip and clearing its note, so the only backup looks cut off. */
    @Test
    fun aNotedAutoBackupStaysUntilANewOneIsComplete() = runTest {
        settings.noteBackupUnfinished(oldAuto, true)
        val files = FakeFolder(names = listOf(oldAuto))
        val full = object : BackupFolder by files {
            override fun create(name: String): OutputStream = throw IOException("full")
        }
        assertTrue(runCatching { AutoBackup(backup, settings).run(full, newAutoTime) }.isFailure)
        assertEquals(listOf(oldAuto), files.files)

        AutoBackup(backup, settings).run(files, newAutoTime)
        assertEquals(listOf(newAuto), files.files)
    }

    @Test
    fun aCompleteAutoBackupStaysIfItsNoteCannotBeCleared() = runTest {
        val files = FakeFolder()
        val flaky = SettingsRepository(FlakyStore { if (it == 2) throw IOException("full") })
        runCatching { AutoBackup(backup, flaky).run(files, newAutoTime) }
        assertEquals(listOf(newAuto), files.files)
    }

    @Test
    fun aCompleteAutoBackupStaysIfItsJobIsStoppedWhileTheNoteIsCleared() = runTest {
        val files = FakeFolder()
        lateinit var job: Job
        val flaky = SettingsRepository(FlakyStore { if (it == 2) job.cancel() })
        job = launch(start = CoroutineStart.LAZY) { AutoBackup(backup, flaky).run(files, newAutoTime) }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf(newAuto), files.files)
        assertEquals(emptySet<String>(), flaky.unfinishedBackups.first())
    }

    @Test
    fun anAutoBackupIsMadeEvenIfItsNoteCannotBeWritten() = runTest {
        val files = FakeFolder()
        runCatching { AutoBackup(backup, SettingsRepository(FlakyStore { throw IOException("full") })).run(files, newAutoTime) }
        assertEquals(listOf(newAuto), files.files)
    }

    @Test
    fun aJobStoppedWhileTheNoteIsWrittenStartsNoFile() = runTest {
        var created = false
        val folder = object : BackupFolder by FakeFolder() {
            override fun create(name: String): OutputStream { created = true; return ByteArrayOutputStream() }
        }
        lateinit var job: Job
        val flaky = SettingsRepository(FlakyStore { job.cancel() })
        job = launch(start = CoroutineStart.LAZY) { AutoBackup(backup, flaky).run(folder, newAutoTime) }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(created)
    }

    /** SPEC 8.2: the new backup is complete, so an old one that can't be deleted is no error. */
    @Test
    fun anOldAutoBackupThatCantBeDeletedIsNoFailure() = runTest {
        val old = (1..6).map { "thimbly-auto-2026-01-0$it-120000.zip" }
        val folder = object : BackupFolder by FakeFolder(names = old) {
            override fun delete(name: String) = throw IOException("refused")
        }
        AutoBackup(backup, settings).run(folder, LocalDateTime.of(2026, 2, 1, 9, 30, 0))
        assertTrue("thimbly-auto-2026-02-01-093000.zip" in folder.list())
    }

    @Test
    fun autoBackupReportsUnavailableFolder() = runTest {
        val error = runCatching { AutoBackup(backup, settings).run(FakeFolder(accessible = false), LocalDateTime.now()) }.exceptionOrNull()
        assertTrue(error is IOException && error.message == AutoBackup.ERROR_FOLDER)
    }
}
