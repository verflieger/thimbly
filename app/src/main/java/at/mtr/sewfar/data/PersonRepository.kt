package at.mtr.sewfar.data

import androidx.room.withTransaction
import at.mtr.sewfar.data.db.DeletionToken
import at.mtr.sewfar.data.db.MeasurementEntity
import at.mtr.sewfar.data.db.MeasurementValueEntity
import at.mtr.sewfar.data.db.PersonEntity
import at.mtr.sewfar.data.db.ProjectRef
import at.mtr.sewfar.data.db.SewFarDatabase
import at.mtr.sewfar.data.db.SoftDeleter
import at.mtr.sewfar.domain.Ids
import at.mtr.sewfar.domain.Measurements
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** People projects are sewn for (SPEC 4.2). A deleted person no longer shows on their projects. */
class PersonRepository(private val db: SewFarDatabase, private val deleter: SoftDeleter, private val time: TimeSource) {
    private val dao = db.personDao()

    fun observeAll(): Flow<List<PersonEntity>> = dao.observeAll()
    fun observe(id: String): Flow<PersonEntity?> = dao.observeOne(id)
    fun observeProjects(id: String): Flow<List<ProjectRef>> = dao.observeProjects(id)

    /** "New person" (SPEC 2, 4.2): [measurementsCm] (by key) become a measuring from [measuredOn]. */
    suspend fun create(
        name: String = "", notes: String = "", measurementsCm: Map<String, Double> = emptyMap(), measuredOn: LocalDate = time.today(),
    ): String = db.withTransaction {
        val id = Ids.random()
        val now = time.nowMillis()
        dao.insert(PersonEntity(id, name.trim(), notes = notes.trim(), createdAt = now, updatedAt = now))
        if (measurementsCm.isNotEmpty()) addMeasurements(id, measurementsCm, measuredOn)
        id
    }

    suspend fun edit(id: String, change: (PersonEntity) -> PersonEntity) = db.withTransaction {
        val current = dao.get(id) ?: return@withTransaction
        val next = change(current)
        if (next != current) dao.update(next.copy(updatedAt = time.nowMillis()))
    }

    suspend fun delete(id: String): DeletionToken? = deleter.delete("person", id)

    // ---- Measurements (SPEC 4.2) ----

    /** All measurings of the person, newest first; on one day the one added last comes first. */
    fun observeMeasurements(personId: String): Flow<List<Measurements>> = dao.observeMeasurements(personId).map { rows ->
        rows.groupBy { it.measurementId }.map { (id, values) ->
            Measurements(id, values.first().measuredOn, values.mapNotNull { r -> r.key?.let { k -> r.valueCm?.let { k to it } } }.toMap())
        }
    }

    /** Adds a measuring from [on] ([valuesCm] by key; missing = none), also beside another one from that day. */
    suspend fun addMeasurements(personId: String, valuesCm: Map<String, Double>, on: LocalDate = time.today()) = db.withTransaction {
        val now = time.nowMillis()
        val id = Ids.random()
        dao.insertMeasurement(MeasurementEntity(id, personId, on, createdAt = now, updatedAt = now))
        valuesCm.forEach { (key, value) -> dao.insertMeasurementValue(MeasurementValueEntity(Ids.random(), id, key, value, createdAt = now, updatedAt = now)) }
    }

    /** Corrects the values and the date of the measuring [id] in place; nothing happens if they are unchanged. */
    suspend fun correctMeasurements(id: String, valuesCm: Map<String, Double>, on: LocalDate) = db.withTransaction {
        val measurement = dao.measurement(id) ?: return@withTransaction
        val rows = dao.measurementValuesAny(id).associateBy { it.key }
        val old = rows.values.filter { it.deletedAt == null }.associate { it.key to it.valueCm }
        if (old == valuesCm && measurement.measuredOn == on) return@withTransaction
        val now = time.nowMillis()
        for (key in rows.keys + valuesCm.keys) {
            val row = rows[key]
            val value = valuesCm[key]
            when {
                row == null -> dao.insertMeasurementValue(MeasurementValueEntity(Ids.random(), id, key, value!!, createdAt = now, updatedAt = now))
                value == null -> if (row.deletedAt == null) dao.updateMeasurementValue(row.copy(deletedAt = now, updatedAt = now))
                row.valueCm != value || row.deletedAt != null -> dao.updateMeasurementValue(row.copy(valueCm = value, deletedAt = null, updatedAt = now))
            }
        }
        dao.updateMeasurement(measurement.copy(measuredOn = on, updatedAt = now))
    }

    suspend fun deleteMeasurements(id: String): DeletionToken? = deleter.delete("measurement", id)
}
