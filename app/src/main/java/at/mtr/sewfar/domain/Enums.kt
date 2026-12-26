package at.mtr.sewfar.domain

// Stored in the database and backups by name: never rename an entry; remove one only if the migration and every restore
// replace its stored name (SPEC 7). A new entry raises
// BackupRepository.FORMAT, or an older app restores the backup and then crashes on the unknown name.

/** SPEC 3.2. The status buttons are the first three, in this order; ABANDONED has its menu entry instead. */
enum class ProjectStatus {
    PLANNED, IN_PROGRESS, DONE, ABANDONED;

    /** No more work on it: has a finish date and no Start (SPEC 3.2). What only a finished project gets asks for DONE. */
    val ended: Boolean get() = this == DONE || this == ABANDONED
}

/** SPEC 3.5 */
enum class PhotoOwner { PROJECT, PATTERN, FABRIC }

/**
 * SPEC 4.1: what a pattern sews. TOP is shown as "Blouse & shirt" since 2026-11-28 (T_SHIRT and HOODIE split off),
 * JACKET includes coats, BAG accessories. Declaration order = list order; stored by name, so inserting is safe.
 */
enum class GarmentType { DRESS, SKIRT, T_SHIRT, HOODIE, TOP, TROUSERS, JACKET, BAG, OTHER }

/** SPEC 4.4: how a fabric is made. Declaration order = menu order; stored by name, so inserting is safe. */
enum class FabricType {
    JERSEY, SWEAT, RIBBING, FRENCH_TERRY, VELOUR, FLEECE,
    WOVEN, DENIM, CORDUROY, CANVAS, JACQUARD, MUSLIN, BOILED_WOOL,
    INTERFACING, SOFTSHELL,
}

/** SPEC 4.4: a fabric's one main material; the exact mix is its composition. Declaration order = menu order. */
enum class FabricMaterial { COTTON, LINEN, VISCOSE, WOOL, SILK, POLYESTER }

/**
 * SPEC 4.5: what a notion is, stored by name in `fabric.notionKind` (null = a fabric). [inPieces]: its amounts are whole
 * pieces, else cm like a fabric's. Declaration order = menu order within each unit.
 */
enum class NotionKind(val inPieces: Boolean) {
    BUTTONS(true), ZIPPER(true), THREAD(true), OTHER(true),
    ELASTIC(false), ENDLESS_ZIPPER(false), HOOK_AND_LOOP(false), TAPE(false),
}

/** SPEC 4.4: a colour of a fabric or notion; `fabric.colour` holds the names ([coloursOf]). Declaration order = swatch order. */
enum class FabricColour { WHITE, BEIGE, BROWN, GREY, BLACK, BLUE, GREEN, YELLOW, ORANGE, RED, PINK, PURPLE, MULTICOLOUR }

/** The colours in a stored `fabric.colour` ("BLUE,WHITE", "" = none), in the order tapped; unknown and repeated names are skipped (SPEC 4.4). */
fun coloursOf(stored: String): List<FabricColour> = stored.split(',').mapNotNull { enumOrNull<FabricColour>(it) }.distinct()

/** [stored] after a tap on [tapped] (SPEC 4.4): a new colour comes last, a chosen one goes, the others stay. */
fun toggleColour(stored: String, tapped: FabricColour): String =
    coloursOf(stored).let { if (tapped in it) it - tapped else it + tapped }.joinToString(",") { it.name }

/** SPEC 4.4: a fabric's pattern, stored by name in `fabric.print` ("" = none). Declaration order = list order. */
enum class FabricPattern { PLAIN, MELANGE, STRIPES, DOTS, STARS, FLORAL, MOTIF, PANEL, GEOMETRIC, OTHER }

/** The stored name back to its value; anything else (empty, or text from before 2026-12-02) is none. */
inline fun <reified T : Enum<T>> enumOrNull(name: String): T? = enumValues<T>().firstOrNull { it.name == name }

/** SPEC 4.3. Declaration order = chip order. */
enum class PurchaseCategory { FABRIC, NOTIONS, PATTERNS, TOOLS, MACHINES, OTHER }

/** SPEC 5.1 */
enum class MachineType { SEWING_MACHINE, OVERLOCKER, COVERSTITCH, EMBROIDERY, OTHER }
