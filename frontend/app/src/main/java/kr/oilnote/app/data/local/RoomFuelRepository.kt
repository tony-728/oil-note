package kr.oilnote.app.data.local

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kr.oilnote.app.data.FuelRepository
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.calculatedWon

class RoomFuelRepository(private val dao: FuelDao) : FuelRepository {
    override fun observe(range: DateRange): Flow<List<FuelEntry>> =
        dao.observe(range.start.queryBound(), range.endExclusive.queryBound())
            .map { rows -> rows.map(FuelEntryEntity::toDomain) }

    override fun observeHistory(on: LocalDate): Flow<List<FuelEntry>> =
        dao.observeHistory(on.queryBound()).map { rows -> rows.map(FuelEntryEntity::toDomain) }

    override suspend fun create(entry: FuelEntry) {
        dao.create(entry.toValidatedEntity())
    }

    override suspend fun update(entry: FuelEntry) {
        val row = entry.toValidatedEntity()
        val updated = dao.update(row.id, row.fueledOn, row.volumeMl, row.unitPriceHundredths, row.paidOverrideWon)
        check(updated == 1) { "Fuel entry ${entry.id} does not exist." }
    }

    override suspend fun delete(id: String) {
        dao.delete(id)
    }
}

private val storedYears = 0..9999

// Use bounds outside every stored YYYY-MM-DD key when a period crosses the supported years.
private fun LocalDate.queryBound(): String = when {
    year < storedYears.first -> ""
    year > storedYears.last -> "9999-12-32"
    else -> toString()
}

private fun FuelEntry.toValidatedEntity(): FuelEntryEntity {
    require(date.year in storedYears) { "Fuel date must have a four-digit year." }
    require(volumeMl > 0) { "Fuel volume must be positive." }
    require(unitPriceHundredths > 0) { "Unit price must be positive." }
    require(paidOverrideWon == null || paidOverrideWon >= 0) { "Payment cannot be negative." }
    calculatedWon(volumeMl, unitPriceHundredths)

    return FuelEntryEntity(id, date.toString(), volumeMl, unitPriceHundredths, paidOverrideWon, createdAt)
}
