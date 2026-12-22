package at.mtr.sewfar.domain

// Stored in the database and backups by name: never rename or remove an entry, only add (SPEC 7). A new entry raises
// BackupRepository.FORMAT, or an older app restores the backup and then crashes on the unknown name.

/** SPEC 3.2. Declaration order is the order shown in the status selector. */
enum class ProjectStatus { PLANNED, IN_PROGRESS, DONE }

/** SPEC 3.5 */
enum class PhotoOwner { PROJECT, PATTERN, FABRIC }

/**
 * SPEC 4.1: what a pattern sews. TOP is shown as "Blouse & shirt" since 2026-11-28 (T_SHIRT and HOODIE split off),
 * JACKET includes coats, BAG accessories. Declaration order = list order; stored by name, so inserting is safe.
 */
enum class GarmentType { DRESS, SKIRT, T_SHIRT, HOODIE, TOP, TROUSERS, JACKET, BAG, OTHER }

/** SPEC 4.4: what a fabric is. Declaration order = menu order within each [FabricGroup]; stored by name, so inserting is safe. */
enum class FabricType {
    JERSEY, SWEAT, RIBBING, FRENCH_TERRY, VELOUR, FLEECE, WOVEN_COTTON, LINEN, DENIM, CORDUROY, CANVAS, JACQUARD, VISCOSE, SILK, MUSLIN,
    WOOL, BOILED_WOOL, INTERFACING, SOFTSHELL, OTHER,
}

/** SPEC 4.4: the groups of the type menu, in menu order; null = the ungrouped rest (Interfacing, Softshell, Other). */
enum class FabricGroup { KNIT, WOVEN }

val FabricType.group: FabricGroup?
    get() = when (this) {
        FabricType.JERSEY, FabricType.SWEAT, FabricType.RIBBING, FabricType.FRENCH_TERRY, FabricType.VELOUR, FabricType.FLEECE -> FabricGroup.KNIT
        FabricType.WOVEN_COTTON, FabricType.LINEN, FabricType.DENIM, FabricType.CORDUROY, FabricType.CANVAS, FabricType.JACQUARD,
        FabricType.VISCOSE, FabricType.SILK, FabricType.MUSLIN, FabricType.WOOL, FabricType.BOILED_WOOL -> FabricGroup.WOVEN
        FabricType.INTERFACING, FabricType.SOFTSHELL, FabricType.OTHER -> null
    }

/**
 * SPEC 4.5: what a notion is, stored by name in `fabric.notionKind` (null = a fabric). [inPieces]: its amounts are whole
 * pieces, else cm like a fabric's. Declaration order = menu order within each unit.
 */
enum class NotionKind(val inPieces: Boolean) {
    BUTTONS(true), ZIPPER(true), THREAD(true), OTHER(true),
    ELASTIC(false), ENDLESS_ZIPPER(false), HOOK_AND_LOOP(false), TAPE(false),
}

/** SPEC 4.4: a fabric's main colour, stored by name in `fabric.colour` ("" = none). Declaration order = swatch order. */
enum class FabricColour { WHITE, BEIGE, BROWN, GREY, BLACK, BLUE, GREEN, YELLOW, ORANGE, RED, PINK, PURPLE, MULTICOLOUR }

/** SPEC 4.4: a fabric's pattern, stored by name in `fabric.print` ("" = none). Declaration order = list order. */
enum class FabricPattern { PLAIN, MELANGE, STRIPES, DOTS, STARS, FLORAL, MOTIF, PANEL, GEOMETRIC, OTHER }

/** The stored name back to its value; anything else (empty, or text from before 2026-12-02) is none. */
inline fun <reified T : Enum<T>> enumOrNull(name: String): T? = enumValues<T>().firstOrNull { it.name == name }

/** SPEC 4.3. Declaration order = chip order. */
enum class PurchaseCategory { FABRIC, NOTIONS, PATTERNS, TOOLS, MACHINES, OTHER }

/** SPEC 5.1 */
enum class MachineType { SEWING_MACHINE, OVERLOCKER, COVERSTITCH, EMBROIDERY, OTHER }
