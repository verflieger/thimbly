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
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.NotionKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * What "New fabric" asks (SPEC 4.4); colour (any number, joined by commas) and print hold enum names, "" = none. A [priceCents] creates the fabric's
 * expense with [shop] and [boughtOn], named [expenseName] (the fabric's name or label). With a [notionKind] it is a
 * notion (SPEC 4.5), its [amountCm] in that kind's unit.
 */
data class NewFabric(
    val name: String = "", val type: FabricType? = null, val material: FabricMaterial? = null, val colour: String = "", val print: String = "",
    val amountCm: Double? = null, val widthCm: Int? = null, val priceCents: Long? = null, val shop: String = "",
    /** Null = today. */
    val boughtOn: LocalDate? = null, val expenseName: String = "",
    val composition: String = "", val weightGsm: Int? = null, val location: String = "", val notes: String = "",
    val notionKind: NotionKind? = null, val size: String = "",
)

/** The stash of fabrics and notions (SPEC 4.4, 4.5). Deleting a fabric also removes it from its projects (with Undo). */
class FabricRepository(
    private val db: SewFarDatabase,
    private val deleter: SoftDeleter,
    private val time: TimeSource,
    /** Runs before a price is saved, so a later region change doesn't relabel the amounts (SPEC 4.3). */
    private val pinCurrency: suspend () -> Unit,
) {
    private val dao = db.fabricDao()
    private val purchaseDao = db.purchaseDao()

    fun observeAll(): Flow<List<FabricWithUse>> = dao.observeAll()
    fun observe(id: String): Flow<FabricWithUse?> = dao.observeOne(id)
    fun observeProjects(id: String): Flow<List<ProjectRef>> = dao.observeProjects(id)

    /** Whether a project, deleted or not, says how much of it was used: then its unit must stay (SPEC 4.5). */
    fun observeHasUsed(id: String): Flow<Boolean> = dao.observeHasUsed(id)

    /** The name is optional (SPEC 4.4): without one, the fabric is shown by type · material · colours · print. */
    suspend fun create(f: NewFabric, now: Long = time.nowMillis()): String = db.withTransaction {
        val id = Ids.random()
        dao.insert(
            FabricEntity(
                id, f.name.trim(), type = f.type, material = f.material, colour = f.colour, print = f.print, amountCm = f.amountCm, widthCm = f.widthCm,
                composition = f.composition.trim(), weightGsm = f.weightGsm, location = f.location.trim(), notes = f.notes.trim(),
                notionKind = f.notionKind, size = f.size.trim(),
                createdAt = now, updatedAt = now,
            ),
        )
        f.priceCents?.let { setBought(id, f.expenseName, it, f.shop, f.boughtOn ?: time.today()) }
        id
    }

    suspend fun edit(id: String, change: (FabricEntity) -> FabricEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.update(next.copy(updatedAt = time.nowMillis()))
    }

    /** "How much is left now?" (SPEC 4.4): stores [leftCm] plus what is used, so exactly it shows as left; null = not known. What is left already changes nothing. */
    suspend fun setLeft(id: String, leftCm: Double?) = db.withTransaction {
        val now = dao.observeOne(id).first() ?: return@withTransaction
        if (leftCm != now.remainingCm) edit(id) { it.copy(amountCm = leftCm?.plus(now.usedTotalCm)) }
    }

    /** The fabric whose price is expense [purchaseId], if any (SPEC 4.3). */
    fun observeByPurchase(purchaseId: String): Flow<FabricWithUse?> = dao.observeByPurchase(purchaseId)

    /**
     * Price, shop and date of fabric [id] (SPEC 4.4): changes its expense, or creates one of category Fabric or Notions named
     * [name] and links it. The price lives only on the expense, so totals stay in one table.
     */
    suspend fun setBought(id: String, name: String, priceCents: Long, shop: String, boughtOn: LocalDate) = db.withTransaction {
        val fabric = dao.get(id) ?: return@withTransaction
        pinCurrency()
        val now = time.nowMillis()
        // A deleted one still in the Undo window comes back, so its Undo can't add a second expense.
        val current = fabric.purchaseId?.let { purchaseDao.getIncludingDeleted(it) }
        if (current != null) {
            val next = current.copy(priceCents = priceCents, shop = shop.trim(), boughtOn = boughtOn, deletedAt = null)
            if (next != current) purchaseDao.update(next.copy(updatedAt = now))
        } else {
            val purchaseId = Ids.random()
            val category = if (fabric.notionKind != null) PurchaseCategory.NOTIONS else PurchaseCategory.FABRIC
            purchaseDao.insert(PurchaseEntity(purchaseId, name.trim(), category, priceCents, boughtOn, shop = shop.trim(), createdAt = now, updatedAt = now))
            dao.update(fabric.copy(purchaseId = purchaseId, updatedAt = now))
        }
    }

    suspend fun delete(id: String): DeletionToken? = deleter.delete("fabric", id)

    /** Undo of a whole batch (SPEC 4.4). */
    suspend fun deleteAll(ids: List<String>) = db.withTransaction { ids.forEach { delete(it) } }
}
