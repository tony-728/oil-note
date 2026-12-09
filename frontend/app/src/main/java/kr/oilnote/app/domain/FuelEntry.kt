package kr.oilnote.app.domain

import java.time.LocalDate

data class FuelEntry(
    val id: String,
    val date: LocalDate,
    val volumeMl: Long,
    val unitPriceHundredths: Long,
    val paidOverrideWon: Long?,
    val createdAt: Long,
)
