package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.FabricWithUse
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.data.db.PurchaseEntity
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.Ids
import kotlinx.coroutines.flow.Flow

/**
 * What "New fabric" asks (SPEC 4.4); colour and print hold enum names, "" = none. A [priceCents] creates the fabric's
 * expense with [shop] and [boughtOn], named [expenseName] (the fabric's name or label).
 */
data class NewFabric(
    val name: String = "", val type: FabricType? = null, val colour: String = "", val print: String = "",
    val amountCm: Int? = null, val widthCm: Int? = null, val priceCents: Long? = null, val shop: String = "",
    /** Null = today. */
    val boughtOn: LocalDate? = null, val expenseName: String = "",
    val composition: String = "", val weightGsm: Int? = null, val location: String = "", val notes: String = "",
)

/** The fabric stash (SPEC 4.4). Deleting a fabric also removes it from its projects (with Undo). */
class FabricRepository(private val db: SewFarDatabase, private val deleter: SoftDeleter, private val time: TimeSource) {
    private val dao = db.fabricDao()
    private val purchaseDao = db.purchaseDao()

    fun observeAll(): Flow<List<FabricWithUse>> = dao.observeAll()
    fun observe(id: String): Flow<FabricWithUse?> = dao.observeOne(id)
    fun observeProjects(id: String): Flow<List<ProjectRef>> = dao.observeProjects(id)

    /** The name is optional (SPEC 4.4): without one, the fabric is shown by type · colour · print. */
    suspend fun create(f: NewFabric): String = db.withTransaction {
        create(f.name, f.type, f.amountCm, f.widthCm, f.colour, f.print, f.composition, f.weightGsm, f.location, f.notes).also { id ->
            f.priceCents?.let { setBought(id, f.expenseName, it, f.shop, f.boughtOn ?: time.today()) }
        }
    }

    suspend fun create(
        name: String = "", type: FabricType? = null, amountCm: Int? = null, widthCm: Int? = null, colour: String = "", print: String = "",
        composition: String = "", weightGsm: Int? = null, location: String = "", notes: String = "",
    ): String {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insert(
            FabricEntity(
                id, name.trim(), type = type, colour = colour, print = print, amountCm = amountCm, widthCm = widthCm,
                composition = composition.trim(), weightGsm = weightGsm, location = location.trim(), notes = notes.trim(),
                createdAt = now, updatedAt = now,
            ),
        )
        return id
    }

    suspend fun edit(id: String, change: (FabricEntity) -> FabricEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.update(next.copy(updatedAt = time.nowMillis()))
    }

    /** The fabric whose price is expense [purchaseId], if any (SPEC 4.3). */
    fun observeByPurchase(purchaseId: String): Flow<FabricWithUse?> = dao.observeByPurchase(purchaseId)

    /**
     * Price, shop and date of fabric [id] (SPEC 4.4): changes its expense, or creates one of category Fabric named
     * [name] and links it. The price lives only on the expense, so totals stay in one table.
     */
    suspend fun setBought(id: String, name: String, priceCents: Long, shop: String, boughtOn: LocalDate) = db.withTransaction {
        val fabric = dao.get(id) ?: return@withTransaction
        val now = time.nowMillis()
        // A deleted one still in the Undo window comes back, so its Undo can't add a second expense.
        val current = fabric.purchaseId?.let { purchaseDao.getIncludingDeleted(it) }
        if (current != null) {
            val next = current.copy(priceCents = priceCents, shop = shop.trim(), boughtOn = boughtOn, deletedAt = null)
            if (next != current) purchaseDao.update(next.copy(updatedAt = now))
        } else {
            val purchaseId = Ids.random()
            purchaseDao.insert(PurchaseEntity(purchaseId, name.trim(), PurchaseCategory.FABRIC, priceCents, boughtOn, shop = shop.trim(), createdAt = now, updatedAt = now))
            dao.update(fabric.copy(purchaseId = purchaseId, updatedAt = now))
        }
    }

    suspend fun delete(id: String): DeletionToken? = deleter.delete("fabric", id)
}
