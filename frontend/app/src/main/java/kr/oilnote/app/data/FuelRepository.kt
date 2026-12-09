package kr.oilnote.app.data

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry

interface FuelRepository {
    fun observe(range: DateRange): Flow<List<FuelEntry>>

    fun observeHistory(on: LocalDate): Flow<List<FuelEntry>>

    suspend fun create(entry: FuelEntry)

    suspend fun update(entry: FuelEntry)

    suspend fun delete(id: String)
}
