package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.Ids
import kotlinx.coroutines.flow.Flow

/** The fabric stash (SPEC 4.4). Deleting a fabric also removes it from its projects (with Undo). */
class FabricRepository(private val db: SewFarDatabase, private val deleter: SoftDeleter, private val time: TimeSource) {
    private val dao = db.fabricDao()

    fun observeAll(): Flow<List<FabricWithUse>> = dao.observeAll()
    fun observe(id: String): Flow<FabricWithUse?> = dao.observeOne(id)
    fun observeProjects(id: String): Flow<List<ProjectRef>> = dao.observeProjects(id)

    /** The name is optional (SPEC 4.4): without one, the fabric is shown by type · colour · print. */
    suspend fun create(name: String = "", type: FabricType? = null, amountCm: Int? = null, widthCm: Int? = null): String {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insert(FabricEntity(id, name.trim(), type = type, amountCm = amountCm, widthCm = widthCm, createdAt = now, updatedAt = now))
        return id
    }

    suspend fun edit(id: String, change: (FabricEntity) -> FabricEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.update(next.copy(updatedAt = time.nowMillis()))
    }

    suspend fun delete(id: String): DeletionToken? = deleter.delete("fabric", id)
}
