package kr.oilnote.app.domain

import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class PeriodUnit { WEEK, MONTH, YEAR }

data class DateRange(val start: LocalDate, val endExclusive: LocalDate)

data class Totals(val count: Int, val volumeMl: BigInteger, val paidWon: BigInteger)

data class Suggestions(val volumesMl: List<Long>, val unitPriceHundredths: Long?)

fun period(anchor: LocalDate, unit: PeriodUnit, offset: Int = 0): DateRange = when (unit) {
    PeriodUnit.WEEK -> {
        val start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .plusWeeks(offset.toLong())
        DateRange(start, start.plusWeeks(1))
    }
    PeriodUnit.MONTH -> {
        val start = anchor.withDayOfMonth(1).plusMonths(offset.toLong())
        DateRange(start, start.plusMonths(1))
    }
    PeriodUnit.YEAR -> {
        val start = anchor.withDayOfYear(1).plusYears(offset.toLong())
        DateRange(start, start.plusYears(1))
    }
}

fun summarize(rows: List<FuelEntry>): Totals {
    var volumeMl = BigInteger.ZERO
    var paidWon = BigInteger.ZERO
    for (row in rows) {
        volumeMl += BigInteger.valueOf(row.volumeMl)
        paidWon += BigInteger.valueOf(row.actualWon())
    }
    return Totals(rows.size, volumeMl, paidWon)
}

private val newestFirst = compareByDescending<FuelEntry> { it.date }
    .thenByDescending { it.createdAt }
    .thenByDescending { it.id }

fun suggest(history: List<FuelEntry>, on: LocalDate): Suggestions {
    val eligible = history.filter { it.date <= on }.sortedWith(newestFirst)
    val counts = eligible.groupingBy { it.volumeMl }.eachCount()
    // Counts follow the first occurrence of each volume, and sorting preserves that order on ties.
    val volumes = counts.entries.sortedByDescending { it.value }.take(3).map { it.key }
    return Suggestions(volumes, eligible.firstOrNull()?.unitPriceHundredths)
}
