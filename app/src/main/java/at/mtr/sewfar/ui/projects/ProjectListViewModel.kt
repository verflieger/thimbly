package at.mtr.sewfar.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.data.db.doneOn
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.data.coverOf
import at.mtr.sewfar.domain.Durations
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.SearchText
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.coloursOf
import at.mtr.sewfar.domain.enumOrNull
import at.mtr.sewfar.ui.common.label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One row of the project list (SPEC 3.1). */
data class ProjectSummary(
    val id: String,
    val name: String,
    val status: ProjectStatus,
    val personName: String?,
    val patternNames: List<String>,
    /** Total time of finished entries; [runningSince] adds the running one. */
    val timeMillis: Long,
    val runningSince: Long?,
    val coverPhotoId: String?,
    /** Shown on a Done tile (SPEC 3.1). */
    val finishedOn: LocalDate? = null,
    val tags: List<String> = emptyList(),
    /** Everything search looks at (SPEC 3.1). */
    val searchFields: List<String> = emptyList(),
)

data class ProjectListState(
    val loaded: Boolean = false,
    /** The search that [sections] answer; what is typed can be ahead of it. */
    val query: String = "",
    val sections: Map<ProjectStatus, List<ProjectSummary>> = emptyMap(),
    val collapsed: Set<ProjectStatus> = emptySet(),
    val isEmpty: Boolean = true,
    /** Shown while the search field is empty (SPEC 3.1): tags and people of the projects, a tap searches for one. */
    val suggestedTags: List<String> = emptyList(),
    val suggestedPeople: List<String> = emptyList(),
    /** The "Back up automatically?" card (SPEC 8.2). */
    val backupReminder: Boolean = false,
)

/** SPEC 8.2: the reminder shows from this many projects on, and "Not now" hides it this long. */
const val BackupReminderMinProjects = 3
const val BackupReminderSnoozeMillis = 30L * 24 * 60 * 60 * 1000

/** Sections in the order shown (SPEC 3.1). */
val SectionOrder = listOf(ProjectStatus.IN_PROGRESS, ProjectStatus.PLANNED, ProjectStatus.DONE)

class ProjectListViewModel(private val container: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")

    private val summaries = combine(
        container.projects.observeAll(),
        container.persons.observeAll(),
        container.projects.observeAllTime(),
        container.photos.observeAllOfType(PhotoOwner.PROJECT),
        combine(container.projects.observeAllPatternNames(), container.projects.observeAllTags(), container.projects.observeAllFabricNames()) { p, t, f ->
            Triple(p, t, f)
        },
    ) { projects, persons, time, photos, (patternNames, tags, fabricNames) ->
        val personById = persons.associateBy { it.id }
        val timeByProject = time.groupBy { it.projectId }
        val photosByProject = photos.groupBy { it.ownerId }
        projects.map { p ->
            val entries = timeByProject[p.id].orEmpty()
            val personName = p.personId?.let(personById::get)?.name
            val projectTags = tags[p.id].orEmpty()
            ProjectSummary(
                id = p.id, name = p.name, status = p.status,
                personName = personName,
                patternNames = patternNames[p.id].orEmpty().map { it.name },
                timeMillis = Durations.total(entries.filter { it.endedAt != null }.map { it.startedAt to it.endedAt }, 0),
                runningSince = entries.firstOrNull { it.endedAt == null }?.startedAt,
                coverPhotoId = coverOf(photosByProject[p.id].orEmpty(), p.coverPhotoId),
                finishedOn = p.doneOn,
                tags = projectTags,
                // The project's own size only counts while it is shown, i.e. without patterns (SPEC 3.2).
                searchFields = listOfNotNull(p.name, personName, p.size.takeIf { patternNames[p.id].isNullOrEmpty() }, p.notes) + projectTags +
                    patternNames[p.id].orEmpty().flatMap { listOf(it.name, it.size, it.adjustments) } +
                    // Translated here, in the app's language when the data last changed (a language switch catches up then).
                    fabricNames[p.id].orEmpty().flatMap { f ->
                        listOfNotNull(
                            f.name, f.type?.let { container.string(it.label) }, f.material?.let { container.string(it.label) }, f.notionKind?.let { container.string(it.label) }, f.size,
                            enumOrNull<FabricPattern>(f.print)?.let { container.string(it.label) },
                        ) + coloursOf(f.colour).map { container.string(it.label) }
                    },
            )
        }
    }

    private val backupReminderDue = combine(
        container.settings.autoBackupFolder, container.settings.backupReminderOff, container.settings.backupReminderSnoozedUntil,
    ) { folder, off, snoozedUntil -> folder == null && !off && container.time.nowMillis() >= snoozedUntil }

    val state: StateFlow<ProjectListState> = combine(
        summaries, query, container.settings.collapsedSections, backupReminderDue,
    ) { all, q, collapsed, reminderDue ->
        val matching = all.filter { SearchText.matches(q, it.searchFields) }
        ProjectListState(
            loaded = true,
            query = q,
            // A running timer puts its project first.
            sections = matching.sortedByDescending { it.runningSince != null }.groupBy { it.status },
            collapsed = if (q.isBlank()) collapsed else emptySet(),
            isEmpty = all.isEmpty(),
            suggestedTags = all.flatMap { it.tags }.distinctBy { SearchText.fold(it) }.sortedBy { SearchText.fold(it) },
            suggestedPeople = all.mapNotNull { it.personName?.takeIf(String::isNotBlank) }.distinct().sortedBy { SearchText.fold(it) },
            backupReminder = reminderDue && all.size >= BackupReminderMinProjects,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectListState())

    fun setCollapsed(status: ProjectStatus, collapsed: Boolean) {
        container.saving.save { container.settings.setSectionCollapsed(status, collapsed) }
    }

    fun snoozeBackupReminder() {
        container.saving.save { container.settings.snoozeBackupReminder(container.time.nowMillis() + BackupReminderSnoozeMillis) }
    }

    fun turnOffBackupReminder() {
        container.saving.save { container.settings.setBackupReminderOff(true) }
    }

    /** Tells [onDone] whether it worked, also if the page was left or recreated meanwhile. */
    fun useBackupFolder(folder: android.net.Uri, onDone: (Boolean) -> Unit) {
        container.appScope.launch { onDone(container.useAutoBackupFolder(folder)) }
    }

    /** Gives the new project's ID, null if it could not be stored. */
    fun create(name: String): Deferred<String?> = container.saving.save { container.projects.create(name) }

    fun startTimer(id: String) {
        container.saving.save { container.projects.startTimer(id) }
    }

    fun stopTimer(id: String) {
        container.saving.save { container.projects.stopTimer(id) }
    }
}
