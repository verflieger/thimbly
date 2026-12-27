package at.mtr.sewfar.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate

// SPEC 7. Every table (except deletion_log): UUID string id, createdAt/updatedAt (epoch millis UTC), deletedAt (soft
// delete, null = live). Deleted rows are removed for good after the Undo window (SoftDeleter.purge, SPEC 6).
// Foreign keys have no ON DELETE action (the purge removes children first); every FK column is indexed.
// Unique indexes are on all rows, not only live ones: re-adding a link within the Undo window revives its row.

@Entity(tableName = "person")
data class PersonEntity(
    @PrimaryKey val id: String,
    val name: String,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** One measuring of a person (SPEC 4.2): the date; the values are [MeasurementValueEntity] rows. */
@Entity(
    tableName = "measurement",
    foreignKeys = [ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"])],
    indices = [Index("personId", "measuredOn")],
)
data class MeasurementEntity(
    @PrimaryKey val id: String,
    val personId: String,
    val measuredOn: LocalDate,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** One body measurement in cm; [key] is a `MeasurementFields` key. */
@Entity(
    tableName = "measurement_value",
    foreignKeys = [ForeignKey(entity = MeasurementEntity::class, parentColumns = ["id"], childColumns = ["measurementId"])],
    indices = [Index("measurementId", "key", unique = true)],
)
data class MeasurementValueEntity(
    @PrimaryKey val id: String,
    val measurementId: String,
    val key: String,
    val valueCm: Double,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(tableName = "pattern")
data class PatternEntity(
    @PrimaryKey val id: String,
    val name: String,
    val designer: String = "",
    val notes: String = "",
    // Pinned cover (SPEC 3.5, schema 2); no FK, like project.coverPhotoId.
    val coverPhotoId: String? = null,
    /** Null = not set (SPEC 4.1, schema 3). */
    val garmentType: GarmentType? = null,
    /** Web address as typed (SPEC 4.1, schema 9). */
    @ColumnInfo(defaultValue = "") val url: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "project",
    foreignKeys = [ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"])],
    // coverPhotoId has no FK: photo rows point back at their owner, which would make the FKs circular.
    indices = [Index("personId")],
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val status: ProjectStatus = ProjectStatus.PLANNED,
    val personId: String? = null,
    /** Pattern size sewn, free text ("122", "M", "38/40"); SPEC 3.2. */
    val size: String = "",
    /** Unused since 2026-12-02: "Fabric notes" moved into [notes] (SPEC 3.2); older backups still carry it. */
    val fabric: String = "",
    val notes: String = "",
    val startedOn: LocalDate? = null,
    val finishedOn: LocalDate? = null,
    /** Unused since 2026-11-25, like [learned] (SPEC 3.4); older backups still carry both. */
    val rating: Int? = null,
    val learned: String = "",
    /** Null = newest photo (SPEC 3.5). */
    val coverPhotoId: String? = null,
    /** Last change to the project or any of its child rows; sorts the list (SPEC 3.1). */
    val lastActivityAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** The finish date while Done or Abandoned; a kept one is hidden and unused otherwise (SPEC 3.2). */
val ProjectEntity.endedOn: LocalDate? get() = finishedOn?.takeIf { status.ended }

@Entity(
    tableName = "project_pattern",
    foreignKeys = [
        ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"]),
        ForeignKey(entity = PatternEntity::class, parentColumns = ["id"], childColumns = ["patternId"]),
    ],
    indices = [Index("projectId", "patternId", unique = true), Index("patternId")],
)
data class ProjectPatternEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val patternId: String,
    val sortOrder: Int,
    // Schema 6 (SPEC 3.2): this project's size and adjustments for the pattern.
    @ColumnInfo(defaultValue = "") val size: String = "",
    @ColumnInfo(defaultValue = "") val adjustments: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/**
 * A fabric in the stash (SPEC 4.4, schema 7). The width in whole cm; [amountCm] (decimal since schema 11) is what there was before its
 * projects took theirs, what is left is computed from their links, never stored. [purchaseId] is the fabric's expense: its price and where bought (SPEC 4.4).
 * With a [notionKind] it is a notion (SPEC 4.5) and [amountCm] holds whole pieces if that kind is counted by the piece.
 */
@Entity(
    tableName = "fabric",
    foreignKeys = [ForeignKey(entity = PurchaseEntity::class, parentColumns = ["id"], childColumns = ["purchaseId"])],
    indices = [Index("purchaseId")],
)
data class FabricEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: FabricType? = null,
    val composition: String = "",
    val weightGsm: Int? = null,
    val widthCm: Int? = null,
    val amountCm: Double? = null,
    // Names in the order tapped, "BLUE,WHITE" (SPEC 4.4); read with coloursOf.
    val colour: String = "",
    val print: String = "",
    val location: String = "",
    val notes: String = "",
    // Pinned cover (SPEC 3.5); no FK, like pattern.coverPhotoId.
    val coverPhotoId: String? = null,
    val purchaseId: String? = null,
    // Schema 10 (SPEC 4.5): null = a fabric; the size is a notion's, as typed.
    val notionKind: NotionKind? = null,
    @ColumnInfo(defaultValue = "") val size: String = "",
    // Schema 10 (SPEC 4.4): a fabric's one main material.
    val material: FabricMaterial? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** A fabric or notion used by a project (SPEC 3.2, schema 7); [usedCm] (decimal since schema 11) null = not known, in pieces like its amount, and only planned while the project is Planned. */
@Entity(
    tableName = "project_fabric",
    foreignKeys = [
        ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"]),
        ForeignKey(entity = FabricEntity::class, parentColumns = ["id"], childColumns = ["fabricId"]),
    ],
    indices = [Index("projectId", "fabricId", unique = true), Index("fabricId")],
)
data class ProjectFabricEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val fabricId: String,
    val sortOrder: Int,
    val usedCm: Double? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** A tag on a project (SPEC 3.2, schema 3). Tags have no table of their own: the names in use are the tags. */
@Entity(
    tableName = "project_tag",
    foreignKeys = [ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"])],
    indices = [Index("projectId", "name", unique = true)],
)
data class ProjectTagEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** One timer session or manually added time (SPEC 3.3). [endedAt] null = timer running. */
@Entity(
    tableName = "time_entry",
    foreignKeys = [ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"])],
    indices = [Index("projectId")],
)
data class TimeEntryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** Photos of projects and patterns (SPEC 3.5). File: `photos/<id>.jpg`. */
@Entity(tableName = "photo", indices = [Index("ownerType", "ownerId")])
data class PhotoEntity(
    @PrimaryKey val id: String,
    val ownerType: PhotoOwner,
    // Polymorphic (see ownerType), so no FK.
    val ownerId: String,
    val sortOrder: Int,
    // Schema 6 (SPEC 3.5).
    @ColumnInfo(defaultValue = "") val caption: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(tableName = "machine")
data class MachineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: MachineType = MachineType.SEWING_MACHINE,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** A reusable machine setting (SPEC 5.2). */
@Entity(
    tableName = "setup",
    foreignKeys = [ForeignKey(entity = MachineEntity::class, parentColumns = ["id"], childColumns = ["machineId"])],
    indices = [Index("machineId")],
)
data class SetupEntity(
    @PrimaryKey val id: String,
    val machineId: String,
    val title: String,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** One setting value; [key] is a `MachineTemplates` key. */
@Entity(
    tableName = "setup_value",
    foreignKeys = [ForeignKey(entity = SetupEntity::class, parentColumns = ["id"], childColumns = ["setupId"])],
    indices = [Index("setupId", "key", unique = true)],
)
data class SetupValueEntity(
    @PrimaryKey val id: String,
    val setupId: String,
    val key: String,
    val value: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "project_setup",
    foreignKeys = [
        ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"]),
        ForeignKey(entity = SetupEntity::class, parentColumns = ["id"], childColumns = ["setupId"]),
    ],
    indices = [Index("projectId", "setupId", unique = true), Index("setupId")],
)
data class ProjectSetupEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val setupId: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** Something bought for sewing (SPEC 4.3, schema 4). [priceCents] = hundredths of the chosen currency. */
@Entity(tableName = "purchase")
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: PurchaseCategory,
    val priceCents: Long,
    val boughtOn: LocalDate,
    // Schema 5; the column default fills rows from older backups and the migration.
    @ColumnInfo(defaultValue = "") val notes: String = "",
    // Schema 8: where it was bought (SPEC 4.3).
    @ColumnInfo(defaultValue = "") val shop: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/**
 * One row removed for good by the purge (SPEC 6): which table, which row, when it was deleted. Kept for a future sync,
 * so another device can learn about the deletion; never pruned.
 */
@Entity(tableName = "deletion_log")
data class DeletionLogEntity(
    @PrimaryKey val rowId: String,
    val tableName: String,
    val deletedAt: Long,
)
