package kr.oilnote.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import kr.oilnote.app.domain.FuelEntry

@Entity(tableName = "fuel_entry", indices = [Index(value = ["fueled_on"])])
data class FuelEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "fueled_on") val fueledOn: String,
    @ColumnInfo(name = "volume_ml") val volumeMl: Long,
    @ColumnInfo(name = "unit_price_hundredths") val unitPriceHundredths: Long,
    @ColumnInfo(name = "paid_override_won") val paidOverrideWon: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    internal fun toDomain(): FuelEntry = FuelEntry(
        id = id,
        date = LocalDate.parse(fueledOn),
        volumeMl = volumeMl,
        unitPriceHundredths = unitPriceHundredths,
        paidOverrideWon = paidOverrideWon,
        createdAt = createdAt,
    )
}
