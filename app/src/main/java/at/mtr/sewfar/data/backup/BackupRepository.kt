package at.mtr.sewfar.data.backup

import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteFullException
import android.system.ErrnoException
import android.system.OsConstants
import androidx.room.withTransaction
import at.mtr.sewfar.data.SettingsRepository
import at.mtr.sewfar.data.TimeSource
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.data.db.damagedAt
import at.mtr.sewfar.data.db.damagedFiles
import at.mtr.sewfar.data.db.isLost
import at.mtr.sewfar.data.photos.PhotoFiles
import at.mtr.sewfar.data.syncToStorage
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.ProjectStatus
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

class BackupException(val reason: Reason, message: String, cause: Throwable? = null) : IOException(message, cause) {
    enum class Reason { NOT_A_BACKUP, NEWER_FORMAT, PROTOTYPE }
}

/** True if this error or one of its causes says that the storage is full (SPEC 8.2). */
fun Throwable.isStorageFull(): Boolean = generateSequence(this) { it.cause }
    .any { it is SQLiteFullException || it is ErrnoException && it.errno == OsConstants.ENOSPC }

/** A validated backup, ready to replace the current data (SPEC 8.2, import steps 1–3). */
data class ImportPlan(val file: File, val format: Int, val exportedAt: String, val counts: Map<String, Int>)

/** The only entries ever written to disk, so a zip slip (`../` in a name) can't escape `photos.new` (SPEC 8.2). */
private val PhotoEntry = Regex("""^photos/[A-Za-z0-9-]+\.jpg$""")

/**
 * Backup zip (SPEC 8): `backup.json` with the live rows of every table plus `deletion_log`, and `photos/<id>.jpg` for
 * every live photo, plus the settings (format 6). Rows still inside the Undo window are left out, as if already purged. Tables are copied column by
 * column, so the format follows the Room schema without per-entity code.
 */
