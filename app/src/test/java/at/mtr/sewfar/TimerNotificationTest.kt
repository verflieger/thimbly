package at.mtr.sewfar

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.LongTimerMillis
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.db.TimeEntryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** SPEC 3.3: the running timer shows as a notification with the project's name and goes away when it stops. */
@RunWith(RobolectricTestRunner::class)
class TimerNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val t = TestDb()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun tearDown() { scope.cancel(); t.close() }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) { check(System.currentTimeMillis() < end) { "timed out" }; Thread.sleep(20) }
    }

    /** SPEC 3.3: the question is stored with the stop, not by a screen that Android may close first. */
    @Test
    fun aLongStopIsStoredWithoutAnyScreen() = runBlocking {
        val container = (context as SewFarApp).container
        val id = container.projects.create("Coat")
        val start = System.currentTimeMillis() - LongTimerMillis
        container.database.projectDao().insertTime(TimeEntryEntity("long", id, startedAt = start, createdAt = start, updatedAt = start))
        container.projects.stopTimer(id)
        assertTrue("long" in container.settings.pendingLongStops.first())
        container.settings.removePendingLongStops(listOf("long")) // the DataStore outlives the test
    }

    @Test
    fun showsWhileATimerRunsOnceAllowed() {
        val notification = TimerNotification(context, t.projects.observeRunning()).also { it.start(scope) }
        val id = runBlocking { t.projects.create("Hoodie").also { t.projects.startTimer(it) } }
        Thread.sleep(300)
        assertTrue("not allowed: nothing shown", manager.allNotifications.isEmpty())
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        notification.refresh() // as after "Allow"
        waitUntil { manager.allNotifications.isNotEmpty() }
        val n = manager.allNotifications.single()
        assertEquals("Hoodie", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertTrue(n.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("Stop", n.actions.single().title)
        runBlocking { t.projects.stopTimer(id) }
        waitUntil { manager.allNotifications.isEmpty() }
    }
}
