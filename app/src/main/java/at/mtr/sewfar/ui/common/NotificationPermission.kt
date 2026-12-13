package at.mtr.sewfar.ui.common

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.platform.LocalContext
import at.mtr.sewfar.SewFarApp

/**
 * SPEC 3.3: starting a timer asks to allow notifications (for the running-timer notification) while they are not
 * allowed; Android itself stops asking after the second "Don't allow". Returns the function to call on start.
 */
@Composable
fun rememberAskForTimerNotification(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) (context.applicationContext as SewFarApp).container.timerNotification.refresh()
    }
    // Below Android 13 the permission doesn't exist: the request would return "denied" without asking.
    return { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationManagerCompat.from(context).areNotificationsEnabled()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
