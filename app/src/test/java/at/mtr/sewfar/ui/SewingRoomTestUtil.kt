package at.mtr.sewfar.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import org.junit.rules.ExternalResource

/** Taps the overview row of [tab] (a LibraryTab name) once the overview has slid in (SPEC 2). */
fun AndroidComposeTestRule<*, *>.openRoomList(tab: String) {
    waitUntil(5_000) { onAllNodesWithTag("room-$tab").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("room-$tab").performScrollTo().performClick()
}

/** A node of the dialog on top while a field's dialog is open over its form (SPEC 2): both use the same tags. */
fun AndroidComposeTestRule<*, *>.onTopDialog(tag: String) = onAllNodesWithTag(tag).onLast()

/** SPEC 2: the open date picker offers no day of next month; its arrow leaves the picked day as it is. */
fun AndroidComposeTestRule<*, *>.assertNoDayAfterToday() {
    onNodeWithContentDescription("next month", substring = true).performClick()
    val day = LocalDate.now().plusMonths(1).withDayOfMonth(15).format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH))
    waitUntil(5_000) { onAllNodes(hasText(day, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasText(day, substring = true)).assertIsNotEnabled()
}

/** Puts the phone in a time zone where it is noon, so the day can't change during a test that compares with today. */
class AtNoon : ExternalResource() {
    private val zone = TimeZone.getDefault()
    override fun before() = TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofHours(12 - Instant.now().atOffset(ZoneOffset.UTC).hour)))
    override fun after() = TimeZone.setDefault(zone)
}
