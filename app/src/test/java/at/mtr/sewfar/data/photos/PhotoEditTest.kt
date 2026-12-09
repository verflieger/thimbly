package at.mtr.sewfar.data.photos

import at.mtr.sewfar.ui.photos.dragged
import org.junit.Assert.assertEquals
import org.junit.Test

/** SPEC 3.5: crop frame maths of the rotate-and-crop editor. */
class PhotoEditTest {
    private fun assertNear(expected: List<Float>, actual: List<Float>) =
        expected.zip(actual).forEach { (e, a) -> assertEquals(e, a, 1e-5f) }

    private fun PhotoEdit.frame() = listOf(left, top, right, bottom)

    @Test
    fun turningKeepsTheSameRegionOfThePhoto() {
        var edit = PhotoEdit(0, 0.1f, 0.2f, 0.6f, 0.9f)
        repeat(4) {
            val next = edit.turned()
            assertNear(edit.sourceCrop(), next.sourceCrop())
            edit = next
        }
        assertEquals(0, edit.quarterTurns)
        assertNear(listOf(0.1f, 0.2f, 0.6f, 0.9f), edit.frame())
    }

    @Test
    fun aQuarterTurnMapsTheTopOfTheTurnedPhotoToTheLeftOfTheOriginal() {
        assertNear(listOf(0f, 0f, 0.5f, 1f), PhotoEdit(1, 0f, 0f, 1f, 0.5f).sourceCrop())
    }

    @Test
    fun noChangeOnlyWithoutTurnAndCrop() {
        assertEquals(true, PhotoEdit.None.isNoChange)
        assertEquals(false, PhotoEdit.None.turned().isNoChange)
        assertEquals(false, PhotoEdit.None.copy(left = 0.2f).isNoChange)
    }

    @Test
    fun dragsStayInsideThePhotoAndKeepAMinimumSize() {
        val frame = PhotoEdit(0, 0.2f, 0.2f, 0.8f, 0.8f)
        assertNear(listOf(0.4f, 0.4f, 1f, 1f), dragged(frame, null, 0.5f, 0.5f).frame()) // move stops at the edge
        assertNear(listOf(0f, 0f, 0.8f, 0.8f), dragged(frame, 0, -1f, -1f).frame())
        assertNear(listOf(0.2f, 0.2f, 0.3f, 0.3f), dragged(frame, 2, -1f, -1f).frame()) // a tenth at least
        assertNear(listOf(0.2f, 0.1f, 0.9f, 0.8f), dragged(frame, 1, 0.1f, -0.1f).frame())
    }
}
