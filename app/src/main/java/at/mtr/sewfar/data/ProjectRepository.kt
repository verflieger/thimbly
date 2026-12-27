package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.data.db.LinkedPattern
import at.mtr.sewfar.data.db.LinkedSetup
import at.mtr.sewfar.data.db.LinkedTag
import at.mtr.sewfar.data.db.ProjectEntity
import at.mtr.sewfar.data.db.ProjectFabric
import at.mtr.sewfar.data.db.ProjectFabricEntity
import at.mtr.sewfar.data.db.ProjectPatternEntity
import at.mtr.sewfar.data.db.ProjectPatternName
import at.mtr.sewfar.data.db.ProjectSetupEntity
import at.mtr.sewfar.data.db.ProjectTagEntity
import at.mtr.sewfar.data.db.RunningTimer
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.data.db.TimeEntryEntity
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.domain.SearchText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Projects and their child rows (SPEC 3). Every change to a child row bumps the project's `lastActivityAt`. */
class ProjectRepository(
    private val db: SewFarDatabase,
    private val deleter: SoftDeleter,
    private val time: TimeSource,
    /**
     * Stores the IDs of timers stopped after running [LongTimerMillis] or more, however they were stopped (Stop, another
     * timer, Done, Abandoned): the app asks whether the time is right, as the timer may have been forgotten (SPEC 3.3).
     */
    private val onLongStops: suspend (List<String>) -> Unit,
) {
    private val dao = db.projectDao()

    fun observeAll(): Flow<List<ProjectEntity>> = dao.observeAll()

    fun observe(id: String): Flow<ProjectEntity?> = dao.observe(id)

    suspend fun get(id: String): ProjectEntity? = dao.get(id)

    /** Creates a Planned project (SPEC 3.1), with [fabricId] linked if it starts from a fabric (SPEC 4.4). */
    suspend fun create(name: String, fabricId: String? = null): String = db.withTransaction {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insert(ProjectEntity(id = id, name = name.trim(), lastActivityAt = now, createdAt = now, updatedAt = now))
        fabricId?.let { addFabric(id, it) }
        id
    }

    /**
     * "Sew again" (SPEC 3.2): a new Planned project with the name, size, person, patterns, machine settings and labels of
     * [id]; null if that is gone. Built field by field, so nothing else slips in.
     */
    suspend fun sewAgain(id: String): String? = db.withTransaction {
        val old = dao.get(id) ?: return@withTransaction null
        val new = Ids.random()
        val now = time.nowMillis()
        dao.insert(ProjectEntity(id = new, name = old.name, personId = old.personId, size = old.size, lastActivityAt = now, createdAt = now, updatedAt = now))
        for (l in dao.patterns(id)) dao.insertPattern(ProjectPatternEntity(Ids.random(), new, l.patternId, l.sortOrder, l.size, l.adjustments, createdAt = now, updatedAt = now))
        for (l in dao.setups(id)) dao.insertSetup(ProjectSetupEntity(Ids.random(), new, l.setupId, l.sortOrder, createdAt = now, updatedAt = now))
        for (l in dao.tagsAny(id)) if (l.deletedAt == null) dao.insertTag(ProjectTagEntity(Ids.random(), new, l.name, l.sortOrder, createdAt = now, updatedAt = now))
        new
    }

    /**
     * Applies [change] to the current row in one transaction, so concurrent edits of different fields don't overwrite
     * each other. Nothing happens if the project is gone. The status changes only through [setStatus].
     */
    suspend fun edit(id: String, change: (ProjectEntity) -> ProjectEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        require(next.status == current.status) { "Use setStatus to change the status" }
        if (next == current) return@withTransaction
        val now = time.nowMillis()
        dao.update(next.copy(updatedAt = now, lastActivityAt = now))
    }

    /**
     * Changes the status (SPEC 3.2): In progress sets the start date if missing, Done sets the finish date if missing;
     * leaving Done keeps it for when the project is Done again. Abandoned always sets it to today, and leaving Abandoned
     * clears it. Done and Abandoned stop a running timer.
     */
    suspend fun setStatus(id: String, status: ProjectStatus) = report(db.withTransaction { changeStatus(id, status) })

    /** Abandons an In progress project (SPEC 3.2); gives it as it was, for [undoAbandon], or null if it isn't In progress. */
    suspend fun abandon(id: String): ProjectEntity? {
        val (before, longStops) = db.withTransaction {
            dao.get(id)?.takeIf { it.status == ProjectStatus.IN_PROGRESS }?.let { it to changeStatus(id, ProjectStatus.ABANDONED) }
        } ?: return null
        report(longStops)
        return before
    }

    /** Back to the status and finish date [before] had, unless it was resumed meanwhile; the timer stays stopped (SPEC 3.2). */
    suspend fun undoAbandon(before: ProjectEntity) = db.withTransaction {
        val current = dao.get(before.id)?.takeIf { it.status == ProjectStatus.ABANDONED } ?: return@withTransaction
        val now = time.nowMillis()
        dao.update(
            current.copy(
                status = before.status, finishedOn = before.finishedOn,
                startedOn = current.startedOn.takeIf { before.startedOn != null }, // set by abandoning only if it was missing
                updatedAt = now, lastActivityAt = now,
            ),
        )
    }

    /** [setStatus] inside a transaction; returns the long stops to report once it has committed. */
    private suspend fun changeStatus(id: String, status: ProjectStatus): List<TimeEntryEntity> {
        val current = dao.get(id) ?: return emptyList()
        if (current.status == status) return emptyList()
        val now = time.nowMillis()
        val today = time.today()
        val kept = current.finishedOn.takeIf { current.status != ProjectStatus.ABANDONED }
        dao.update(
            current.copy(
                status = status,
                startedOn = current.startedOn ?: today.takeIf { status != ProjectStatus.PLANNED },
                // A kept date before a since-moved start would read "finished before started": then today.
                finishedOn = if (status == ProjectStatus.ABANDONED) today else kept?.takeIf { f -> current.startedOn?.let { f >= it } ?: true }
                    ?: today.takeIf { status == ProjectStatus.DONE } ?: kept,
                updatedAt = now, lastActivityAt = now,
            ),
        )
        return if (status.ended) stopRunning(id, now) else emptyList()
    }

    /**
     * Soft-deletes the project with all its child rows (SPEC 6). A running timer is stopped first, so Undo can't
     * bring back a second running timer.
     */
    suspend fun delete(id: String): DeletionToken? = db.withTransaction {
        // Stopped without the "is that right?" question: the project is going away.
        stopRunning(id, time.nowMillis())
        deleter.delete("project", id)
    }


    // ---- Patterns (SPEC 3.1) ----

    fun observePatterns(projectId: String): Flow<List<LinkedPattern>> = dao.observePatterns(projectId)

    /** Linked patterns (name, size, adjustments) per project ID, for the list and its search. */
    fun observeAllPatternNames(): Flow<Map<String, List<ProjectPatternName>>> =
        dao.observeAllPatternNames().map { rows -> rows.groupBy { it.projectId } }

    /**
     * Links a pattern (at most once per project). Re-adding a removed pattern revives its link with its size and
     * adjustments (SPEC 1). The first pattern of a project takes the project's size (SPEC 3.2).
     */
    suspend fun addPattern(projectId: String, patternId: String) = db.withTransaction {
        addLink(
            projectId, dao.getPatternAny(projectId, patternId), { it.deletedAt != null },
            insert = { now ->
                val size = if (dao.countPatterns(projectId) == 0) dao.get(projectId)?.size.orEmpty() else ""
                dao.insertPattern(ProjectPatternEntity(Ids.random(), projectId, patternId, dao.nextPatternOrder(projectId), size = size, createdAt = now, updatedAt = now))
            },
            revive = { old, now -> dao.updatePattern(old.copy(sortOrder = dao.nextPatternOrder(projectId), deletedAt = null, updatedAt = now)) },
        )
    }

    /** This project's size and adjustments for a linked pattern (SPEC 3.2). */
    suspend fun setPatternDetails(linkId: String, size: String, adjustments: String) = db.withTransaction {
        val link = dao.getPattern(linkId) ?: return@withTransaction
        val next = link.copy(size = size.trim(), adjustments = adjustments.trim())
        if (next == link) return@withTransaction
        val now = time.nowMillis()
        dao.updatePattern(next.copy(updatedAt = now))
        dao.touch(link.projectId, now)
    }

    suspend fun removePattern(linkId: String): DeletionToken? = deleter.delete("project_pattern", linkId)

    // ---- Fabrics (SPEC 3.2, 4.4) ----

    fun observeFabrics(projectId: String): Flow<List<LinkedFabric>> = dao.observeFabrics(projectId)

    /** Linked fabrics per project ID, for the list's search (the type is shown translated, so the caller words it). */
    fun observeAllFabrics(): Flow<Map<String, List<ProjectFabric>>> =
        dao.observeAllFabrics().map { rows -> rows.groupBy { it.projectId } }

    /** Links a fabric (at most once per project); a removed link comes back with its amount used, like [addPattern]. */
    suspend fun addFabric(projectId: String, fabricId: String) = db.withTransaction {
        addLink(
            projectId, dao.getFabricAny(projectId, fabricId), { it.deletedAt != null },
            insert = { now -> dao.insertFabric(ProjectFabricEntity(Ids.random(), projectId, fabricId, dao.nextFabricOrder(projectId), createdAt = now, updatedAt = now)) },
            revive = { old, now -> dao.updateFabric(old.copy(sortOrder = dao.nextFabricOrder(projectId), deletedAt = null, updatedAt = now)) },
        )
    }

    /** How much of a linked fabric this project used (SPEC 3.2); null = not known. */
    suspend fun setFabricUsed(linkId: String, usedCm: Double?) = db.withTransaction {
        val link = dao.getFabric(linkId) ?: return@withTransaction
        if (link.usedCm == usedCm) return@withTransaction
        val now = time.nowMillis()
        dao.updateFabric(link.copy(usedCm = usedCm, updatedAt = now))
        dao.touch(link.projectId, now)
    }

    suspend fun removeFabric(linkId: String): DeletionToken? = deleter.delete("project_fabric", linkId)

    // ---- Tags (SPEC 3.2) ----

    fun observeTags(projectId: String): Flow<List<LinkedTag>> = dao.observeTags(projectId)

    /** Tag names per project ID (live projects), for the list, its search and the tag picker. */
    fun observeAllTags(): Flow<Map<String, List<String>>> =
        dao.observeAllTags().map { rows -> rows.groupBy({ it.projectId }, { it.name }) }

    /**
     * Tags a project with [name] (at most once, ignoring case and accents like the picker), like [addPattern]; a
     * removed tag revives its link, so Undo can't bring back "Summer" beside a new "summer".
     */
    suspend fun addTag(projectId: String, name: String) = db.withTransaction {
        val tag = name.trim().takeIf { it.isNotEmpty() } ?: return@withTransaction
        val existing = dao.tagsAny(projectId).filter { SearchText.fold(it.name) == SearchText.fold(tag) }
        addLink(
            projectId, existing.firstOrNull { it.deletedAt == null } ?: existing.firstOrNull(), { it.deletedAt != null },
            insert = { now -> dao.insertTag(ProjectTagEntity(Ids.random(), projectId, tag, dao.nextTagOrder(projectId), createdAt = now, updatedAt = now)) },
            revive = { old, now -> dao.updateTag(old.copy(sortOrder = dao.nextTagOrder(projectId), deletedAt = null, updatedAt = now)) },
        )
    }

    /**
     * Renames label [old] on every project (SPEC 3.2), e.g. to fix a typo. A new spelling of the same name replaces it
     * in place; another name is added like [addTag] and the old link removed, so an existing label merges.
     */
    suspend fun renameTag(old: String, new: String) = db.withTransaction {
        val target = new.trim().takeIf { it.isNotEmpty() } ?: return@withTransaction
        val now = time.nowMillis()
        for (row in dao.allTags().filter { SearchText.fold(it.name) == SearchText.fold(old) && it.name != target }) {
            if (SearchText.fold(row.name) == SearchText.fold(target)) {
                dao.updateTag(row.copy(name = target, updatedAt = now))
                dao.touch(row.projectId, now)
            } else {
                deleter.delete("project_tag", row.id)
                addTag(row.projectId, target)
            }
        }
    }

    suspend fun removeTag(linkId: String): DeletionToken? = deleter.delete("project_tag", linkId)

    // ---- Machine settings (SPEC 3.1, 5.2) ----

    fun observeSetups(projectId: String): Flow<List<LinkedSetup>> = dao.observeSetups(projectId)

    suspend fun addSetup(projectId: String, setupId: String) = db.withTransaction {
        addLink(
            projectId, dao.getSetupAny(projectId, setupId), { it.deletedAt != null },
            insert = { now -> dao.insertSetup(ProjectSetupEntity(Ids.random(), projectId, setupId, dao.nextSetupOrder(projectId), createdAt = now, updatedAt = now)) },
            revive = { old, now -> dao.updateSetup(old.copy(sortOrder = dao.nextSetupOrder(projectId), deletedAt = null, updatedAt = now)) },
        )
    }

    /**
     * Links at most once per project: inserts a new link, or revives [existing] if it was removed (its row still
     * blocks the unique index, SPEC 1); a live link stays as it is. Any change counts as project activity.
     */
    private suspend inline fun <T : Any> addLink(
        projectId: String,
        existing: T?,
        removed: (T) -> Boolean,
        insert: (now: Long) -> Unit,
        revive: (old: T, now: Long) -> Unit,
    ) {
        val now = time.nowMillis()
        when {
            existing == null -> insert(now)
            removed(existing) -> revive(existing, now)
            else -> return
        }
        dao.touch(projectId, now)
    }

    suspend fun removeSetup(linkId: String): DeletionToken? = deleter.delete("project_setup", linkId)

    // ---- Time (SPEC 3.3) ----

    fun observeTime(projectId: String): Flow<List<TimeEntryEntity>> = dao.observeTime(projectId)

    fun observeAllTime(): Flow<List<TimeEntryEntity>> = dao.observeAllTime()

    fun observeRunning(): Flow<RunningTimer?> = dao.observeRunning()

    /**
     * Starts the timer. Only one timer runs at a time: a timer running on another project is stopped. A Planned
     * project becomes In progress.
     */
    suspend fun startTimer(projectId: String) = report(
        db.withTransaction {
            val now = time.nowMillis()
            val running = dao.running()
            if (running.any { it.projectId == projectId }) return@withTransaction emptyList()
            val longStops = running.mapNotNull { stop(it, now) }
            dao.insertTime(TimeEntryEntity(Ids.random(), projectId, startedAt = now, createdAt = now, updatedAt = now))
            dao.touch(projectId, now)
            if (dao.get(projectId)?.status == ProjectStatus.PLANNED) changeStatus(projectId, ProjectStatus.IN_PROGRESS)
            longStops
        },
    )

    suspend fun stopTimer(projectId: String) = report(db.withTransaction { stopRunning(projectId, time.nowMillis()) })

    suspend fun getTime(entryId: String): TimeEntryEntity? = dao.getTime(entryId)

    /** Stops the running timer of [projectId], if any; returns it if it ran long (see [stop]). */
    private suspend fun stopRunning(projectId: String, now: Long): List<TimeEntryEntity> =
        dao.running().filter { it.projectId == projectId }.mapNotNull { stop(it, now) }

    /** Stops [entry]; returns the stopped entry if it ran [LongTimerMillis] or more, for [report]. */
    private suspend fun stop(entry: TimeEntryEntity, now: Long): TimeEntryEntity? {
        val stopped = entry.copy(endedAt = maxOf(now, entry.startedAt), updatedAt = now)
        dao.updateTime(stopped)
        dao.touch(entry.projectId, now)
        return stopped.takeIf { now - entry.startedAt >= LongTimerMillis }
    }

    /** Reports long stops only after their transaction committed, so the question never shows a rolled-back stop. */
    private suspend fun report(stops: List<TimeEntryEntity>) {
        if (stops.isNotEmpty()) onLongStops(stops.map { it.id })
    }

    /** Adds [minutes] worked on [date] (stored as starting at noon of that day). */
    suspend fun addTime(projectId: String, date: LocalDate, minutes: Int, zone: ZoneId = ZoneId.systemDefault()) = db.withTransaction {
        require(minutes > 0)
        val now = time.nowMillis()
        val start = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        dao.insertTime(
            TimeEntryEntity(Ids.random(), projectId, startedAt = start, endedAt = start + minutes * 60_000L, createdAt = now, updatedAt = now),
        )
        dao.touch(projectId, now)
    }

    /**
     * Corrects a finished entry to [minutes] on [date] (SPEC 3.3): it keeps its start time if [date] is its day,
     * otherwise it starts at noon of [date] like time added by hand. A running entry is left alone.
     */
    suspend fun editTime(entryId: String, date: LocalDate, minutes: Int, zone: ZoneId = ZoneId.systemDefault()) = db.withTransaction {
        require(minutes > 0)
        val entry = dao.getTime(entryId)?.takeIf { it.endedAt != null } ?: return@withTransaction
        val now = time.nowMillis()
        val sameDay = Instant.ofEpochMilli(entry.startedAt).atZone(zone).toLocalDate() == date
        val start = if (sameDay) entry.startedAt else date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        dao.updateTime(entry.copy(startedAt = start, endedAt = start + minutes * 60_000L, updatedAt = now))
        dao.touch(entry.projectId, now)
    }

    /**
     * Soft-deletes a time entry. A running entry is not deleted (null; stop it first), so Undo can't bring back a
     * second running timer (SPEC 3.3).
     */
    suspend fun deleteTime(entryId: String): DeletionToken? = db.withTransaction {
        val entry = dao.getTime(entryId) ?: return@withTransaction null
        if (entry.endedAt == null) return@withTransaction null
        deleter.delete("time_entry", entryId)
    }
}

/** A timer running this long may have been forgotten (SPEC 3.3). */
const val LongTimerMillis = 4 * 60 * 60_000L
