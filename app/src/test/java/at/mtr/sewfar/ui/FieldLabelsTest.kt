package at.mtr.sewfar.ui

import at.mtr.sewfar.domain.MachineTemplates
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.ui.common.fieldLabel
import org.junit.Test

/** SPEC 5.2: every setting field of every machine type has a label (fieldLabel throws for an unknown key). */
class FieldLabelsTest {
    @Test
    fun everyFieldHasALabel() {
        MachineType.entries.flatMap(MachineTemplates::of).forEach { fieldLabel(it) }
    }
}
