package at.mtr.sewfar.ui

import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

/** Taps the overview row of [tab] (a LibraryTab name) once the overview has slid in (SPEC 2). */
fun AndroidComposeTestRule<*, *>.openRoomList(tab: String) {
    waitUntil(5_000) { onAllNodesWithTag("room-$tab").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("room-$tab").performScrollTo().performClick()
}
