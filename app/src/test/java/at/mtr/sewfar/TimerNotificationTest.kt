package at.mtr.sewfar

import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.data.LongTimerMillis
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.data.db.RunningTimer
import at.mtr.sewfar.data.db.TimeEntryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SPEC 3.3: the running timer shows as a notification with the project's name and goes away when it stops. */
@RunWith(RobolectricTestRunner::class)
class TimerNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val t = TestDb()

    @After fun tearDown() = t.close()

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

    /** With a plain Application: SewFarApp shows a notification of its own, which without a timer cancels this one. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Config(application = Application::class)
    @Test
    fun showsWhileATimerRunsOnceAllowed() = runTest {
        val seen = MutableStateFlow<RunningTimer?>(null) // what reached the notification; runCurrent() then lets it act on that
        val notification = TimerNotification(context, t.projects.observeRunning().onEach { seen.value = it }).also { it.start(backgroundScope) }
        val id = t.projects.create("Hoodie").also { t.projects.startTimer(it) }
        seen.first { it != null }
        runCurrent()
        assertTrue("not allowed: nothing shown", manager.allNotifications.isEmpty())
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        notification.refresh() // as after "Allow"
        runCurrent()
        val n = manager.allNotifications.single()
        assertEquals("Hoodie", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertTrue(n.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("Stop", n.actions.single().title)
        t.projects.stopTimer(id)
        seen.first { it == null }
        runCurrent()
        assertTrue(manager.allNotifications.isEmpty())
    }
}
