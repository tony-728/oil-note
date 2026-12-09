package kr.oilnote.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigInteger
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.Totals
import kr.oilnote.app.domain.actualWon
import kr.oilnote.app.domain.period
import kr.oilnote.app.domain.summarize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomFuelRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val example = FuelEntry("example", LocalDate.of(2026, 8, 24), 60_000, 181_900, null, 1)
    private val august = period(example.date, PeriodUnit.MONTH)
    private val july = period(example.date, PeriodUnit.MONTH, offset = -1)
    private lateinit var database: OilDatabase
    private lateinit var repository: RoomFuelRepository

    @Before
    fun openDatabase() {
        database = Room.inMemoryDatabaseBuilder(context, OilDatabase::class.java).build()
        repository = RoomFuelRepository(database.fuelDao())
    }

    @After
    fun closeDatabase() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun simultaneousCreatesOfTheSameDraftSaveOneRow() = runBlocking {
        val start = CompletableDeferred<Unit>()
        val writes = List(2) {
            async(Dispatchers.Default) {
                start.await()
                repository.create(example)
            }
        }
        start.complete(Unit)
        writes.awaitAll()

        assertEquals(listOf(example), repository.observe(august).first())
    }

    @Test
    fun sameContentCanBeRetriedAndAnIdCollisionLeavesTheLedgerUnchanged() = runBlocking {
        repository.create(example)
        repository.create(example)
        val before = repository.observe(august).first()

        val conflict = runCatching { repository.create(example.copy(paidOverrideWon = 109_100)) }

        assertTrue(conflict.exceptionOrNull() is IllegalStateException)
        val after = repository.observe(august).first()
        assertEquals(listOf(example), before)
        assertEquals(before, after)
        assertEquals(summarize(before), summarize(after))
    }

    @Test
    fun failedSqliteInsertKeepsTotalsAndCanBeRetriedWithTheSameId() = runBlocking {
        repository.create(example)
        val pending = example.copy(id = "retry", paidOverrideWon = 109_100)
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL(
            """
            CREATE TRIGGER reject_test_insert BEFORE INSERT ON fuel_entry
            BEGIN
                SELECT RAISE(ABORT, 'Simulated write failure');
            END
            """.trimIndent(),
        )

        val failure = runCatching { repository.create(pending) }

        assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
        assertEquals(totals(1, 60_000, 109_140), summarize(repository.observe(august).first()))

        sqlite.execSQL("DROP TRIGGER reject_test_insert")
        repository.create(pending)
        assertEquals(totals(2, 120_000, 218_240), summarize(repository.observe(august).first()))
    }

    @Test
    fun rejectsAnInvalidOrOverflowingEditEvenWithAnOverride() = runBlocking {
        repository.create(example)
        val overflow = example.copy(volumeMl = Long.MAX_VALUE, paidOverrideWon = 0)
        val invalidEdits = listOf(
            example.copy(volumeMl = 0),
            example.copy(unitPriceHundredths = -1),
            example.copy(paidOverrideWon = -1),
        )

        assertTrue(runCatching { repository.update(overflow) }.exceptionOrNull() is ArithmeticException)
        for (invalid in invalidEdits) {
            assertTrue(runCatching { repository.update(invalid) }.exceptionOrNull() is IllegalArgumentException)
        }
        val missing = runCatching { repository.update(example.copy(id = "missing")) }
        assertTrue(missing.exceptionOrNull() is IllegalStateException)

        val rows = repository.observe(august).first()
        assertEquals(listOf(example), rows)
        assertEquals(totals(1, 60_000, 109_140), summarize(rows))
    }

    @Test
    fun ordersByDateThenCreationTimeThenIdAndKeepsQueryBounds() = runBlocking {
        val augustStart = example.copy(id = "first", date = august.start, createdAt = 99)
        val sameDayHigherId = example.copy(id = "z", createdAt = 2)
        val sameDayLowerId = example.copy(id = "a", createdAt = 2)
        val julyEnd = example.copy(id = "july", date = august.start.minusDays(1))
        val septemberStart = example.copy(id = "september", date = august.endExclusive)
        val inserted = listOf(
            augustStart, septemberStart, sameDayLowerId, julyEnd, example, sameDayHigherId,
        )
        for (row in inserted) repository.create(row)

        val augustRows = listOf(sameDayHigherId, sameDayLowerId, example, augustStart)
        assertEquals(augustRows, repository.observe(august).first())
        assertEquals(augustRows + julyEnd, repository.observeHistory(example.date).first())
        assertEquals(
            listOf(septemberStart) + augustRows + julyEnd,
            repository.observeHistory(septemberStart.date).first(),
        )
    }

    @Test
    fun movingADateUpdatesBothPeriodObserversAndPreservesCreationTime() = runBlocking {
        withTimeout(10_000) {
            repository.create(example)
            val julyRows = Channel<List<FuelEntry>>(Channel.BUFFERED)
            val augustRows = Channel<List<FuelEntry>>(Channel.BUFFERED)
            val julyObserver = launch {
                repository.observe(july).distinctUntilChanged().collect { julyRows.send(it) }
            }
            val augustObserver = launch {
                repository.observe(august).distinctUntilChanged().collect { augustRows.send(it) }
            }
            try {
                assertEquals(emptyList<FuelEntry>(), julyRows.receive())
                assertEquals(listOf(example), augustRows.receive())

                val moved = example.copy(
                    date = july.endExclusive.minusDays(1), volumeMl = 59_000, paidOverrideWon = 109_100,
                )
                repository.update(moved.copy(createdAt = 999))

                val newJuly = julyRows.receive()
                val newAugust = augustRows.receive()
                assertEquals(listOf(moved), newJuly)
                assertEquals(totals(1, 59_000, 109_100), summarize(newJuly))
                assertEquals(emptyList<FuelEntry>(), newAugust)
                assertEquals(totals(0, 0, 0), summarize(newAugust))
            } finally {
                julyObserver.cancel()
                augustObserver.cancel()
            }
        }
    }

    @Test
    fun deleteRemovesOnlyTheSelectedIdAndCanBeRetried() = runBlocking {
        val other = example.copy(id = "other")
        repository.create(example)
        repository.create(other)

        repository.delete(example.id)
        repository.delete(example.id)

        assertEquals(listOf(other), repository.observe(august).first())
        assertEquals(listOf(other), repository.observeHistory(example.date).first())
    }

    @Test
    fun theLastStorableDayIsIncludedWhenThePeriodEndsInYearTenThousand() = runBlocking {
        val first = example.copy(id = "first", date = LocalDate.of(0, 1, 1))
        val last = example.copy(id = "last", date = LocalDate.of(9999, 12, 31))
        repository.create(first)
        repository.create(last)

        assertEquals(listOf(first), repository.observe(period(first.date, PeriodUnit.YEAR)).first())
        assertEquals(listOf(last), repository.observe(period(last.date, PeriodUnit.YEAR)).first())
        assertEquals(listOf(last, first), repository.observeHistory(last.date.plusDays(1)).first())
        assertEquals(emptyList<FuelEntry>(), repository.observeHistory(first.date.minusDays(1)).first())
        val invalidDate = runCatching { repository.create(last.copy(date = last.date.plusDays(1))) }
        assertTrue(invalidDate.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun reopensAFileDatabaseWithIdsCreationTimesAndAllOverrideStates() = runBlocking {
        val name = "fuel-test-${UUID.randomUUID()}.db"
        val zero = example.copy(id = "zero", paidOverrideWon = 0, createdAt = 2)
        val equal = example.copy(id = "equal", paidOverrideWon = 109_140, createdAt = 3)
        try {
            withFileRepository(name) { fileRepository ->
                assertEquals(emptyList<FuelEntry>(), fileRepository.observe(august).first())
                for (row in listOf(example, zero, equal)) fileRepository.create(row)
            }

            withFileRepository(name) { fileRepository ->
                assertEquals(listOf(equal, zero, example), fileRepository.observe(august).first())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun prototypePersonalRecordsMatchTheExpectedPeriodTotals() = runBlocking {
        val records = listOf(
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
        )
        records.forEachIndexed { index, (date, liters, price) ->
            repository.create(
                FuelEntry(
                    id = "sample-$index",
                    date = LocalDate.parse("2026-$date"),
                    volumeMl = liters * 1_000,
                    unitPriceHundredths = price * 100,
                    paidOverrideWon = null,
                    createdAt = index.toLong(),
                ),
            )
        }

        val augustRows = repository.observe(august).first()
        val yearRows = repository.observe(period(example.date, PeriodUnit.YEAR)).first()
        assertEquals(totals(3, 160_000, 292_240), summarize(repository.observe(july).first()))
        assertEquals(totals(11, 577_000, 1_051_283), summarize(augustRows))
        assertEquals(totals(14, 737_000, 1_343_523), summarize(yearRows))
        assertEquals(109_140L, augustRows.single { it.date == example.date }.actualWon())
    }

    private suspend fun withFileRepository(name: String, block: suspend (RoomFuelRepository) -> Unit) {
        val fileDatabase = Room.databaseBuilder(context, OilDatabase::class.java, name).build()
        try {
            block(RoomFuelRepository(fileDatabase.fuelDao()))
        } finally {
            fileDatabase.close()
        }
    }

    private fun totals(count: Int, volumeMl: Long, paidWon: Long): Totals =
        Totals(count, BigInteger.valueOf(volumeMl), BigInteger.valueOf(paidWon))
}
