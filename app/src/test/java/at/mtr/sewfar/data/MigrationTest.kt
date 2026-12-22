package at.mtr.sewfar.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import at.mtr.sewfar.data.db.SewFarDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SPEC 7: every schema step migrates existing data; Room checks the result against the exported schema. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), SewFarDatabase::class.java)

    @Test
    fun oneToTwoKeepsPatternsWithoutPinnedCover() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('p1', 'Raglan', 'Studio', 'M', 1, 2)")
        }
        helper.runMigrationsAndValidate(DB, 2, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, designer, notes, coverPhotoId FROM pattern WHERE id = 'p1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Raglan", "Studio", "M", null), (0..3).map { c.getString(it) })
            }
        }
    }

    @Test
    fun twoToThreeAddsUntypedPatternsAndTheTagTable() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('p1', 'Raglan', 'Studio', 'M', 1, 2)")
            db.execSQL("INSERT INTO project (id, name, status, size, fabric, notes, learned, lastActivityAt, createdAt, updatedAt) VALUES ('j1', 'Shirt', 'PLANNED', '', '', '', '', 1, 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 3, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, garmentType FROM pattern WHERE id = 'p1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Raglan", null), (0..1).map { c.getString(it) })
            }
            db.execSQL("INSERT INTO project_tag (id, projectId, name, sortOrder, createdAt, updatedAt) VALUES ('t1', 'j1', 'Gift', 0, 1, 1)")
            db.query("SELECT COUNT(*) FROM project_tag").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }

    @Test
    fun threeToFourAddsAnEmptyPurchaseTable() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('p1', 'Raglan', 'Studio', 'M', 1, 2)")
        }
        helper.runMigrationsAndValidate(DB, 4, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT COUNT(*) FROM pattern").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
            db.execSQL("INSERT INTO purchase (id, name, category, priceCents, boughtOn, createdAt, updatedAt) VALUES ('b1', 'Jersey', 'FABRIC', 1850, '2026-11-28', 1, 1)")
            db.query("SELECT COUNT(*) FROM purchase").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }

    @Test
    fun fourToFiveGivesPurchasesEmptyNotes() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL("INSERT INTO purchase (id, name, category, priceCents, boughtOn, createdAt, updatedAt) VALUES ('b1', 'Jersey', 'FABRIC', 1850, '2026-11-28', 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 5, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, notes FROM purchase WHERE id = 'b1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Jersey", ""), (0..1).map { c.getString(it) })
            }
        }
    }

    @Test
    fun fiveToSixGivesEmptyCaptionsAndCopiesTheProjectSizeOntoItsPatterns() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('pa', 'Frieda', '', '', 1, 1)")
            db.execSQL(
                "INSERT INTO project (id, name, status, size, fabric, notes, learned, lastActivityAt, createdAt, updatedAt) " +
                    "VALUES ('p1', 'Dress', 'DONE', '122', '', '', '', 1, 1, 1)",
            )
            db.execSQL("INSERT INTO project_pattern (id, projectId, patternId, sortOrder, createdAt, updatedAt) VALUES ('l1', 'p1', 'pa', 0, 1, 1)")
            db.execSQL("INSERT INTO photo (id, ownerType, ownerId, sortOrder, createdAt, updatedAt) VALUES ('f1', 'PROJECT', 'p1', 0, 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 6, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT size, adjustments FROM project_pattern WHERE id = 'l1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("122", ""), (0..1).map { c.getString(it) })
            }
            db.query("SELECT caption FROM photo WHERE id = 'f1'").use { c -> c.moveToFirst(); assertEquals("", c.getString(0)) }
            db.query("SELECT size FROM project WHERE id = 'p1'").use { c -> c.moveToFirst(); assertEquals("122", c.getString(0)) }
        }
    }

    @Test
    fun sixToSevenAddsAnEmptyFabricStash() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL(
                "INSERT INTO project (id, name, status, size, fabric, notes, learned, lastActivityAt, createdAt, updatedAt) " +
                    "VALUES ('p1', 'Dress', 'DONE', '', '2 m jersey', '', '', 1, 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 7, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT COUNT(*) FROM fabric").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            db.query("SELECT COUNT(*) FROM project_fabric").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            // The fabric text stays as the project's fabric notes (SPEC 3.2).
            db.query("SELECT fabric FROM project WHERE id = 'p1'").use { c -> c.moveToFirst(); assertEquals("2 m jersey", c.getString(0)) }
        }
    }

    @Test
    fun sevenToEightGivesPurchasesNoShop() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL("INSERT INTO purchase (id, name, category, priceCents, boughtOn, notes, createdAt, updatedAt) VALUES ('b1', 'Jersey', 'FABRIC', 1850, '2026-11-28', '', 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 8, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, shop FROM purchase WHERE id = 'b1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Jersey", ""), (0..1).map { c.getString(it) })
            }
        }
    }

    @Test
    fun eightToNineGivesPatternsNoLink() {
        helper.createDatabase(DB, 8).use { db ->
            db.execSQL("INSERT INTO pattern (id, name, designer, notes, createdAt, updatedAt) VALUES ('p1', 'Lotte', '', '', 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 9, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, url FROM pattern WHERE id = 'p1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Lotte", ""), (0..1).map { c.getString(it) })
            }
        }
    }

    @Test
    fun nineToTenKeepsEveryFabricAFabric() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL(
                "INSERT INTO fabric (id, name, composition, amountCm, colour, print, location, notes, createdAt, updatedAt) " +
                    "VALUES ('f1', 'Jersey', '', 300, 'BLUE', '', '', '', 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 10, true, *SewFarDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, amountCm, notionKind, size FROM fabric WHERE id = 'f1'").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Jersey", "300", null, ""), (0..3).map { c.getString(it) })
            }
        }
    }

    private companion object {
        const val DB = "migration-test"
    }
}
