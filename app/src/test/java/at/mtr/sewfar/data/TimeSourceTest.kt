package at.mtr.sewfar.data

import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertTrue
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
            val before = LocalDate.now(ZoneId.of("Etc/GMT+12"))
            assertTrue(time.today() in before..LocalDate.now(ZoneId.of("Etc/GMT+12"))) // midnight may pass in between
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
