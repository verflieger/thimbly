package at.mtr.sewfar.ui.projects

import at.mtr.sewfar.ui.common.unitsOf
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.NewPattern
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.data.ProjectDetailState
import at.mtr.sewfar.data.patternCovers
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.data.fabricCovers
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.data.db.MachineEntity
import at.mtr.sewfar.data.db.PatternEntity
import at.mtr.sewfar.data.db.PersonEntity
import at.mtr.sewfar.data.db.SetupRow
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.domain.ProjectStatus
import android.content.res.Resources
import at.mtr.sewfar.ui.photos.OwnerPhotos
import java.io.OutputStream
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Choices for the pickers on the project screen. */
data class Choices(
    val persons: List<PersonEntity> = emptyList(),
    val patterns: List<PatternEntity> = emptyList(),
    val setups: List<SetupRow> = emptyList(),
    val machines: List<MachineEntity> = emptyList(),
    /** Pattern ID → cover photo ID (SPEC 3.5). */
    val patternCovers: Map<String, String> = emptyMap(),
    /** Tag names in use on any project (SPEC 3.2). */
    val tags: List<String> = emptyList(),
    /** The fabric stash (SPEC 4.4) with fabric ID → cover photo ID. */
    val fabrics: List<FabricWithUse> = emptyList(),
    val fabricCovers: Map<String, String> = emptyMap(),
)

/** One project, edited in place (SPEC 3). Writes run in the app scope so they finish after leaving the screen. */
class ProjectDetailViewModel(private val container: AppContainer, val id: String) : ViewModel() {
    private val projects = container.projects

    val state: StateFlow<ProjectDetailState> = container.projectPage.state(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectDetailState())

