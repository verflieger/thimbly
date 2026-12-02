package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.MachineEntity
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.data.db.SetupEntity
import at.mtr.sewfar.data.db.SetupRow
import at.mtr.sewfar.data.db.SetupValueEntity
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.MachineType
import kotlinx.coroutines.flow.Flow

/** Machines and their reusable settings ("setups", SPEC 5). */
class MachineRepository(private val db: SewFarDatabase, private val deleter: SoftDeleter, private val time: TimeSource) {
    private val dao = db.machineDao()

    fun observeAll(): Flow<List<MachineEntity>> = dao.observeAll()
    fun observe(id: String): Flow<MachineEntity?> = dao.observeOne(id)

    suspend fun create(name: String = "", type: MachineType = MachineType.SEWING_MACHINE, notes: String = ""): String {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insert(MachineEntity(id, name.trim(), type, notes.trim(), createdAt = now, updatedAt = now))
        return id
    }

    suspend fun edit(id: String, change: (MachineEntity) -> MachineEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.update(next.copy(updatedAt = time.nowMillis()))
    }

    /** Deletes the machine with its settings; projects lose the links (undo restores everything). */
    suspend fun delete(id: String): DeletionToken? = deleter.delete("machine", id)


    // ---- Setups (SPEC 5.2) ----

    fun observeSetups(): Flow<List<SetupRow>> = dao.observeSetups()
    fun observeSetup(id: String): Flow<SetupEntity?> = dao.observeSetup(id)
    fun observeValues(setupId: String): Flow<List<SetupValueEntity>> = dao.observeValues(setupId)
    fun observeSetupProjects(setupId: String): Flow<List<ProjectRef>> = dao.observeProjects(setupId)

    /** Creates a setting with its [values] by field key (SPEC 5.2, "New setting"); blank values are left out. */
    suspend fun createSetup(machineId: String, title: String = "", values: Map<String, String> = emptyMap(), notes: String = ""): String = db.withTransaction {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insertSetup(SetupEntity(id, machineId, title.trim(), notes.trim(), createdAt = now, updatedAt = now))
        values.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }.forEach { (key, value) ->
            dao.insertValue(SetupValueEntity(Ids.random(), id, key, value, createdAt = now, updatedAt = now))
        }
        id
    }

    suspend fun editSetup(id: String, change: (SetupEntity) -> SetupEntity) = db.withTransaction {
        val current = dao.getSetup(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.updateSetup(next.copy(updatedAt = time.nowMillis()))
    }

    /** Sets one value; blank removes it. A removed value comes back in its old row (SPEC 1). */
    suspend fun setValue(setupId: String, key: String, value: String) = db.withTransaction {
        val setup = dao.getSetup(setupId) ?: return@withTransaction
        val now = time.nowMillis()
        val text = value.trim()
        val existing = dao.getValueAny(setupId, key)
        val changed = when {
            existing == null -> text.isNotEmpty().also { if (it) dao.insertValue(SetupValueEntity(Ids.random(), setupId, key, text, createdAt = now, updatedAt = now)) }
            text.isEmpty() -> (existing.deletedAt == null).also { if (it) dao.updateValue(existing.copy(deletedAt = now, updatedAt = now)) }
            existing.value != text || existing.deletedAt != null -> true.also { dao.updateValue(existing.copy(value = text, deletedAt = null, updatedAt = now)) }
            else -> false
        }
        // "Edit setting" sends every field, so most of them are unchanged: only a real change counts as an edit.
        if (changed) dao.updateSetup(setup.copy(updatedAt = now))
    }

    /** "Edit setting" (SPEC 5.2): name, notes and [values] by key in one step (a blank value is removed). */
    suspend fun saveSetup(id: String, title: String, notes: String, values: Map<String, String>) = db.withTransaction {
        editSetup(id) { it.copy(title = title.trim(), notes = notes.trim()) }
        values.forEach { (key, value) -> setValue(id, key, value) }
    }

    suspend fun deleteSetup(id: String): DeletionToken? = deleter.delete("setup", id)
}
