package kr.oilnote.app

import android.app.Application
import androidx.core.content.FileProvider
import androidx.room.Room
import kr.oilnote.app.data.FuelRepository
import kr.oilnote.app.data.local.OilDatabase
import kr.oilnote.app.data.local.RoomFuelRepository

class OilNoteApplication : Application() {
    private val db: OilDatabase by lazy {
        Room.databaseBuilder(this, OilDatabase::class.java, "oil-note.db").build()
    }

    val repository: FuelRepository by lazy {
        RoomFuelRepository(db.fuelDao())
    }
}

class ReceiptFileProvider : FileProvider()
