package at.mtr.sewfar.ui.common

import androidx.annotation.StringRes
import at.mtr.sewfar.R
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.PurchaseCategory

/** The units of lengths in Settings (SPEC 9). */
@get:StringRes
val LengthUnits.label: Int get() = if (this == LengthUnits.INCHES) R.string.units_inches else R.string.units_metric

@get:StringRes
val ProjectStatus.label: Int
    get() = when (this) {
        ProjectStatus.PLANNED -> R.string.status_planned
        ProjectStatus.IN_PROGRESS -> R.string.status_in_progress
        ProjectStatus.DONE -> R.string.status_done
        ProjectStatus.ABANDONED -> R.string.status_abandoned
    }

@get:StringRes
val MachineType.label: Int
    get() = when (this) {
        MachineType.SEWING_MACHINE -> R.string.mtype_sewing_machine
        MachineType.OVERLOCKER -> R.string.mtype_overlocker
        MachineType.COVERSTITCH -> R.string.mtype_coverstitch
        MachineType.EMBROIDERY -> R.string.mtype_embroidery
        MachineType.OTHER -> R.string.mtype_other
    }

@get:StringRes
val GarmentType.label: Int
    get() = when (this) {
        GarmentType.DRESS -> R.string.garment_dress
        GarmentType.SKIRT -> R.string.garment_skirt
        GarmentType.T_SHIRT -> R.string.garment_t_shirt
        GarmentType.HOODIE -> R.string.garment_hoodie
        GarmentType.TOP -> R.string.garment_top
        GarmentType.TROUSERS -> R.string.garment_trousers
        GarmentType.JACKET -> R.string.garment_jacket
        GarmentType.BAG -> R.string.garment_bag
        GarmentType.OTHER -> R.string.garment_other
    }

@get:StringRes
val PurchaseCategory.label: Int
    get() = when (this) {
        PurchaseCategory.FABRIC -> R.string.pcat_fabric
        PurchaseCategory.NOTIONS -> R.string.pcat_notions
        PurchaseCategory.PATTERNS -> R.string.pcat_patterns
        PurchaseCategory.TOOLS -> R.string.pcat_tools
        PurchaseCategory.MACHINES -> R.string.pcat_machines
        PurchaseCategory.OTHER -> R.string.pcat_other
    }

/** Names of setting fields (SPEC 5.2); keys match `MachineTemplates`. */
@StringRes
fun fieldLabel(key: String): Int = when (key) {
    "stitch" -> R.string.field_stitch
    "stitch_length" -> R.string.field_stitch_length
    "stitch_width" -> R.string.field_stitch_width
    "needle_tension" -> R.string.field_needle_tension
    "foot" -> R.string.field_foot
    "presser_foot_pressure" -> R.string.field_presser_foot_pressure
    "needle", "needles_used" -> R.string.field_needle // needles_used: the coverstitch's old "Needles used", renamed (SPEC 5.2)
    "upper_thread" -> R.string.field_upper_thread
    "bobbin_thread" -> R.string.field_bobbin_thread
    "thread_left_needle" -> R.string.field_thread_left_needle
    "thread_right_needle" -> R.string.field_thread_right_needle
    "thread_upper_looper" -> R.string.field_thread_upper_looper
    "thread_lower_looper" -> R.string.field_thread_lower_looper
    "needle_thread" -> R.string.field_needle_thread
    "looper_thread" -> R.string.field_looper_thread
    "threads" -> R.string.field_threads
    "tension_left_needle" -> R.string.field_tension_left_needle
    "tension_right_needle" -> R.string.field_tension_right_needle
    "tension_upper_looper" -> R.string.field_tension_upper_looper
    "tension_lower_looper" -> R.string.field_tension_lower_looper
    "differential_feed" -> R.string.field_differential_feed
    "cutting_width" -> R.string.field_cutting_width
    "looper_tension" -> R.string.field_looper_tension
    "looper_tension_lever" -> R.string.field_looper_tension_lever
    "hoop" -> R.string.field_hoop
    "stabilizer" -> R.string.field_stabilizer
    else -> error("Unknown field $key")
}

