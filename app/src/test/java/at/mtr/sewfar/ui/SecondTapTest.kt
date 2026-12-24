package at.mtr.sewfar.ui

import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock

/**
 * The second tap of a double tap that closes a form presses nothing behind it. Compose's own taps go past the window, so
 * these are sent to the window itself, like a finger's.
 */
@RunWith(RobolectricTestRunner::class)
class SecondTapTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun Window.tap(at: Offset) {
        compose.runOnUiThread {
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, down, action, at.x, at.y, 0)
                callback.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        compose.waitForIdle()
    }
    private fun later() = ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun waitForTag(tag: String, count: Int = 1) = compose.waitUntil(5_000) { count(tag) == count }
    private fun centre(tag: String) = compose.onAllNodesWithTag(tag).onLast().fetchSemanticsNode().boundsInWindow.center

    private fun openPeople() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PEOPLE")
    }

    @Test
    fun `after Save, cancel or back the page behind takes only a later tap`() {
        runBlocking {
            val persons = (compose.activity.application as SewFarApp).container.persons
            persons.addMeasurements(persons.create("Lena"), mapOf("hips" to 90.0), LocalDate.now())
        }
        openPeople()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Lena").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Lena").performClick()
        waitForTag("measureAgain")
        val trash = centre("delete")
        val closings = listOf(
            { compose.onNodeWithTag("measure-waist").performTextInput("70"); compose.onNodeWithTag("dialogSave").performClick(); Unit },
            { compose.onNodeWithTag("dialogCancel").performClick(); Unit },
            { Espresso.pressBack() },
        )
        for (close in closings) {
            compose.onNodeWithTag("measureAgain").performScrollTo().performClick()
            waitForTag("dialogSave")
            later()
            close()
            waitForTag("dialogSave", 0)
            compose.activity.window.tap(trash)
            assertEquals(0, count("confirmDelete"))
        }
        later()
        compose.activity.window.tap(trash)
        assertEquals(1, count("confirmDelete"))
    }

    @Test
    fun `after a field's editor the form behind takes only a later tap`() {
        openPeople()
        compose.onNodeWithTag("add").performClick()
        waitForTag("dialogCancel")
        val form = ShadowDialog.getLatestDialog().window!!
        val cancel = centre("dialogCancel")
        compose.onNodeWithTag("add-notes").performScrollTo().performClick()
        waitForTag("dialogCancel", 2)
        later()
        compose.onAllNodesWithTag("dialogCancel").onLast().performClick()
        waitForTag("dialogCancel", 1)
        form.tap(cancel)
        assertEquals(1, count("dialogCancel"))
        later()
        form.tap(cancel)
        assertEquals(0, count("dialogCancel"))
    }
}
