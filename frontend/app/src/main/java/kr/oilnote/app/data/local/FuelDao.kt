package kr.oilnote.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class FuelDao {
    @Query(
        """
        SELECT * FROM fuel_entry
        WHERE fueled_on >= :start AND fueled_on < :endExclusive
        ORDER BY fueled_on DESC, created_at DESC, id DESC
        """,
    )
    abstract fun observe(start: String, endExclusive: String): Flow<List<FuelEntryEntity>>

    @Query(
        """
        SELECT * FROM fuel_entry
        WHERE fueled_on <= :on
        ORDER BY fueled_on DESC, created_at DESC, id DESC
        """,
    )
    abstract fun observeHistory(on: String): Flow<List<FuelEntryEntity>>

    @Query("SELECT * FROM fuel_entry WHERE id = :id")
    protected abstract suspend fun findById(id: String): FuelEntryEntity?

    @Insert
    protected abstract suspend fun insert(entry: FuelEntryEntity)

    @Transaction
    open suspend fun create(entry: FuelEntryEntity) {
        val existing = findById(entry.id)
        if (existing == null) {
            insert(entry)
        } else {
            check(existing == entry) { "Fuel entry ${entry.id} already exists with different values." }
        }
    }

    @Query(
        """
        UPDATE fuel_entry
        SET fueled_on = :fueledOn, volume_ml = :volumeMl,
            unit_price_hundredths = :unitPriceHundredths, paid_override_won = :paidOverrideWon
        WHERE id = :id
        """,
    )
    abstract suspend fun update(
        id: String,
        fueledOn: String,
        volumeMl: Long,
        unitPriceHundredths: Long,
        paidOverrideWon: Long?,
    ): Int

    @Query("DELETE FROM fuel_entry WHERE id = :id")
    abstract suspend fun delete(id: String)
}
