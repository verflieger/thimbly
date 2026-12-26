package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.data.db.LinkedPattern
import at.mtr.sewfar.data.db.LinkedSetup
import at.mtr.sewfar.data.db.LinkedTag
import at.mtr.sewfar.data.db.PersonEntity
import at.mtr.sewfar.data.db.PhotoEntity
import at.mtr.sewfar.data.db.ProjectEntity
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.TimeEntryEntity
import at.mtr.sewfar.data.db.endedOn
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.Measurements
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class ProjectDetailState(
    val loaded: Boolean = false,
    val project: ProjectEntity? = null,
    val person: PersonEntity? = null,
    val patterns: List<LinkedPattern> = emptyList(),
    val fabrics: List<LinkedFabric> = emptyList(),
    val setups: List<LinkedSetup> = emptyList(),
    val tags: List<LinkedTag> = emptyList(),
    val time: List<TimeEntryEntity> = emptyList(),
    val photos: List<PhotoEntity> = emptyList(),
    /** The person's measurements: the newest, or once Done or Abandoned, those valid on the finish date (SPEC 3.2). */
    val measurements: Measurements? = null,
) {
    val coverPhotoId: String? get() = coverOf(photos, project?.coverPhotoId)
    val running: TimeEntryEntity? get() = time.firstOrNull { it.endedAt == null }
}

private data class Links(
    val patterns: List<LinkedPattern>, val setups: List<LinkedSetup>, val tags: List<LinkedTag>, val fabrics: List<LinkedFabric>,
)

/** What the project page shows (SPEC 3.2) and its writes that span several repositories. */
class ProjectPage(
    private val db: SewFarDatabase,
    private val projects: ProjectRepository,
    private val persons: PersonRepository,
    private val patterns: PatternRepository,
    private val machines: MachineRepository,
    private val fabrics: FabricRepository,
    private val photos: PhotoRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun state(id: String): Flow<ProjectDetailState> {
        val measurements = projects.observe(id).map { it?.personId to it?.endedOn }.distinctUntilChanged()
            .flatMapLatest { (personId, finishedOn) ->
                if (personId == null) flowOf(null)
                else persons.observeMeasurements(personId).map { all -> all.firstOrNull { finishedOn == null || it.measuredOn <= finishedOn } }
            }
        return combine(
            projects.observe(id),
            persons.observeAll(),
            combine(projects.observePatterns(id), projects.observeSetups(id), projects.observeTags(id), projects.observeFabrics(id)) { p, s, t, f ->
                Links(p, s, t, f)
            },
            combine(projects.observeTime(id), measurements) { t, m -> t to m },
            photos.observe(PhotoOwner.PROJECT, id),
        ) { project, allPersons, links, (time, m), projectPhotos ->
            ProjectDetailState(
                loaded = true, project = project, person = allPersons.firstOrNull { it.id == project?.personId },
                patterns = links.patterns, fabrics = links.fabrics, setups = links.setups, tags = links.tags, time = time, photos = projectPhotos, measurements = m,
            )
        }
    }

    /** "New person" from the project's picker (SPEC 4.2): creates and links them. */
    suspend fun createPerson(id: String, name: String, notes: String, measurementsCm: Map<String, Double>, measuredOn: LocalDate) = db.withTransaction {
        val personId = persons.create(name, notes, measurementsCm, measuredOn)
        projects.edit(id) { it.copy(personId = personId) }
    }

    /** "New pattern" from the project's picker (SPEC 4.1): creates it, links it and returns its ID (the photo follows). */
    suspend fun createPattern(id: String, pattern: NewPattern): String = db.withTransaction {
        patterns.create(pattern).also { projects.addPattern(id, it) }
    }

    /** "New fabric" from the project's picker (SPEC 4.4): creates it, links it and returns its ID (the photo follows). */
    suspend fun createFabric(id: String, fabric: NewFabric): String = db.withTransaction {
        fabrics.create(fabric).also { projects.addFabric(id, it) }
    }

    /**
     * Creates a setup with its [values] on [machineId] (or on a new machine named [newMachineName] of [newMachineType]),
     * links it and returns its ID.
     */
    suspend fun createSetup(
        id: String, title: String, machineId: String?, newMachineName: String? = null, newMachineType: MachineType? = null,
        values: Map<String, String> = emptyMap(), notes: String = "",
    ): String = db.withTransaction {
        // One transaction: a crash never leaves an empty machine or an unlinked setting.
        val machine = machineId ?: machines.create(newMachineName.orEmpty(), requireNotNull(newMachineType) { "A new machine needs its type (SPEC 5.1)" })
        machines.createSetup(machine, title, values, notes).also { projects.addSetup(id, it) }
    }
}
