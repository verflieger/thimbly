package at.mtr.sewfar.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.domain.ProjectStatus
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    // A damaged file means default settings; without this, the app would crash on every start.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** User preferences (SPEC 9). In the backup except the automatic backup's folder and status (SPEC 8.1). */
class SettingsRepository(private val store: DataStore<Preferences>) {
    /** Material You colours from the wallpaper instead of SewFar's own scheme (SPEC 1). */
    val dynamicColor: Flow<Boolean> = store.data.map { it[DynamicColor] ?: false }

    suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { it[DynamicColor] = enabled }
    }

    /** New photos at up to 4096 px instead of 2048 px (SPEC 3.5). */
    val finePhotos: Flow<Boolean> = store.data.map { it[FinePhotos] ?: false }

    suspend fun setFinePhotos(enabled: Boolean) {
        store.edit { it[FinePhotos] = enabled }
    }

    /** Timer and times on projects (SPEC 3.3, 9); off for people who don't track time. */
    val trackTime: Flow<Boolean> = store.data.map { it[TrackTime] ?: true }

    suspend fun setTrackTime(enabled: Boolean) {
        store.edit { it[TrackTime] = enabled }
    }

    /**
     * Collapsed sections of the project list (SPEC 3.1); Done and Abandoned are collapsed until the user opens them.
     * Abandoned has a key of its own: a set stored before it existed says nothing about it.
     */
    val collapsedSections: Flow<Set<ProjectStatus>> = store.data.map { prefs ->
        val stored = prefs[CollapsedSections]?.mapNotNull { name -> ProjectStatus.entries.firstOrNull { it.name == name } }?.toSet()
            ?: setOf(ProjectStatus.DONE)
        if (prefs[AbandonedOpen] == true) stored - ProjectStatus.ABANDONED else stored + ProjectStatus.ABANDONED
    }

    suspend fun setSectionCollapsed(status: ProjectStatus, collapsed: Boolean) {
        store.edit { prefs ->
            if (status == ProjectStatus.ABANDONED) {
                prefs[AbandonedOpen] = !collapsed
                return@edit
            }
            val current = prefs[CollapsedSections] ?: setOf(ProjectStatus.DONE.name)
            prefs[CollapsedSections] = if (collapsed) current + status.name else current - status.name
        }
    }

    /** ISO 4217 code of the purchases' currency (SPEC 4.3, 9); null = the phone's currency. */
    val currency: Flow<String?> = store.data.map { it[Currency] }

    suspend fun setCurrency(code: String) {
        store.edit { it[Currency] = code }
    }

    /** How lengths are shown and typed (SPEC 9); null = not chosen, by the phone's region. */
    val units: Flow<LengthUnits?> = store.data.map { prefs -> LengthUnits.entries.firstOrNull { it.name == prefs[Units] } }

    /** Null = back to the phone's region. */
    suspend fun setUnits(units: LengthUnits?) {
        store.edit { if (units == null) it.remove(Units) else it[Units] = units.name }
    }

    /**
     * Metric for the data of an app from before the setting, also from its backup, as an update or a new phone may not change
     * what is shown where the phone's region has inches (SPEC 8.1, 9). A choice already made stays.
     */
    suspend fun keepMetric() {
        store.edit { if (Units !in it) it[Units] = LengthUnits.METRIC.name }
    }

    /** Back to "the phone's currency" (a restored backup that had no explicit one, SPEC 8.1). */
    suspend fun clearCurrency() {
        store.edit { it.remove(Currency) }
    }

    /** Applies the settings a restored backup carried (SPEC 8.1); null keeps the current value. */
    suspend fun restore(
        dynamicColor: Boolean?, currency: String?, trackTime: Boolean?, finePhotos: Boolean?, collapsedSections: Set<ProjectStatus>?,
    ) {
        store.edit { prefs ->
            dynamicColor?.let { prefs[DynamicColor] = it }
            currency?.let { prefs[Currency] = it }
            trackTime?.let { prefs[TrackTime] = it }
            finePhotos?.let { prefs[FinePhotos] = it }
            collapsedSections?.let { set ->
                prefs[CollapsedSections] = set.map { it.name }.toSet()
                prefs[AbandonedOpen] = ProjectStatus.ABANDONED !in set
            }
        }
    }

    // ---- Long timer stops (SPEC 3.3); not a setting, so not in backups ----

    /** IDs of time entries stopped after a long run whose question is not answered yet. */
    val pendingLongStops: Flow<Set<String>> = store.data.map { it[PendingLongStops].orEmpty() }

    suspend fun addPendingLongStops(ids: Collection<String>) {
        store.edit { it[PendingLongStops] = it[PendingLongStops].orEmpty() + ids }
    }

    suspend fun removePendingLongStops(ids: Collection<String>) {
        store.edit { it[PendingLongStops] = it[PendingLongStops].orEmpty() - ids.toSet() }
    }

    // ---- Automatic backup (SPEC 8.2) ----

    /** SAF tree URI of the chosen folder; null = automatic backup off. */
    val autoBackupFolder: Flow<String?> = store.data.map { it[AutoBackupFolder] }
    val lastAutoBackupAt: Flow<Long?> = store.data.map { it[LastAutoBackupAt] }
    val lastAutoBackupError: Flow<String?> = store.data.map { it[LastAutoBackupError] }

    suspend fun setAutoBackupFolder(uri: String?) {
        store.edit { prefs ->
            if (uri == null) prefs.remove(AutoBackupFolder) else prefs[AutoBackupFolder] = uri
            prefs.remove(LastAutoBackupError)
        }
    }

    /** A success updates the last run and clears the error; a failure keeps the last success and stores the error. */
    suspend fun recordAutoBackup(success: Boolean, error: String?, at: Long) {
        store.edit { prefs ->
            if (success) {
                prefs[LastAutoBackupAt] = at
                prefs.remove(LastAutoBackupError)
            } else {
                prefs[LastAutoBackupError] = error.orEmpty()
            }
        }
    }

    /**
     * Backups that were started but not completed, e.g. because Android killed the app: [ManualBackup] or the name of an
     * automatic one. A name whose file is gone may stay: it does no harm, and the file may be in a folder that is chosen
     * again later.
     */
    val unfinishedBackups: Flow<Set<String>> = store.data.map { it[UnfinishedBackups].orEmpty() }

    /** Only an [IOException] (e.g. storage full) is ignored, as a note must not stop a backup; a stopped job must still stop. */
    suspend fun noteBackupUnfinished(name: String, unfinished: Boolean) {
        try {
            store.edit { prefs ->
                val names = prefs[UnfinishedBackups].orEmpty()
                prefs[UnfinishedBackups] = if (unfinished) names + name else names - name
            }
        } catch (_: IOException) { }
    }

    // ---- Backup reminder on home (SPEC 8.2); stays on the phone, not in the backup ----

    val backupReminderOff: Flow<Boolean> = store.data.map { it[BackupReminderOff] ?: false }
    val backupReminderSnoozedUntil: Flow<Long> = store.data.map { it[BackupReminderSnoozedUntil] ?: 0L }

    suspend fun snoozeBackupReminder(until: Long) {
        store.edit { it[BackupReminderSnoozedUntil] = until }
    }

    suspend fun setBackupReminderOff(off: Boolean) {
        store.edit { it[BackupReminderOff] = off }
    }

    companion object {
        /** "Save backup" in [unfinishedBackups]; its file is wherever the user put it. */
        const val ManualBackup = "manual"

        private val BackupReminderOff = booleanPreferencesKey("backup_reminder_off")
        private val BackupReminderSnoozedUntil = longPreferencesKey("backup_reminder_snoozed_until")
        private val AutoBackupFolder = stringPreferencesKey("auto_backup_folder")
        private val LastAutoBackupAt = longPreferencesKey("last_auto_backup_at")
        private val LastAutoBackupError = stringPreferencesKey("last_auto_backup_error")
        private val UnfinishedBackups = stringSetPreferencesKey("unfinished_auto_backups")
        private val Currency = stringPreferencesKey("currency")
        private val Units = stringPreferencesKey("units")
        private val AbandonedOpen = booleanPreferencesKey("abandoned_open")
        private val CollapsedSections = stringSetPreferencesKey("collapsed_sections")
        private val DynamicColor = booleanPreferencesKey("dynamic_color")
        private val FinePhotos = booleanPreferencesKey("fine_photos")
        private val TrackTime = booleanPreferencesKey("track_time")
        private val PendingLongStops = stringSetPreferencesKey("pending_long_stops")

        fun create(context: Context) = SettingsRepository(context.applicationContext.dataStore)
    }
}
