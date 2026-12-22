package at.mtr.sewfar.data

import java.time.LocalDate

/** Current time for timestamps and "today" (replaceable in tests). */
open class TimeSource {
    open fun nowMillis(): Long = System.currentTimeMillis()
    open fun today(): LocalDate = LocalDate.now()
}