    /** For a price in "New fabric" (SPEC 4.4); null = the phone's. */
    val currency: StateFlow<String?> = container.settings.currency.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val choices: StateFlow<Choices> = combine(
        combine(container.persons.observeAll(), container.patterns.observeAll()) { p, pt -> p to pt },
        container.machines.observeSetups(), container.machines.observeAll(), container.photos.observeAllOfType(PhotoOwner.PATTERN),
        combine(projects.observeAllTags(), container.fabrics.observeAll(), container.photos.observeAllOfType(PhotoOwner.FABRIC)) { t, f, fp -> Triple(t, f, fp) },
    ) { (persons, patterns), setups, machines, photos, (tags, fabrics, fabricPhotos) ->
        Choices(
            persons, patterns, setups, machines, patternCovers(patterns, photos), tags.values.flatten().distinct(),
            fabrics, fabricCovers(fabrics, fabricPhotos),
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Choices())

    private fun write(block: suspend () -> Unit) {
        container.saving.save(block)
    }

    /** Removes something from the page, with Undo. */
    private fun remove(block: suspend () -> DeletionToken?) {
        container.saving.delete(R.string.removed, block)
    }

    fun rename(name: String) = write { projects.edit(id) { it.copy(name = name.trim()) } }

    /** Gives the new project's ID, null if it could not be stored (SPEC 3.2). */
    fun sewAgain(): Deferred<String?> = container.saving.save { projects.sewAgain(id) }

    fun setStatus(status: ProjectStatus) = write { projects.setStatus(id, status) }
    fun abandon() {
        container.saving.withUndo({ container.string(R.string.project_abandoned) }, undo = projects::undoAbandon, failed = R.string.not_saved) { projects.abandon(id) }
    }
    fun setNotes(text: String) = write { projects.edit(id) { it.copy(notes = text) } }
    fun setSize(text: String) = write { projects.edit(id) { it.copy(size = text) } }
    fun setStartedOn(date: LocalDate) = write { projects.edit(id) { it.copy(startedOn = date) } }
    fun setFinishedOn(date: LocalDate) = write { projects.edit(id) { it.copy(finishedOn = date) } }
    fun setPerson(personId: String?) = write { link(personId) }
    fun removePerson(personId: String) {
        container.saving.withUndo({ container.string(R.string.removed) }, undo = ::link) { link(null); personId }
    }
    private suspend fun link(personId: String?) = projects.edit(id) { it.copy(personId = personId) }
    fun createPerson(personName: String, notes: String, measurementsCm: Map<String, Double>, measuredOn: LocalDate) =
        write { container.projectPage.createPerson(id, personName, notes, measurementsCm, measuredOn) }

    fun addPattern(patternId: String) = write { projects.addPattern(id, patternId) }
    /** "New pattern" from the picker (SPEC 4.1): created with its photo and linked; the project stays open. */
    fun createPattern(pattern: NewPattern, photoPath: String?) = write { container.createPattern(pattern, photoPath, projectId = id) }
    fun removePattern(linkId: String) = remove { projects.removePattern(linkId) }
    fun setPatternDetails(linkId: String, size: String, adjustments: String) = write { projects.setPatternDetails(linkId, size, adjustments) }

    fun addFabric(fabricId: String) = write { projects.addFabric(id, fabricId) }
    fun setFabricUsed(linkId: String, usedCm: Double?) = write { projects.setFabricUsed(linkId, usedCm) }
    fun removeFabric(linkId: String) = remove { projects.removeFabric(linkId) }
    suspend fun preparePhoto(photo: PickedPhoto): String = container.photoIntake.prepare(photo)

    /** "New fabric" from the picker (SPEC 4.4): created with its photo and linked; the project stays open. */
    fun createFabric(fabric: NewFabric, photoPath: String?) = write { container.createFabric(fabric, photoPath, projectId = id) }

    fun addTag(name: String) = write { projects.addTag(id, name) }
    fun renameTag(old: String, new: String) = write { projects.renameTag(old, new) }
    fun removeTag(linkId: String) = remove { projects.removeTag(linkId) }
    /** Unticked in the picker: no Undo, tick again. */
    fun untickTag(linkId: String) = write { projects.removeTag(linkId) }

    fun addSetup(setupId: String) = write { projects.addSetup(id, setupId) }

    /** Creates a setup with its [values] on [machineId] (or on a new machine named [newMachineName] of [newMachineType]) and links it. */
    fun createSetup(
        title: String, machineId: String?, newMachineName: String?, newMachineType: MachineType?, values: Map<String, String>, notes: String,
    ) = write { container.projectPage.createSetup(id, title, machineId, newMachineName, newMachineType, values, notes) }

    fun removeSetup(linkId: String) = remove { projects.removeSetup(linkId) }

    fun startTimer() = write { projects.startTimer(id) }
    fun stopTimer() = write { projects.stopTimer(id) }
    fun addTime(date: LocalDate, minutes: Int) = write { projects.addTime(id, date, minutes) }
    fun editTime(entryId: String, date: LocalDate, minutes: Int) = write { projects.editTime(entryId, date, minutes) }
    fun deleteTime(entryId: String) = remove { projects.deleteTime(entryId) }

    val photos = OwnerPhotos(container, PhotoOwner.PROJECT, id, viewModelScope)

    fun delete(): Deferred<DeletionToken?> = container.saving.delete(R.string.project_deleted) { projects.delete(id) }

    /** Writes the project sheet (SPEC 3.6) with the page's current state into [out]. */
    suspend fun writePdf(res: Resources, out: OutputStream) {
        val page = state.first { it.loaded }
        val types = container.machines.observeSetups().first().associate { it.id to it.machineType }
        val setups = page.setups.mapNotNull { link ->
            types[link.setupId]?.let { type ->
                val values = container.machines.observeValues(link.setupId).first().associate { it.key to it.value }
                SheetSetup(link.setupId, type, values, container.machines.observeSetup(link.setupId).first()?.notes.orEmpty())
            }
        }
        val trackTime = container.settings.trackTime.first()
        val units = unitsOf(container.settings.units.first())
        withContext(Dispatchers.Default) {
            ProjectPdf.write(res, page, setups, trackTime, units, container.time.nowMillis(), container.photoFiles::file, out)
        }
    }
}
