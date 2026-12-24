package at.mtr.sewfar.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import kotlinx.coroutines.flow.Flow

// Reads return live rows only (deletedAt IS NULL) unless the name says otherwise ("Any").

/** A project linked to a pattern, person, setup or fabric, for "Used in" lists; [usedCm] (used or planned) only for a fabric (SPEC 4.4). */
data class ProjectRef(val id: String, val name: String, val status: ProjectStatus, val coverPhotoId: String?, val usedCm: Int?)

/**
 * Whether link `pf` counts as used by its project `p` (SPEC 4.4, 6): once the project isn't Planned, also when the link was
 * deleted together with it (the same stamp), but not one removed from it.
 */
internal const val CountsAsUsed = "p.status != 'PLANNED' AND (pf.deletedAt IS NULL OR pf.deletedAt = p.deletedAt)"

/**
 * Columns `usedTotalCm` and `plannedTotalCm` of fabric `f` (SPEC 4.4): the amounts its projects used, and those of its live
 * Planned projects; links without an amount count 0. What is left is computed from them, never stored.
 */
private const val FabricTotals = "(SELECT COALESCE(SUM(pf.usedCm), 0) FROM project_fabric pf JOIN project p ON p.id = pf.projectId " +
    "WHERE pf.fabricId = f.id AND $CountsAsUsed) AS usedTotalCm, " +
    "(SELECT COALESCE(SUM(pf.usedCm), 0) FROM project_fabric pf JOIN project p ON p.id = pf.projectId " +
    "WHERE pf.fabricId = f.id AND p.status = 'PLANNED' AND pf.deletedAt IS NULL AND p.deletedAt IS NULL) AS plannedTotalCm"

/** A fabric with what its projects used and plan to use (SPEC 4.4). */
data class FabricWithUse(@androidx.room.Embedded val fabric: FabricEntity, val usedTotalCm: Int, val plannedTotalCm: Int) {
    /** Null while the amount is not known. */
    val remainingCm: Int? get() = fabric.amountCm?.minus(usedTotalCm)
    val usedUp: Boolean get() = remainingCm?.let { it <= 0 } ?: false
}

/**
 * A fabric linked to a project (SPEC 3.2), with its remaining amount for the row and the dialog's hint. [usedCm] is only
 * [planned] while the project is Planned.
 */
data class LinkedFabric(
    val linkId: String, val fabricId: String, val name: String, val type: at.mtr.sewfar.domain.FabricType?, val material: at.mtr.sewfar.domain.FabricMaterial?, val colour: String,
    val print: String, val usedCm: Int?, val planned: Boolean, val amountCm: Int?, val usedTotalCm: Int, val plannedTotalCm: Int,
    /** For the project sheet (SPEC 3.6). */
    val composition: String = "", val weightGsm: Int? = null, val widthCm: Int? = null,
    /** Null = a fabric, else a notion with its [size] (SPEC 4.5). */
    val notionKind: at.mtr.sewfar.domain.NotionKind? = null, val size: String = "",
) {
    val remainingCm: Int? get() = amountCm?.minus(usedTotalCm)

    /**
     * What would be left with [used] in place of this link's saved amount (the dialog's live hint); in a Planned project
     * everything planned is taken off too, so it shows whether the fabric is enough for all plans.
     */
    fun remainingWith(used: Int?): Int? = remainingCm?.let { it - (if (planned) plannedTotalCm else 0) + (usedCm ?: 0) - (used ?: 0) }
}

/** What the list's search finds of a linked fabric (SPEC 3.1): its name, type, material, colours and print, or a notion's kind and size. */
data class ProjectFabricName(
    val projectId: String, val name: String, val type: at.mtr.sewfar.domain.FabricType?, val material: at.mtr.sewfar.domain.FabricMaterial?, val colour: String, val print: String,
    val notionKind: at.mtr.sewfar.domain.NotionKind?, val size: String,
)

/**
 * Column `coverPhotoId` of project `p` for "Used in" (SPEC 3.5, same rule as `coverOf`): the pinned photo if it still
 * exists, else the newest one.
 */
