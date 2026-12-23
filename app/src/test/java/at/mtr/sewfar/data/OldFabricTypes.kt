package at.mtr.sewfar.data

/** SPEC 4.4: every stored fabric type before 2026-12-23, none and an unknown one, with the type and material it becomes. */
val OldFabricTypes: Map<String?, Pair<String?, String?>> =
    listOf(
        "JERSEY", "SWEAT", "RIBBING", "FRENCH_TERRY", "VELOUR", "FLEECE", "DENIM", "CORDUROY", "CANVAS", "JACQUARD", "MUSLIN", "BOILED_WOOL",
        "INTERFACING", "SOFTSHELL", null, "SEQUINS",
    ).associateWith { it to null } + mapOf(
        "WOVEN_COTTON" to ("WOVEN" to "COTTON"), "LINEN" to ("WOVEN" to "LINEN"),
        "VISCOSE" to (null to "VISCOSE"), "SILK" to (null to "SILK"), "WOOL" to (null to "WOOL"), "OTHER" to (null to null),
    )
