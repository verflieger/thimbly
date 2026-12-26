package at.mtr.sewfar.data

import at.mtr.sewfar.data.backup.BackupRepository
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.PurchaseCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 7, 8.1: these names are stored in the database and backups, so an older app must refuse a backup with a new one. */
class StoredNamesTest {
    @Test
    fun aNewNameRaisesTheBackupFormat() {
        val lists = listOf(
            ProjectStatus.entries, PhotoOwner.entries, GarmentType.entries, FabricType.entries, FabricMaterial.entries,
            NotionKind.entries, FabricColour.entries, FabricPattern.entries, PurchaseCategory.entries, MachineType.entries,
        )
        // Sorted: the order is only how they are shown.
        val names = lists.joinToString("\n") { list -> "${list.first().declaringJavaClass.simpleName}: ${list.map { it.name }.sorted().joinToString(" ")}" }
        assertEquals(
            "Never rename a stored name; remove one only as Enums.kt says. For a new one raise BackupRepository.FORMAT (once per release), then update this text.",
            FROZEN, "Format ${BackupRepository.FORMAT}\n$names",
        )
    }

    private companion object {
        val FROZEN = """
            Format 13
            ProjectStatus: ABANDONED DONE IN_PROGRESS PLANNED
            PhotoOwner: FABRIC PATTERN PROJECT
            GarmentType: BAG DRESS HOODIE JACKET OTHER SKIRT TOP TROUSERS T_SHIRT
            FabricType: BOILED_WOOL CANVAS CORDUROY DENIM FLEECE FRENCH_TERRY INTERFACING JACQUARD JERSEY MUSLIN RIBBING SOFTSHELL SWEAT VELOUR WOVEN
            FabricMaterial: COTTON LINEN POLYESTER SILK VISCOSE WOOL
            NotionKind: BUTTONS ELASTIC ENDLESS_ZIPPER HOOK_AND_LOOP OTHER TAPE THREAD ZIPPER
            FabricColour: BEIGE BLACK BLUE BROWN GREEN GREY MULTICOLOUR ORANGE PINK PURPLE RED WHITE YELLOW
            FabricPattern: DOTS FLORAL GEOMETRIC MELANGE MOTIF OTHER PANEL PLAIN STARS STRIPES
            PurchaseCategory: FABRIC MACHINES NOTIONS OTHER PATTERNS TOOLS
            MachineType: COVERSTITCH EMBROIDERY OTHER OVERLOCKER SEWING_MACHINE
        """.trimIndent()
    }
}
