package at.mtr.sewfar

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.ui.SewFarRoot
import at.mtr.sewfar.ui.common.LocalUnits
import at.mtr.sewfar.ui.common.isSecondTap
import at.mtr.sewfar.ui.common.unitsOf
import at.mtr.sewfar.ui.photos.LocalPhotoLoader
import at.mtr.sewfar.ui.theme.SewFarTheme

class MainActivity : ComponentActivity() {
    // Notifications may have been allowed in the system settings meanwhile (SPEC 3.3).
    override fun onResume() {
        super.onResume()
        (application as SewFarApp).container.timerNotification.refresh()
    }

    override fun dispatchTouchEvent(event: MotionEvent) = event.isSecondTap() || super.dispatchTouchEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SewFarApp).container
        container.cutOffSaveCheck.start()
        setContent {
            val dynamicColor by container.settings.dynamicColor.collectAsStateWithLifecycle(initialValue = false)
            val units by container.units.collectAsStateWithLifecycle()
            SewFarTheme(dynamicColor = dynamicColor) {
                CompositionLocalProvider(LocalPhotoLoader provides container.photoLoader, LocalUnits provides unitsOf(units?.orElse(null))) {
                    // A page Android restores may show lengths, so it waits for their units; a new start opens the list, which has none.
                    if (units != null || savedInstanceState == null) SewFarRoot(container)
                }
            }
        }
    }
}
