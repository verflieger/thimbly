package at.mtr.sewfar.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * SPEC 7. Version 1 is frozen since v0.1 (`SchemaFreezeTest` pins its identity hash); [MIGRATIONS] say what each later one adds. Every
 * schema change raises the version and ships a migration and a migration test; the database is never dropped.
 */
@Database(
    version = SewFarDatabase.VERSION,
    entities = [
        PersonEntity::class, MeasurementEntity::class, MeasurementValueEntity::class, PatternEntity::class, ProjectEntity::class, ProjectPatternEntity::class, ProjectTagEntity::class,
        TimeEntryEntity::class, PhotoEntity::class, MachineEntity::class, SetupEntity::class,
        SetupValueEntity::class, ProjectSetupEntity::class, PurchaseEntity::class, FabricEntity::class, ProjectFabricEntity::class,
        DeletionLogEntity::class,
    ],
)
@TypeConverters(Converters::class)
abstract class SewFarDatabase : RoomDatabase() {
    abstract fun personDao(): PersonDao
    abstract fun patternDao(): PatternDao
    abstract fun projectDao(): ProjectDao
    abstract fun photoDao(): PhotoDao
    abstract fun machineDao(): MachineDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun fabricDao(): FabricDao

    companion object {
        /** Current schema version. Raise it with every schema change (and add a migration). */
        const val VERSION = 11

        /** Schema 6 (SPEC 3.2): each project's size onto its pattern links; also run when restoring a backup older than format 7. */
        const val COPY_PROJECT_SIZE_TO_PATTERNS =
            "UPDATE project_pattern SET size = (SELECT size FROM project WHERE project.id = project_pattern.projectId)"

        /**
         * Schema 10 (SPEC 4.4): the old fabric types that were materials move to `material`, "Other" becomes none. Also run after every
         * restore: a format 12 backup from before v0.13.0 may still have them. Running it again changes nothing.
         */
        val SORT_FABRIC_TYPES = listOf(
            "UPDATE fabric SET material = COALESCE(material, CASE type WHEN 'WOVEN_COTTON' THEN 'COTTON' ELSE type END), " +
                "type = CASE WHEN type IN ('WOVEN_COTTON', 'LINEN') THEN 'WOVEN' END " +
                "WHERE type IN ('WOVEN_COTTON', 'LINEN', 'VISCOSE', 'SILK', 'WOOL')",
            "UPDATE fabric SET type = NULL WHERE type = 'OTHER'",
        )

        /** Migrations between schema versions. */
        val MIGRATIONS: Array<Migration> = arrayOf(
            // 2: pinnable pattern cover (SPEC 3.5).
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE pattern ADD COLUMN coverPhotoId TEXT")
            },
            // 3: garment type on patterns, tags on projects (SPEC 3.2, 4.1).
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE pattern ADD COLUMN garmentType TEXT")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `project_tag` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                            "`sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
                            "PRIMARY KEY(`id`), FOREIGN KEY(`projectId`) REFERENCES `project`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_project_tag_projectId_name` ON `project_tag` (`projectId`, `name`)")
                }
            },
            // 4: purchases log (SPEC 4.3).
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `purchase` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`priceCents` INTEGER NOT NULL, `boughtOn` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
            },
            // 5: notes on purchases (SPEC 4.3).
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE purchase ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            },
            // 6: photo captions, size and adjustments per linked pattern; each project's size moves onto its links (SPEC 3.2, 3.5).
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE photo ADD COLUMN caption TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE project_pattern ADD COLUMN size TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE project_pattern ADD COLUMN adjustments TEXT NOT NULL DEFAULT ''")
                    db.execSQL(COPY_PROJECT_SIZE_TO_PATTERNS)
                }
            },
            // 7: the fabric stash and fabrics per project (SPEC 4.4, 3.2).
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `fabric` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT, `composition` TEXT NOT NULL, " +
                            "`weightGsm` INTEGER, `widthCm` INTEGER, `amountCm` INTEGER, `colour` TEXT NOT NULL, `print` TEXT NOT NULL, " +
                            "`location` TEXT NOT NULL, `notes` TEXT NOT NULL, `coverPhotoId` TEXT, `purchaseId` TEXT, `createdAt` INTEGER NOT NULL, " +
                            "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                            "FOREIGN KEY(`purchaseId`) REFERENCES `purchase`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_fabric_purchaseId` ON `fabric` (`purchaseId`)")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `project_fabric` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `fabricId` TEXT NOT NULL, " +
                            "`sortOrder` INTEGER NOT NULL, `usedCm` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                            "`deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                            "FOREIGN KEY(`projectId`) REFERENCES `project`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                            "FOREIGN KEY(`fabricId`) REFERENCES `fabric`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_project_fabric_projectId_fabricId` ON `project_fabric` (`projectId`, `fabricId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_fabric_fabricId` ON `project_fabric` (`fabricId`)")
                }
            },
            // 8: where an expense was bought (SPEC 4.3).
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE purchase ADD COLUMN shop TEXT NOT NULL DEFAULT ''")
            },
            // 9: a pattern's link (SPEC 4.1).
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE pattern ADD COLUMN url TEXT NOT NULL DEFAULT ''")
            },
            // 10: notions are fabrics with a kind (SPEC 4.5), every existing row stays a fabric; type and material apart (SPEC 4.4).
            object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE fabric ADD COLUMN notionKind TEXT")
                    db.execSQL("ALTER TABLE fabric ADD COLUMN size TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE fabric ADD COLUMN material TEXT")
                    SORT_FABRIC_TYPES.forEach(db::execSQL)
                }
            },
            // 11: amounts and uses with decimals, so an eighth of a yard is exact (SPEC 4.4). SQLite can't change a column's type, so both
            // tables are rebuilt; the columns are named, as an upgraded table has them in another order than a new one.
            object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    fun rebuild(table: String, create: String, columns: String, vararg indexes: String) {
                        db.execSQL("CREATE TABLE `${table}_new` ($create)")
                        db.execSQL("INSERT INTO `${table}_new` ($columns) SELECT $columns FROM `$table`")
                        db.execSQL("DROP TABLE `$table`")
                        db.execSQL("ALTER TABLE `${table}_new` RENAME TO `$table`")
                        indexes.forEach(db::execSQL)
                    }
                    rebuild(
                        "fabric",
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT, `composition` TEXT NOT NULL, `weightGsm` INTEGER, " +
                            "`widthCm` INTEGER, `amountCm` REAL, `colour` TEXT NOT NULL, `print` TEXT NOT NULL, `location` TEXT NOT NULL, " +
                            "`notes` TEXT NOT NULL, `coverPhotoId` TEXT, `purchaseId` TEXT, `notionKind` TEXT, `size` TEXT NOT NULL DEFAULT '', " +
                            "`material` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                            "FOREIGN KEY(`purchaseId`) REFERENCES `purchase`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION ",
                        "id, name, type, composition, weightGsm, widthCm, amountCm, colour, print, location, notes, coverPhotoId, purchaseId, " +
                            "notionKind, size, material, createdAt, updatedAt, deletedAt",
                        "CREATE INDEX IF NOT EXISTS `index_fabric_purchaseId` ON `fabric` (`purchaseId`)",
                    )
                    rebuild(
                        "project_fabric",
                        "`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `fabricId` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `usedCm` REAL, " +
                            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                            "FOREIGN KEY(`projectId`) REFERENCES `project`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                            "FOREIGN KEY(`fabricId`) REFERENCES `fabric`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION ",
                        "id, projectId, fabricId, sortOrder, usedCm, createdAt, updatedAt, deletedAt",
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_project_fabric_projectId_fabricId` ON `project_fabric` (`projectId`, `fabricId`)",
                        "CREATE INDEX IF NOT EXISTS `index_project_fabric_fabricId` ON `project_fabric` (`fabricId`)",
                    )
                }
            },
        )

        /** Never rename it: it holds the real data. `sewfar.db` was the prototype's, with an incompatible schema. */
        private const val FILE = "sewfar2.db"

        /** [beforeUpdate] runs before an existing database of an older version is migrated, with that version. */
        fun create(context: Context, beforeUpdate: (from: Int) -> Unit = {}): SewFarDatabase =
            Room.databaseBuilder(context, SewFarDatabase::class.java, FILE)
                .addMigrations(*MIGRATIONS)
                .openHelperFactory(keepDamaged(beforeUpdate))
                .build()
    }
}