class BackupRepository(
    private val db: SewFarDatabase,
    private val photoFiles: PhotoFiles,
    private val filesDir: File,
    private val cacheDir: File,
    private val time: TimeSource,
    private val appVersion: String,
    private val settings: SettingsRepository,
) {
    private val json = Json { prettyPrint = false }

    val safetyExport: File get() = File(filesDir, "import-safety.zip")
    private val safetyTemp get() = File(filesDir, "import-safety.zip.tmp")
    private val importCopy get() = File(cacheDir, "import-pending.zip")

    /** [importCopy] is from this process, so it may still be needed: for the confirm dialog or a restore that waits. */
    @Volatile private var ownsImportCopy = false

    private val photosNew get() = File(filesDir, "photos.new")
    private val photosOld get() = File(filesDir, "photos.old")
    private val swapMarker get() = File(filesDir, "photo-swap.marker")

    /** The recovery on start may meet the one of a backup job. */
    private val recovering = Mutex()

    private val running = MutableStateFlow(false)

    /** True while a backup job runs ([exclusive]); Settings shows progress and disables its buttons (SPEC 8.2). */
    val busy: StateFlow<Boolean> = running

    private val restoringNow = MutableStateFlow(false)

    /** True while [import] replaces the data; the app blocks all editing meanwhile, as edits would be lost (SPEC 8.2). */
    val restoring: StateFlow<Boolean> = restoringNow

    /** A validated backup waiting for "Replace all data?"; here so the dialog survives rotating and leaving Settings. */
    val pendingImport = MutableStateFlow<ImportPlan?>(null)

    /**
     * Runs [block] as the only backup job (export, share, restore, automatic backup), so two never share the temp
     * files and photo folders. Returns false without running [block] while another job runs.
     */
    suspend fun exclusive(block: suspend () -> Unit): Boolean {
        if (!running.compareAndSet(expect = false, update = true)) return false
        try {
            block()
        } finally {
            running.value = false
        }
        return true
    }

    // ---- Export (SPEC 8.1) ----

    /**
     * Writes a complete backup to [out]. Tables are read in one transaction, so the snapshot is consistent. Finishes an
     * interrupted photo swap first or throws, as the backup would miss the photos still in `photos.new`.
     */
    suspend fun export(out: OutputStream) = withContext(Dispatchers.IO) {
        recoverPhotoSwap()
        val tables = liveRows(
            db.withTransaction {
                val sql = db.openHelper.readableDatabase
                val rows = BackupTables.associateWith { table -> sql.query("SELECT * FROM $table").use { cursor -> JsonArray(cursor.rows()) } }
                rows + ("fabric" to withoutDeletedUse(rows.getValue("fabric"), SoftDeleter.usedByDeletedProjects(sql)))
            },
        )
        val livePhotoIds = livePhotoIds(JsonObject(tables))
        // An unreadable settings file must not block backups (and so restores): the backup then has no settings.
        val settingsJson = runCatching { settingsJson() }.getOrNull()
        val root = JsonObject(
            listOfNotNull(
                "format" to JsonPrimitive(FORMAT),
                "appVersion" to JsonPrimitive(appVersion),
                "exportedAt" to JsonPrimitive(Instant.ofEpochMilli(time.nowMillis()).toString()),
                "tables" to JsonObject(tables),
                settingsJson?.let { "settings" to it },
            ).toMap(),
        )
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY))
            zip.write(json.encodeToString(JsonObject.serializer(), root).toByteArray())
            zip.closeEntry()
            // Never change the compression level in here: on Android 11 to 13 (zlib 1.2.11) that corrupts the next photo.
            livePhotoIds.forEach { id ->
                val file = photoFiles.file(id)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry("$PHOTOS_DIR$id.jpg"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            zip.finish()
            zip.flush()
            out.syncToStorage()
        }
    }

    // ---- Import (SPEC 8.2) ----

    /**
     * Copies the zip from [input] to the cache and validates it (steps 1–2). Throws [BackupException] if it is not
     * importable; the current data is untouched. The copy stays only for a usable plan, until [cancelImport] or [import].
     */
    suspend fun prepareImport(input: InputStream): ImportPlan = withContext(Dispatchers.IO) {
        ownsImportCopy = true
        val file = importCopy
        try {
            input.use { source -> file.outputStream().use { source.copyTo(it) } }
            validate(file)
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    /** "Cancel" in "Replace all data?"; does nothing once the restore was confirmed. */
    fun cancelImport() {
        pendingImport.getAndUpdate { null }?.file?.delete()
    }

    /**
     * "Undo last restore" (SPEC 8.2): imports a copy of the safety export, so the normal import makes a new safety
     * export of the current data first and nothing is lost (Undo works like a toggle).
     */
    suspend fun prepareSafetyRestore(): ImportPlan {
        finishSafetyExport()
        return prepareImport(safetyExport.inputStream())
    }

    private fun validate(file: File): ImportPlan {
        var root: JsonObject? = null
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    if (entry.name == JSON_ENTRY) {
                        // Two backup.json entries could validate one and import the other.
                        if (root != null) throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Duplicate $JSON_ENTRY")
                        root = json.parseToJsonElement(zip.readBytes().decodeToString()).jsonObject
                    }
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Unreadable backup", e)
        }
        val backup = root ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP, "No $JSON_ENTRY")
        val format = backup["format"]?.jsonPrimitive?.intOrNull
            ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP, "No format")
        if (format > FORMAT) throw BackupException(BackupException.Reason.NEWER_FORMAT, "Format $format is newer than $FORMAT")
        val tables = backup["tables"] as? JsonObject ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP, "No tables")
        // Backups of the first prototype also say format 1 but have other tables; they can't be restored (SPEC 8.1).
        if (!BackupTables.containsAll(tables.keys)) {
            throw BackupException(BackupException.Reason.PROTOTYPE, "Unknown tables ${tables.keys - BackupTables.toSet()}")
        }
        // Photo rows without a file are accepted (the photo shows as missing), so one lost file never makes every
        // later backup unrestorable (SPEC 8.2).
        val counts = liveRows(tables).filterKeys { it in SoftDeleter.AllTables }.mapValues { (_, rows) -> rows.size }
        return ImportPlan(file, format, backup["exportedAt"]?.jsonPrimitive?.contentOrNull.orEmpty(), counts)
    }

    /**
     * Replaces all data with [plan] (steps 4–7): safety export, photos to `photos.new`, tables in one transaction,
     * then the new safety export in place of the old one ([finishSafetyExport]) and the photo folder swap. A swap that
     * a crash or an error interrupts is finished by [recoverPhotoSwap], on the next start or before the next export.
     * The copy of the zip is deleted either way.
     */
    suspend fun import(plan: ImportPlan) {
        restoringNow.value = true
        try {
            importData(plan)
        } finally {
            plan.file.delete()
            restoringNow.value = false
        }
    }

    private suspend fun importData(plan: ImportPlan) = withContext(Dispatchers.IO) {
        validate(plan.file) // the file could have changed since the confirm dialog
        val backup = readJson(plan.file)
        finishSafetyExport() // an earlier import's, before its file is written again
        syncDatabase() // or a power loss could bring its mark back, and the half-written file would count as finished

        try {
            // 4. Safety export of the current data, kept until the next import. It first finishes an earlier import's
            // photo swap, so photos.new holds nothing needed in step 5.
            safetyTemp.outputStream().use { export(it) } // also forces it to storage

            // 5. Extract photos.
            photosNew.deleteRecursively()
            photosNew.mkdirs()
            filesDir.syncToStorage() // no old marker may come back beside half-written photos
            ZipInputStream(plan.file.inputStream().buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    if (!entry.isDirectory && PhotoEntry.matches(entry.name)) {
                        File(photosNew, entry.name.removePrefix(PHOTOS_DIR)).apply { outputStream().use { zip.copyTo(it) } }.syncToStorage()
                    }
                }
            }

            // The marker makes recoverPhotoSwap sort out the photo folders after a crash. Photos, marker and safety
            // export must be on storage before the commit makes the database depend on them.
            try {
                swapMarker.writeText("")
                swapMarker.syncToStorage()
                photosNew.syncToStorage()
                filesDir.syncToStorage()
            } catch (e: Throwable) {
                swapMarker.delete() // this import's own, so photos.new is deleted below
                throw e
            }
        } catch (e: Throwable) {
            // E.g. storage full: the half-written files would keep it full.
            safetyTemp.delete()
            // With a marker, an earlier import's swap could not be finished and photos.new may hold the current photos.
            if (!swapMarker.exists()) photosNew.deleteRecursively()
            throw e
        }

        // 6. Replace the tables. Older backups also hold deleted rows; they are dropped as the purge would have.
        val tables = JsonObject(liveRows(backup["tables"] as JsonObject))
        try {
            replaceTables(tables, plan.format)
        } catch (e: Exception) {
            // Rolled back (e.g. a foreign key violation): the old data, photos and safety export stay.
            safetyTemp.delete()
            photosNew.deleteRecursively()
            swapMarker.delete()
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Backup data is inconsistent", e)
        }

        // The data is already replaced, so a failure here is no failed restore: it is tried again before the next use.
        runCatching { finishSafetyExport() }

        // 7. Swap the photo folders.
        finishSwap()

        // 8. The backup's settings; the safety export holds the previous ones (SPEC 8.1, 8.2). The data is already
        // restored, so a failure here keeps the old settings instead of reporting a failed restore.
        runCatching { applySettings(backup["settings"] as? JsonObject, plan.format) }
    }

    /**
     * Puts the new safety export in place of the old one if an import has replaced the tables, also after a crash in
     * between. The import's transaction sets SQLite's `application_id` (0 otherwise, part of no schema or backup), so
     * exactly then the new one holds the data from before the last restore. The move is one step: a kill never leaves none.
     * If a power loss brings the mark back after the move, there is no new one left to move, so nothing happens.
     */
    private suspend fun finishSafetyExport() = withContext(Dispatchers.IO) {
        val replaced = db.openHelper.readableDatabase.query("PRAGMA application_id").use { it.moveToFirst() && it.getInt(0) != 0 }
        if (!replaced) return@withContext
        syncDatabase() // or a power loss could undo the import but not the move
        if (safetyTemp.exists()) Files.move(safetyTemp.toPath(), safetyExport.toPath(), StandardCopyOption.ATOMIC_MOVE)
        filesDir.syncToStorage() // before the database forgets that the move was due
        db.damagedFiles().forEach { it.delete() } // the restore worked (SPEC 7)
        db.withTransaction { db.openHelper.writableDatabase.execSQL("PRAGMA application_id = 0") }
    }

    /**
     * Forces all commits so far to storage: in WAL mode a power loss can otherwise undo the last ones. Throws if a
     * long read or write is in the way. Not inside a transaction.
     */
    private fun syncDatabase() {
        val busy = db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { !it.moveToFirst() || it.getInt(0) != 0 }
        if (busy) throw IOException("Could not force the database to storage")
    }

    /**
     * On start: deletes what a killed restore left (SPEC 8.2), as a backup job of its own, after one that is running.
     * With a marker, `photos.new` may hold the only copy of a photo and is left to [recoverPhotoSwap].
     */
    suspend fun removeLeftovers() {
        val remove: suspend () -> Unit = {
            withContext(Dispatchers.IO) {
                finishSafetyExport()
                if (!ownsImportCopy) importCopy.delete()
                safetyTemp.delete()
                if (!swapMarker.exists()) photosNew.deleteRecursively()
            }
        }
        while (!exclusive(remove)) busy.first { !it }
    }

    /** The database was damaged and the app is still empty (SPEC 7). */
    val dataLost: Boolean get() = db.isLost()

    /** When the database was damaged, while its files are kept (SPEC 7). */
    val damagedAt: Long? get() = db.damagedAt()

    /** A photo swap is not finished, so photo files without a row may still be needed (SPEC 8.2). */
    val photoSwapPending: Boolean get() = swapMarker.exists()

    /**
     * Finishes a photo swap that a crash or an error interrupted (SPEC 8.2 step 7): each photo in the database gets its
     * file from `photos.new`, or from `photos.old` if it has none. So it doesn't matter whether the import committed or
     * what was edited since, and photos added since stay. Throws, with the marker and the files not yet moved in place,
     * if a file can't be moved or a power loss could still undo the import.
     */
    suspend fun recoverPhotoSwap() = withContext(Dispatchers.IO) {
        recovering.withLock {
            if (!swapMarker.exists()) return@withLock
            val photos = photoFiles.dir.apply { mkdirs() }
            val ids = db.openHelper.readableDatabase.query("SELECT id FROM photo").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            // A damaged database may hold the rows of the others, so they are kept too (SPEC 7).
            val others = if (db.damagedFiles().isEmpty()) emptyList() else listOf(photosNew, photosOld).flatMap { it.list().orEmpty().toList() }.map { it.removeSuffix(".jpg") }
            for (file in (ids + others).map(photoFiles::file)) {
                val source = File(photosNew, file.name).takeIf { it.exists() }
                    ?: File(photosOld, file.name).takeIf { it.exists() && !file.exists() } ?: continue
                if (!source.renameTo(file)) throw IOException("Could not move a photo in place")
            }
            photos.syncToStorage()
            filesDir.syncToStorage() // the photos are on storage before the other folders go
            syncDatabase()
            photosNew.deleteRecursively()
            photosOld.deleteRecursively()
            swapMarker.delete()
        }
    }

    private fun finishSwap() {
        val photos = photoFiles.dir
        if (photosNew.exists()) {
            photosOld.deleteRecursively()
            if (photos.exists() && !photos.renameTo(photosOld)) throw IOException("Could not move photos aside")
            if (!photosNew.renameTo(photos)) throw IOException("Could not move imported photos in place")
            filesDir.syncToStorage() // the swap is on storage before the old photos go
        }
        // The restore is done, but a power loss could still undo it: recoverPhotoSwap removes the old photos later.
        if (runCatching { syncDatabase() }.isFailure) return
        photosOld.deleteRecursively()
        swapMarker.delete()
    }

    /**
     * [withTransaction] that also checks the foreign keys, but throws the error of [block] itself: on a full storage SQLite rolls back on its own, so
     * Android's rollback fails too and its error would hide the cause.
     */
    private suspend fun transaction(block: suspend () -> Unit) {
        var cause: Throwable? = null
        try {
            db.withTransaction {
                try {
                    block()
                    // Checked here, as Android leaves the transaction open if the commit itself fails on one.
                    val broken = db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.moveToFirst() }
                    if (broken) throw SQLiteConstraintException("Foreign key without a row")
                } catch (e: Throwable) {
                    cause = e
                    throw e
                }
            }
        } catch (e: Throwable) {
            throw cause ?: e
        }
    }

    private suspend fun replaceTables(tables: JsonObject, format: Int) {
        transaction {
            val sql = db.openHelper.writableDatabase
            // Rows arrive in any order; foreign keys are checked at commit (SPEC 8).
            sql.execSQL("PRAGMA defer_foreign_keys = ON")
            sql.execSQL("PRAGMA application_id = 1") // for finishSafetyExport
            BackupTables.forEach { sql.execSQL("DELETE FROM $it") }
            for (table in BackupTables) {
                val columns = sql.query("PRAGMA table_info($table)").use { c ->
                    val name = c.getColumnIndexOrThrow("name")
                    buildSet { while (c.moveToNext()) add(c.getString(name)) }
                }
                tables[table]?.jsonArray?.forEach { row ->
                    val values = row.jsonObject.filterKeys { it in columns }
                    if (values.isEmpty()) return@forEach
                    val names = values.keys.toList()
                    sql.execSQL(
                        "INSERT INTO $table (${names.joinToString()}) VALUES (${names.joinToString { "?" }})",
                        names.map { values.getValue(it).toSqlValue() }.toTypedArray(),
                    )
                }
            }
            db.projectDao().foldLearnedIntoNotes(time.nowMillis())
            db.projectDao().foldFabricIntoNotes(time.nowMillis())
            if (format < 7) sql.execSQL(SewFarDatabase.COPY_PROJECT_SIZE_TO_PATTERNS) // like the schema 6 migration
            SewFarDatabase.SORT_FABRIC_TYPES.forEach(sql::execSQL) // like the schema 10 migration, whatever the format
        }
    }

    /** Every choice of SPEC 9 and the collapsed sections; not the automatic backup's folder (bound to the phone). */
    private suspend fun settingsJson(): JsonObject = JsonObject(
        buildMap {
            put("dynamicColor", JsonPrimitive(settings.dynamicColor.first()))
            put("currency", JsonPrimitive(settings.currency.first())) // null = the phone's currency
            put("units", JsonPrimitive(settings.units.first()?.name)) // null = by the phone's region
            put("trackTime", JsonPrimitive(settings.trackTime.first()))
            put("finePhotos", JsonPrimitive(settings.finePhotos.first()))
            put("collapsedSections", JsonArray(settings.collapsedSections.first().sortedBy { it.ordinal }.map { JsonPrimitive(it.name) }))
        },
    )

    /** A missing or unreadable value keeps the current one; no `settings` at all (formats 1–5) changes nothing but the units. */
    private suspend fun applySettings(values: JsonObject?, format: Int) {
        if (format < 13) settings.keepMetric() // the app that wrote it was metric only (SPEC 8.1)
        if (values == null) return
        fun flag(key: String) = (values[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
        val currencyValue = values["currency"]
        val currency = (currencyValue as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { code -> runCatching { java.util.Currency.getInstance(code) }.isSuccess }
        if (currencyValue is JsonNull) settings.clearCurrency() // back to the phone's, e.g. "Undo last restore"
        val units = values["units"]
        if (units is JsonNull) settings.setUnits(null)
        else LengthUnits.entries.firstOrNull { it.name == (units as? JsonPrimitive)?.contentOrNull }?.let { settings.setUnits(it) }
        val collapsed = (values["collapsedSections"] as? JsonArray)?.mapNotNull { name ->
            ProjectStatus.entries.firstOrNull { it.name == (name as? JsonPrimitive)?.contentOrNull }
        }?.toSet()?.let { if (format < 13) it + ProjectStatus.ABANDONED else it } // older backups don't know that section
        settings.restore(flag("dynamicColor"), currency, flag("trackTime"), flag("finePhotos"), collapsed)
    }

    /** Fabric rows less what deleted projects used (SPEC 8.1): their links are left out of a backup, as after the purge. */
    private fun withoutDeletedUse(fabrics: JsonArray, used: Map<String, Double>) = JsonArray(
        fabrics.map { row ->
            val fabric = row.jsonObject
            val gone = used[fabric.getValue("id").jsonPrimitive.content]
            val amount = fabric.getValue("amountCm").jsonPrimitive.doubleOrNull
            if (gone == null || amount == null) fabric else JsonObject(fabric + ("amountCm" to JsonPrimitive(amount - gone)))
        },
    )

    private fun livePhotoIds(tables: JsonObject): List<String> = tables["photo"]?.jsonArray.orEmpty().mapNotNull { row ->
        val obj = row.jsonObject
        obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { (obj["deletedAt"] ?: JsonNull) is JsonNull }
    }

    /**
     * What a backup holds: the live rows, minus rows whose cascade parent is not live, with detached references to
     * rows not kept cleared (SoftDeleter.Cascade / Detach, the same rules as the purge). Parents come first in
     * AllTables, so each table is filtered against its already filtered parents. `deletion_log` passes unchanged.
     */
    private fun liveRows(tables: Map<String, JsonElement>): Map<String, JsonArray> {
        val kept = linkedMapOf<String, JsonArray>()
        val keptIds = mutableMapOf<String, Set<String>>()
        fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
        for (table in SoftDeleter.AllTables) {
            val rows = tables[table]?.jsonArray.orEmpty().map { it.jsonObject }
                .filter { (it["deletedAt"] ?: JsonNull) is JsonNull }
                .filter { row ->
                    SoftDeleter.Cascade.all { (parent, refs) ->
                        refs.filter { it.table == table && (it.ownerType == null || it.ownerType == row.text("ownerType")) }
                            .all { ref -> row.text(ref.column) in keptIds[parent].orEmpty() }
                    }
                }
                .map { row ->
                    SoftDeleter.Detach.entries.fold(row) { acc, (parent, refs) ->
                        refs.filter { it.table == table }.fold(acc) { r, ref ->
                            val value = r.text(ref.column)
                            if (value == null || value in keptIds[parent].orEmpty()) r else JsonObject(r + (ref.column to JsonNull))
                        }
                    }
                }
            kept[table] = JsonArray(rows)
            keptIds[table] = rows.mapNotNull { it.text("id") }.toSet()
        }
        kept[LogTable] = tables[LogTable]?.jsonArray ?: JsonArray(emptyList())
        return kept
    }

    private fun readJson(file: File): JsonObject = ZipInputStream(file.inputStream().buffered()).use { zip ->
        generateSequence { zip.nextEntry }.first { it.name == JSON_ENTRY }
        json.parseToJsonElement(zip.readBytes().decodeToString()).jsonObject
    }

    private fun Cursor.rows(): List<JsonElement> = buildList {
        while (moveToNext()) {
            add(JsonObject((0 until columnCount).associate { i -> getColumnName(i) to cell(i) }))
        }
    }

    private fun Cursor.cell(i: Int): JsonElement = when (getType(i)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull
        Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(getLong(i))
        Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(getDouble(i))
        else -> JsonPrimitive(getString(i))
    }

    private fun JsonElement.toSqlValue(): Any? {
        if (this is JsonNull) return null
        val p = jsonPrimitive
        return when {
            p.isString -> p.content
            p.longOrNull != null -> p.longOrNull
            p.doubleOrNull != null -> p.doubleOrNull
            p.booleanOrNull != null -> if (p.booleanOrNull == true) 1L else 0L
            else -> p.content
        }
    }

    companion object {
        /** Backup format version; newer apps must read every older format. SPEC 8.1 says what each one added. */
        const val FORMAT = 13
        private const val LogTable = "deletion_log"

        /** Tables in a backup, in restore order. */
        private val BackupTables = SoftDeleter.AllTables + LogTable
        const val JSON_ENTRY = "backup.json"
        const val PHOTOS_DIR = "photos/"

        /** `thimbly-backup-YYYY-MM-DD-HHmmss.zip` / `thimbly-auto-…` (SPEC 8.2). */
        fun fileName(prefix: String, at: java.time.LocalDateTime): String =
            "$prefix-" + at.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".zip"
    }
}
