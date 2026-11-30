package at.mtr.sewfar

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import at.mtr.sewfar.data.db.RunningTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * SPEC 3.3: while a timer runs, an ongoing notification counts up with the project's name and a Stop button (on
 * Android 16 also as a chip in the status bar). Shown only if notifications are allowed; nothing else depends on it.
 */
class TimerNotification(private val context: Context, private val running: Flow<RunningTimer?>) {
    private val manager = NotificationManagerCompat.from(context)
    private val refreshes = MutableStateFlow(0)

    fun start(scope: CoroutineScope) {
        manager.createNotificationChannel(
            NotificationChannel(Channel, context.getString(R.string.notification_channel_timer), NotificationManager.IMPORTANCE_LOW),
        )
        // Distinct: Room re-emits on every project write, which would bring back a notification the user swiped away.
        scope.launch { combine(running.distinctUntilChanged(), refreshes) { timer, _ -> timer }.collect(::show) }
    }

    /** Shows the notification again, e.g. right after notifications were allowed while the timer runs. */
    fun refresh() {
        refreshes.value++
    }

    private fun show(timer: RunningTimer?) {
        if (timer == null) return manager.cancel(Id)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            // Like the launcher icon: brings the open task to the front as it is instead of stacking a second screen.
            context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getBroadcast(
            context, 0, Intent(context, StopTimerReceiver::class.java).putExtra(ExtraProject, timer.projectId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, Channel)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(timer.name.ifBlank { context.getString(R.string.project_untitled) })
            .setWhen(timer.startedAt).setShowWhen(true).setUsesChronometer(true)
            .setOngoing(true).setSilent(true).setRequestPromotedOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.timer_stop), stop)
            .build()
        // Notifications can be switched off at any moment; the timer itself never depends on them.
        runCatching { manager.notify(Id, notification) }.onFailure { Log.w("SewFar", "Timer notification refused", it) }
    }

    companion object {
        const val Id = 1
        const val Channel = "timer"
        const val ExtraProject = "projectId"
    }
}

/** The notification's Stop button: stops the timer; a long run is stored and asked about when Thimbly is open. */
class StopTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val projectId = intent.getStringExtra(TimerNotification.ExtraProject) ?: return
        val container = (context.applicationContext as SewFarApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                val long = container.projects.stopTimer(projectId, ask = false)
                if (long.isNotEmpty()) container.settings.addPendingLongStops(long.map { it.id })
            } finally {
                pending.finish()
            }
        }
    }
}
