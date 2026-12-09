package kr.oilnote.app.domain

import java.math.BigInteger
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class LedgerRulesTest {
    @Test
    fun weekStartsOnMondayAndCanCrossAYearBoundary() {
        val yearEnd = day("2026-12-31")
        val yearEndWeek = DateRange(day("2026-12-28"), day("2027-01-04"))
        val followingWeek = DateRange(day("2027-01-04"), day("2027-01-11"))

        assertEquals(yearEndWeek, period(yearEnd, PeriodUnit.WEEK))
        assertEquals(yearEndWeek, period(day("2027-01-03"), PeriodUnit.WEEK))
        assertEquals(followingWeek, period(day("2027-01-04"), PeriodUnit.WEEK))
        assertEquals(followingWeek, period(yearEnd, PeriodUnit.WEEK, offset = 1))
    }

    @Test
    fun monthAndYearOffsetsStartOnCalendarBoundaries() {
        val januaryEnd = day("2024-01-31")
        assertEquals(
            DateRange(day("2024-02-01"), day("2024-03-01")),
            period(januaryEnd, PeriodUnit.MONTH, offset = 1),
        )
        assertEquals(
            DateRange(day("2023-12-01"), day("2024-01-01")),
            period(januaryEnd, PeriodUnit.MONTH, offset = -1),
        )
        assertEquals(
            DateRange(day("2023-01-01"), day("2024-01-01")),
            period(januaryEnd, PeriodUnit.YEAR, offset = -1),
        )
    }

    @Test
    fun suggestsVolumeByFrequencyAndUsesMostRecentPriceInThePrototypeLedger() {
        val suggestions = suggest(prototypeLedger, day("2026-09-01"))

        assertEquals(Suggestions(listOf(60_000, 58_000, 40_000), 181_900), suggestions)
        assertEquals(105_502L, calculatedWon(58_000, 181_900))
    }

    @Test
    fun resolvesSuggestionTiesByDateThenCreationTimeThenId() {
        val on = day("2026-09-01")
        val history = listOf(
            entry("earlier-date", on.minusDays(1), 10_000, 170_000, 99),
            entry("c", on, 30_000, 180_000, 2),
            entry("future", on.plusDays(1), 99_000, 250_000, 10),
            entry("a", on, 50_000, 190_000, 3),
            entry("b", on, 40_000, 185_000, 3),
        )

        assertEquals(Suggestions(listOf(40_000, 50_000, 30_000), 185_000), suggest(history, on))
    }

    @Test
    fun sumsThePrototypePeriodsAndKeepsTheOriginalAugust24Amount() {
        val anchor = day("2026-08-31")
        fun totalsFor(unit: PeriodUnit, offset: Int = 0): Totals {
            val range = period(anchor, unit, offset)
            return summarize(prototypeLedger.filter { it.date >= range.start && it.date < range.endExclusive })
        }

        assertEquals(totals(3, 160_000, 292_240), totalsFor(PeriodUnit.MONTH, offset = -1))
        assertEquals(totals(11, 577_000, 1_051_283), totalsFor(PeriodUnit.MONTH))
        assertEquals(totals(14, 737_000, 1_343_523), totalsFor(PeriodUnit.YEAR))
        assertEquals(109_140L, prototypeLedger.single { it.date == day("2026-08-24") }.actualWon())
    }

    @Test
    fun totalsUseActualPaymentsAndCanExceedLong() {
        val first = entry("first", day("2026-09-01"), Long.MAX_VALUE, 100_000, 0)
        val override = first.copy(id = "override", paidOverrideWon = Long.MAX_VALUE - 1)
        val zero = first.copy(id = "zero", volumeMl = 1, paidOverrideWon = 0)

        assertEquals(
            Totals(3, BigInteger("18446744073709551615"), BigInteger("18446744073709551613")),
            summarize(listOf(first, override, zero)),
        )
    }

    @Test
    fun emptyLedgerHasNoSuggestionsAndZeroTotals() {
        assertEquals(Suggestions(emptyList(), null), suggest(emptyList(), day("2026-09-01")))
        assertEquals(totals(0, 0, 0), summarize(emptyList()))
    }

    private fun day(date: String): LocalDate = LocalDate.parse(date)

    private fun totals(count: Int, volumeMl: Long, paidWon: Long): Totals =
        Totals(count, BigInteger.valueOf(volumeMl), BigInteger.valueOf(paidWon))

    private fun entry(id: String, date: LocalDate, volumeMl: Long, price: Long, createdAt: Long) =
        FuelEntry(id, date, volumeMl, price, paidOverrideWon = null, createdAt = createdAt)

    private val prototypeLedger = listOf(
        Triple("07-22", 40L, 1_849L),
        Triple("07-23", 60L, 1_819L),
        Triple("07-27", 60L, 1_819L),
        Triple("08-03", 58L, 1_819L),
        Triple("08-06", 58L, 1_819L),
        Triple("08-10", 40L, 1_862L),
        Triple("08-12", 60L, 1_819L),
        Triple("08-14", 58L, 1_819L),
        Triple("08-19", 50L, 1_819L),
        Triple("08-21", 58L, 1_819L),
        Triple("08-24", 60L, 1_819L),
        Triple("08-26", 45L, 1_819L),
        Triple("08-28", 40L, 1_819L),
        Triple("08-31", 50L, 1_819L),
    ).mapIndexed { index, (date, liters, price) ->
        entry("sample-$index", day("2026-$date"), liters * 1_000, price * 100, index.toLong())
    }
}