private const val ProjectCover = "COALESCE(" +
    "(SELECT ph.id FROM photo ph WHERE ph.id = p.coverPhotoId AND ph.ownerType = 'PROJECT' AND ph.ownerId = p.id AND ph.deletedAt IS NULL), " +
    "(SELECT ph.id FROM photo ph WHERE ph.ownerType = 'PROJECT' AND ph.ownerId = p.id AND ph.deletedAt IS NULL ORDER BY ph.sortOrder DESC LIMIT 1)" +
    ") AS coverPhotoId"

/** The one running timer (SPEC 3.3), for its notification. */
data class RunningTimer(val projectId: String, val name: String, val startedAt: Long)

/** A photo of a project that uses a pattern (SPEC 4.1, gallery). */
data class ProjectPhoto(val photoId: String, val projectId: String, val projectName: String)

/** A pattern linked to a project. */
data class LinkedPattern(
    val linkId: String, val patternId: String, val name: String, val designer: String, val garmentType: at.mtr.sewfar.domain.GarmentType?,
    /** This project's size and adjustments for the pattern (SPEC 3.2). */
    val size: String = "", val adjustments: String = "",
    /** The pattern's link, for the project sheet (SPEC 3.6). */
    val url: String = "",
)

data class ProjectPatternName(val projectId: String, val name: String, val size: String = "", val adjustments: String = "")

/** A tag on a project. */
data class LinkedTag(val linkId: String, val name: String)

data class ProjectTagName(val projectId: String, val name: String)

/** A setup linked to a project. */
data class LinkedSetup(val linkId: String, val setupId: String, val title: String, val machineName: String)

/** A setup with its machine, for pickers and lists. */
data class SetupRow(val id: String, val machineId: String, val machineName: String, val machineType: MachineType, val title: String)

/** One value of a person's measurements, with the date of that measuring. */
data class MeasurementRow(val measurementId: String, val measuredOn: java.time.LocalDate, val key: String?, val valueCm: Double?)

@Dao
interface PersonDao {
    @Insert suspend fun insert(person: PersonEntity)
    @Update suspend fun update(person: PersonEntity)

