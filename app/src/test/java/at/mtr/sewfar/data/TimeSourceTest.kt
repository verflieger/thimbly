package at.mtr.sewfar.data

import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeSourceTest {
    @Test
    fun todayFollowsATimeZoneChangeWhileTheAppRuns() {
        val original = TimeZone.getDefault()
        try {
            // 26 hours apart, so the two dates always differ.
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            val time = TimeSource()
            TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"))
            assertEquals(LocalDate.now(ZoneId.of("Etc/GMT+12")), time.today())
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
