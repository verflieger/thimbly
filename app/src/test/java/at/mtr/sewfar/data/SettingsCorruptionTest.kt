package at.mtr.sewfar.data

import android.app.Application
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC 9: a damaged settings file means default settings, not a crash on every start. The app's DataStore is one per
 * process, so this test needs its own: a plain Application doesn't open it first, and the extra instrumented package
 * gives the class a Robolectric class loader that no other test has used.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, instrumentedPackages = ["at.mtr.sewfar.settingscorruption"])
class SettingsCorruptionTest {
    @Test
    fun aDamagedFileFallsBackToTheDefaults() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.preferencesDataStoreFile("settings").apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(64) { -1 })
        val settings = SettingsRepository.create(context)
        assertFalse(settings.finePhotos.first())
        settings.setFinePhotos(true)
        assertTrue(settings.finePhotos.first())
    }
}