    @Query("SELECT * FROM person WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): PersonEntity?

    @Query("SELECT * FROM person WHERE id = :id AND deletedAt IS NULL")
    fun observeOne(id: String): Flow<PersonEntity?>

    @Query("SELECT * FROM person WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PersonEntity>>

    @Query("SELECT p.id, p.name, p.status, $ProjectCover, NULL AS usedCm FROM project p WHERE p.personId = :id AND p.deletedAt IS NULL ORDER BY p.lastActivityAt DESC")
    fun observeProjects(id: String): Flow<List<ProjectRef>>

    // ---- Measurements (SPEC 4.2) ----

    @Insert suspend fun insertMeasurement(measurement: MeasurementEntity)
    @Update suspend fun updateMeasurement(measurement: MeasurementEntity)
    @Insert suspend fun insertMeasurementValue(value: MeasurementValueEntity)
    @Update suspend fun updateMeasurementValue(value: MeasurementValueEntity)

    @Query("SELECT * FROM measurement WHERE id = :id AND deletedAt IS NULL")
    suspend fun measurement(id: String): MeasurementEntity?

    /** Including removed values, for revival (unique per measurement and key). */
    @Query("SELECT * FROM measurement_value WHERE measurementId = :measurementId")
    suspend fun measurementValuesAny(measurementId: String): List<MeasurementValueEntity>

    /** The measurings of [personId], newest first (on one day the one added last), one row per value; a measuring without values has one row. */
    @Query(
        "SELECT m.id AS measurementId, m.measuredOn, v.key, v.valueCm FROM measurement m " +
            "LEFT JOIN measurement_value v ON v.measurementId = m.id AND v.deletedAt IS NULL " +
            "WHERE m.personId = :personId AND m.deletedAt IS NULL ORDER BY m.measuredOn DESC, m.createdAt DESC",
    )
    fun observeMeasurements(personId: String): Flow<List<MeasurementRow>>
}

@Dao
interface PatternDao {
    @Insert suspend fun insert(pattern: PatternEntity)
    @Update suspend fun update(pattern: PatternEntity)

    @Query("SELECT * FROM pattern WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): PatternEntity?

    @Query("SELECT * FROM pattern WHERE id = :id AND deletedAt IS NULL")
    fun observeOne(id: String): Flow<PatternEntity?>

    @Query("SELECT * FROM pattern WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PatternEntity>>

    @Query(
        "SELECT p.id, p.name, p.status, $ProjectCover, NULL AS usedCm FROM project_pattern pp JOIN project p ON p.id = pp.projectId " +
            "WHERE pp.patternId = :id AND pp.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY p.lastActivityAt DESC",
    )
    fun observeProjects(id: String): Flow<List<ProjectRef>>

    /** Photos of the projects linking pattern [id], newest first. */
    @Query(
        "SELECT ph.id AS photoId, p.id AS projectId, p.name AS projectName FROM project_pattern pp " +
            "JOIN project p ON p.id = pp.projectId JOIN photo ph ON ph.ownerType = 'PROJECT' AND ph.ownerId = p.id " +
            "WHERE pp.patternId = :id AND pp.deletedAt IS NULL AND p.deletedAt IS NULL AND ph.deletedAt IS NULL " +
            "ORDER BY ph.createdAt DESC, ph.sortOrder DESC",
    )
    fun observeProjectPhotos(id: String): Flow<List<ProjectPhoto>>
}

@Dao
interface ProjectDao {
    @Insert suspend fun insert(project: ProjectEntity)
    @Update suspend fun update(project: ProjectEntity)

    @Query("SELECT * FROM project WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): ProjectEntity?

    @Query("SELECT * FROM project WHERE id = :id AND deletedAt IS NULL")
    fun observe(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM project WHERE deletedAt IS NULL ORDER BY lastActivityAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    /** SPEC 3.1: any change to a child row counts as activity on the project. */
    @Query("UPDATE project SET lastActivityAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    /** "What I learned" was dropped (SPEC 3.4): its text moves to the end of the notes; old backups still carry it. */
    @Query(
        "UPDATE project SET notes = CASE WHEN notes = '' THEN learned ELSE notes || char(10) || char(10) || learned END, " +
            "learned = '', updatedAt = :now WHERE learned != ''",
    )
    suspend fun foldLearnedIntoNotes(now: Long)

    /**
     * "Fabric notes" were dropped (SPEC 3.2, 2026-12-02): their text moves to the end of the notes, like "What I learned";
     * older backups still carry it.
     */
    @Query(
        "UPDATE project SET notes = CASE WHEN notes = '' THEN fabric ELSE notes || char(10) || char(10) || fabric END, " +
            "fabric = '', updatedAt = :now WHERE TRIM(fabric) != ''",
    )
    suspend fun foldFabricIntoNotes(now: Long)

    // ---- Patterns ----

    @Insert suspend fun insertPattern(link: ProjectPatternEntity)
    @Update suspend fun updatePattern(link: ProjectPatternEntity)

    @Query("SELECT * FROM project_pattern WHERE id = :id AND deletedAt IS NULL")
    suspend fun getPattern(id: String): ProjectPatternEntity?

    /** Including a tombstone, for revival (SPEC 1). */
    @Query("SELECT * FROM project_pattern WHERE projectId = :projectId AND patternId = :patternId")
    suspend fun getPatternAny(projectId: String, patternId: String): ProjectPatternEntity?

    @Query("SELECT * FROM project_pattern WHERE projectId = :projectId AND deletedAt IS NULL")
    suspend fun patterns(projectId: String): List<ProjectPatternEntity>

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM project_pattern WHERE projectId = :projectId")
    suspend fun nextPatternOrder(projectId: String): Int

    @Query("SELECT COUNT(*) FROM project_pattern WHERE projectId = :projectId AND deletedAt IS NULL")
    suspend fun countPatterns(projectId: String): Int

    @Query(
        "SELECT pp.id AS linkId, p.id AS patternId, p.name, p.designer, p.url, p.garmentType, pp.size, pp.adjustments FROM project_pattern pp " +
            "JOIN pattern p ON p.id = pp.patternId " +
            "WHERE pp.projectId = :projectId AND pp.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY pp.sortOrder",
    )
    fun observePatterns(projectId: String): Flow<List<LinkedPattern>>

    @Query(
        "SELECT pp.projectId, p.name, pp.size, pp.adjustments FROM project_pattern pp JOIN pattern p ON p.id = pp.patternId " +
            "WHERE pp.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY pp.sortOrder",
    )
    fun observeAllPatternNames(): Flow<List<ProjectPatternName>>

    // ---- Fabrics (SPEC 3.2, 4.4) ----

    @Insert suspend fun insertFabric(link: ProjectFabricEntity)
    @Update suspend fun updateFabric(link: ProjectFabricEntity)

    @Query("SELECT * FROM project_fabric WHERE id = :id AND deletedAt IS NULL")
    suspend fun getFabric(id: String): ProjectFabricEntity?

    /** Including a tombstone, for revival (SPEC 1). */
    @Query("SELECT * FROM project_fabric WHERE projectId = :projectId AND fabricId = :fabricId")
    suspend fun getFabricAny(projectId: String, fabricId: String): ProjectFabricEntity?

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM project_fabric WHERE projectId = :projectId")
    suspend fun nextFabricOrder(projectId: String): Int

    @Query(
        "SELECT l.id AS linkId, f.id AS fabricId, f.name, f.type, f.material, f.colour, f.print, l.usedCm, (o.status = 'PLANNED') AS planned, f.amountCm, $FabricTotals, " +
            "f.composition, f.weightGsm, f.widthCm, f.notionKind, f.size FROM project_fabric l " +
            "JOIN fabric f ON f.id = l.fabricId JOIN project o ON o.id = l.projectId " +
            "WHERE l.projectId = :projectId AND l.deletedAt IS NULL AND f.deletedAt IS NULL ORDER BY l.sortOrder",
    )
    fun observeFabrics(projectId: String): Flow<List<LinkedFabric>>

    /** Linked fabric names per project, for the list's search. */
    @Query(
        "SELECT l.projectId, f.name, f.type, f.material, f.colour, f.print, f.notionKind, f.size FROM project_fabric l JOIN fabric f ON f.id = l.fabricId " +
            "WHERE l.deletedAt IS NULL AND f.deletedAt IS NULL ORDER BY l.sortOrder",
    )
    fun observeAllFabricNames(): Flow<List<ProjectFabricName>>

    // ---- Tags (SPEC 3.2) ----

    @Insert suspend fun insertTag(link: ProjectTagEntity)
    @Update suspend fun updateTag(link: ProjectTagEntity)

    /** Live tag rows of all projects, for renaming a label. */
    @Query("SELECT * FROM project_tag WHERE deletedAt IS NULL")
    suspend fun allTags(): List<ProjectTagEntity>

    /** All tags of a project, including tombstones, for revival (SPEC 1). */
    @Query("SELECT * FROM project_tag WHERE projectId = :projectId")
    suspend fun tagsAny(projectId: String): List<ProjectTagEntity>

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM project_tag WHERE projectId = :projectId")
    suspend fun nextTagOrder(projectId: String): Int

    @Query("SELECT id AS linkId, name FROM project_tag WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY sortOrder")
    fun observeTags(projectId: String): Flow<List<LinkedTag>>

    /** Tags of live projects, for the list, its search and the pickers. */
    @Query(
        "SELECT t.projectId, t.name FROM project_tag t JOIN project p ON p.id = t.projectId " +
            "WHERE t.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY t.sortOrder",
    )
    fun observeAllTags(): Flow<List<ProjectTagName>>

    // ---- Setups ----

    @Insert suspend fun insertSetup(link: ProjectSetupEntity)
    @Update suspend fun updateSetup(link: ProjectSetupEntity)

    @Query("SELECT * FROM project_setup WHERE projectId = :projectId AND setupId = :setupId")
    suspend fun getSetupAny(projectId: String, setupId: String): ProjectSetupEntity?

    @Query("SELECT * FROM project_setup WHERE projectId = :projectId AND deletedAt IS NULL")
    suspend fun setups(projectId: String): List<ProjectSetupEntity>

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM project_setup WHERE projectId = :projectId")
    suspend fun nextSetupOrder(projectId: String): Int

    @Query(
        "SELECT ps.id AS linkId, s.id AS setupId, s.title, m.name AS machineName FROM project_setup ps " +
            "JOIN setup s ON s.id = ps.setupId JOIN machine m ON m.id = s.machineId " +
            "WHERE ps.projectId = :projectId AND ps.deletedAt IS NULL AND s.deletedAt IS NULL ORDER BY ps.sortOrder",
    )
    fun observeSetups(projectId: String): Flow<List<LinkedSetup>>

    // ---- Time ----

    @Insert suspend fun insertTime(entry: TimeEntryEntity)
    @Update suspend fun updateTime(entry: TimeEntryEntity)

    @Query("SELECT * FROM time_entry WHERE id = :id AND deletedAt IS NULL")
    suspend fun getTime(id: String): TimeEntryEntity?

    @Query("SELECT * FROM time_entry WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY startedAt DESC")
    fun observeTime(projectId: String): Flow<List<TimeEntryEntity>>

    /** Entries of live projects. */
    @Query(
        "SELECT t.* FROM time_entry t JOIN project p ON p.id = t.projectId " +
            "WHERE t.deletedAt IS NULL AND p.deletedAt IS NULL",
    )
    fun observeAllTime(): Flow<List<TimeEntryEntity>>

    @Query("SELECT * FROM time_entry WHERE endedAt IS NULL AND deletedAt IS NULL")
    suspend fun running(): List<TimeEntryEntity>

    @Query(
        "SELECT p.id AS projectId, p.name, t.startedAt FROM time_entry t JOIN project p ON p.id = t.projectId " +
            "WHERE t.endedAt IS NULL AND t.deletedAt IS NULL AND p.deletedAt IS NULL LIMIT 1",
    )
    fun observeRunning(): Flow<RunningTimer?>
}

@Dao
interface PhotoDao {
    @Insert suspend fun insert(photo: PhotoEntity)
    @Update suspend fun update(photo: PhotoEntity)

    @Query("SELECT * FROM photo WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): PhotoEntity?

    /** Newest first, for the photo row and the viewer alike (SPEC 3.5). */
    @Query("SELECT * FROM photo WHERE ownerType = :ownerType AND ownerId = :ownerId AND deletedAt IS NULL ORDER BY sortOrder DESC")
    fun observeForOwner(ownerType: PhotoOwner, ownerId: String): Flow<List<PhotoEntity>>

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM photo WHERE ownerType = :ownerType AND ownerId = :ownerId")
    suspend fun nextOrder(ownerType: PhotoOwner, ownerId: String): Int

    @Query("SELECT * FROM photo WHERE ownerType = :ownerType AND deletedAt IS NULL ORDER BY sortOrder")
    fun observeAllOfType(ownerType: PhotoOwner): Flow<List<PhotoEntity>>

    /** IDs of all photo rows, live or deleted. */
    @Query("SELECT id FROM photo")
    suspend fun allIds(): List<String>
}

@Dao
interface MachineDao {
    @Insert suspend fun insert(machine: MachineEntity)
    @Update suspend fun update(machine: MachineEntity)

    @Query("SELECT * FROM machine WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): MachineEntity?

    @Query("SELECT * FROM machine WHERE id = :id AND deletedAt IS NULL")
    fun observeOne(id: String): Flow<MachineEntity?>

    @Query("SELECT * FROM machine WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<MachineEntity>>

    @Insert suspend fun insertSetup(setup: SetupEntity)
    @Update suspend fun updateSetup(setup: SetupEntity)

    @Query("SELECT * FROM setup WHERE id = :id AND deletedAt IS NULL")
    suspend fun getSetup(id: String): SetupEntity?

    @Query("SELECT * FROM setup WHERE id = :id AND deletedAt IS NULL")
    fun observeSetup(id: String): Flow<SetupEntity?>

    @Query(
        "SELECT s.id, s.machineId, m.name AS machineName, m.type AS machineType, s.title FROM setup s " +
            "JOIN machine m ON m.id = s.machineId WHERE s.deletedAt IS NULL AND m.deletedAt IS NULL " +
            "ORDER BY m.name COLLATE NOCASE, s.title COLLATE NOCASE",
    )
    fun observeSetups(): Flow<List<SetupRow>>

    @Insert suspend fun insertValue(value: SetupValueEntity)
    @Update suspend fun updateValue(value: SetupValueEntity)

    /** Including a tombstone, for revival (SPEC 1). */
    @Query("SELECT * FROM setup_value WHERE setupId = :setupId AND `key` = :key")
    suspend fun getValueAny(setupId: String, key: String): SetupValueEntity?

    @Query("SELECT * FROM setup_value WHERE setupId = :setupId AND deletedAt IS NULL")
    fun observeValues(setupId: String): Flow<List<SetupValueEntity>>

    @Query(
        "SELECT p.id, p.name, p.status, $ProjectCover, NULL AS usedCm FROM project_setup ps JOIN project p ON p.id = ps.projectId " +
            "WHERE ps.setupId = :id AND ps.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY p.lastActivityAt DESC",
    )
    fun observeProjects(id: String): Flow<List<ProjectRef>>
}

@Dao
interface PurchaseDao {
    @Insert suspend fun insert(purchase: PurchaseEntity)
    @Update suspend fun update(purchase: PurchaseEntity)

    @Query("SELECT * FROM purchase WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): PurchaseEntity?

    @Query("SELECT * FROM purchase WHERE id = :id AND deletedAt IS NULL")
    fun observeOne(id: String): Flow<PurchaseEntity?>

    /** Also inside the Undo window, so a fabric's new price revives its deleted expense (SPEC 4.4). */
    @Query("SELECT * FROM purchase WHERE id = :id")
    suspend fun getIncludingDeleted(id: String): PurchaseEntity?

    /** Newest first (SPEC 4.3). */
    @Query("SELECT * FROM purchase WHERE deletedAt IS NULL ORDER BY boughtOn DESC, createdAt DESC")
    fun observeAll(): Flow<List<PurchaseEntity>>
}

@Dao
interface FabricDao {
    @Insert suspend fun insert(fabric: FabricEntity)
    @Update suspend fun update(fabric: FabricEntity)

    @Query("SELECT * FROM fabric WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): FabricEntity?

    @Query("SELECT f.*, $FabricTotals FROM fabric f WHERE f.id = :id AND f.deletedAt IS NULL")
    fun observeOne(id: String): Flow<FabricWithUse?>

    /** The fabric whose price is expense [purchaseId] (SPEC 4.3). */
    @Query("SELECT f.*, $FabricTotals FROM fabric f WHERE f.purchaseId = :purchaseId AND f.deletedAt IS NULL LIMIT 1")
    fun observeByPurchase(purchaseId: String): Flow<FabricWithUse?>

    /** Fabrics and notions, newest first (SPEC 4.4, 4.5). */
    @Query("SELECT f.*, $FabricTotals FROM fabric f WHERE f.deletedAt IS NULL ORDER BY f.createdAt DESC")
    fun observeAll(): Flow<List<FabricWithUse>>

    /**
     * Whether any project's link has an amount used (SPEC 4.5), also a deleted link or one of a deleted project: Undo or
     * linking again brings it back.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM project_fabric WHERE fabricId = :id AND usedCm IS NOT NULL)")
    fun observeHasUsed(id: String): Flow<Boolean>

    /** "Used in" (SPEC 4.4): the projects linking it, with the amount each used. */
    @Query(
        "SELECT p.id, p.name, p.status, $ProjectCover, l.usedCm FROM project_fabric l JOIN project p ON p.id = l.projectId " +
            "WHERE l.fabricId = :id AND l.deletedAt IS NULL AND p.deletedAt IS NULL ORDER BY p.lastActivityAt DESC",
    )
    fun observeProjects(id: String): Flow<List<ProjectRef>>
}