val FabricType.label: Int
    get() = when (this) {
        FabricType.JERSEY -> R.string.fabric_jersey
        FabricType.SWEAT -> R.string.fabric_sweat
        FabricType.RIBBING -> R.string.fabric_ribbing
        FabricType.FRENCH_TERRY -> R.string.fabric_french_terry
        FabricType.VELOUR -> R.string.fabric_velour
        FabricType.WOVEN -> R.string.fabric_woven
        FabricType.DENIM -> R.string.fabric_denim
        FabricType.CORDUROY -> R.string.fabric_corduroy
        FabricType.CANVAS -> R.string.fabric_canvas
        FabricType.JACQUARD -> R.string.fabric_jacquard
        FabricType.MUSLIN -> R.string.fabric_muslin
        FabricType.FLEECE -> R.string.fabric_fleece
        FabricType.BOILED_WOOL -> R.string.fabric_boiled_wool
        FabricType.INTERFACING -> R.string.fabric_interfacing
        FabricType.SOFTSHELL -> R.string.fabric_softshell
    }

val NotionKind.label: Int
    get() = when (this) {
        NotionKind.BUTTONS -> R.string.notion_buttons
        NotionKind.ZIPPER -> R.string.notion_zipper
        NotionKind.THREAD -> R.string.notion_thread
        NotionKind.OTHER -> R.string.notion_other
        NotionKind.ELASTIC -> R.string.notion_elastic
        NotionKind.ENDLESS_ZIPPER -> R.string.notion_endless_zipper
        NotionKind.HOOK_AND_LOOP -> R.string.notion_hook_and_loop
        NotionKind.TAPE -> R.string.notion_tape
    }

/** Shown under the name in the kind menu (SPEC 4.5): "where does this go?". */
val NotionKind.hint: Int?
    get() = when (this) {
        NotionKind.THREAD -> R.string.notion_thread_hint
        NotionKind.ENDLESS_ZIPPER -> R.string.notion_endless_zipper_hint
        NotionKind.TAPE -> R.string.notion_tape_hint
        else -> null
    }

val FabricMaterial.label: Int
    get() = when (this) {
        FabricMaterial.COTTON -> R.string.fabric_cotton
        FabricMaterial.LINEN -> R.string.fabric_linen
        FabricMaterial.VISCOSE -> R.string.fabric_viscose
        FabricMaterial.WOOL -> R.string.fabric_wool
        FabricMaterial.SILK -> R.string.fabric_silk
        FabricMaterial.POLYESTER -> R.string.fabric_polyester
    }

val FabricColour.label: Int
    get() = when (this) {
        FabricColour.WHITE -> R.string.fabric_colour_white
        FabricColour.BEIGE -> R.string.fabric_colour_beige
        FabricColour.BROWN -> R.string.fabric_colour_brown
        FabricColour.GREY -> R.string.fabric_colour_grey
        FabricColour.BLACK -> R.string.fabric_colour_black
        FabricColour.BLUE -> R.string.fabric_colour_blue
        FabricColour.GREEN -> R.string.fabric_colour_green
        FabricColour.YELLOW -> R.string.fabric_colour_yellow
        FabricColour.ORANGE -> R.string.fabric_colour_orange
        FabricColour.RED -> R.string.fabric_colour_red
        FabricColour.PINK -> R.string.fabric_colour_pink
        FabricColour.PURPLE -> R.string.fabric_colour_purple
        FabricColour.MULTICOLOUR -> R.string.fabric_colour_multicolour
    }

val FabricPattern.label: Int
    get() = when (this) {
        FabricPattern.PLAIN -> R.string.fabric_pattern_plain
        FabricPattern.MELANGE -> R.string.fabric_pattern_melange
        FabricPattern.STRIPES -> R.string.fabric_pattern_stripes
        FabricPattern.DOTS -> R.string.fabric_pattern_dots
        FabricPattern.STARS -> R.string.fabric_pattern_stars
        FabricPattern.FLORAL -> R.string.fabric_pattern_floral
        FabricPattern.MOTIF -> R.string.fabric_pattern_motif
        FabricPattern.PANEL -> R.string.fabric_pattern_panel
        FabricPattern.GEOMETRIC -> R.string.fabric_pattern_geometric
        FabricPattern.OTHER -> R.string.fabric_pattern_other
    }
