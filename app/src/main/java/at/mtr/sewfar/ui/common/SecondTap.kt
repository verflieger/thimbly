package at.mtr.sewfar.ui.common

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

private var closedAt = 0L

/** In a dialog: the second tap of a double tap that closes it presses nothing in the window behind, see [isSecondTap]. */
@Composable
fun IgnoreSecondTap() {
    DisposableEffect(Unit) { onDispose { closedAt = SystemClock.uptimeMillis() } }
}

/** Whether this touch starts so soon after a dialog closed that it was meant for the dialog. */
fun MotionEvent.isSecondTap(): Boolean =
    actionMasked == MotionEvent.ACTION_DOWN && eventTime < closedAt + ViewConfiguration.getDoubleTapTimeout()

/** For a dialog that others open on top of; `MainActivity` does the same for the pages. */
internal fun Window.dropSecondTaps() {
    val inner = callback
    callback = object : Window.Callback by inner {
        // Without its start, the views ignore the rest of the touch.
        override fun dispatchTouchEvent(event: MotionEvent) = event.isSecondTap() || inner.dispatchTouchEvent(event)
    }
}
