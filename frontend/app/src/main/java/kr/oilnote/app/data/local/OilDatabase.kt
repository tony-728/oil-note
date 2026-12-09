package kr.oilnote.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [FuelEntryEntity::class], version = 1, exportSchema = true)
abstract class OilDatabase : RoomDatabase() {
    abstract fun fuelDao(): FuelDao
}
