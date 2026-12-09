package kr.oilnote.app.ui

import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kr.oilnote.app.data.FuelRepository
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.ui.receipt.CaptureTicket
import kr.oilnote.app.ui.receipt.ReceiptAccess
import org.junit.Assert.assertTrue

internal fun withUiViewModels(test: UiViewModels.() -> Unit) {
    val models = UiViewModels()
    try {
        models.test()
    } finally {
        models.close()
    }
}

internal class UiViewModels {
    val ledger = MemoryLedger()
    val camera = ReceiptFixture()
    private val stores = mutableListOf<ViewModelStore>()
    private val clock = Clock.fixed(Instant.parse("2026-12-10T04:00:00Z"), ZoneId.of("Asia/Seoul"))

    fun open(saved: SavedStateHandle = SavedStateHandle()): OilNoteViewModel = runOnMain {
        val store = ViewModelStore().also { stores.add(it) }
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        ViewModelProvider(store, viewModelFactory {
            initializer { OilNoteViewModel(app, saved, ledger, camera.access, clock) }
        })[OilNoteViewModel::class.java]
    }

    fun close() = runOnMain { stores.forEach { it.clear() } }

    fun startCapture(model: OilNoteViewModel): CaptureTicket {
        runOnMain { model.onAction(UiAction.TakeReceipt) }
        return await(model) { it.form?.receipt?.capture != null }.form!!.receipt.capture!!
    }

    fun finishCapture(model: OilNoteViewModel) {
        val ticket = startCapture(model)
        runOnMain {
            model.onAction(UiAction.CameraLaunched(ticket))
            model.onAction(UiAction.CameraResult(ticket, true))
        }
    }
}

internal fun restoredHandle(handle: SavedStateHandle): SavedStateHandle = runOnMain {
    val session = handle.get<Bundle>(SESSION)?.let { Bundle(it) }
    val position = handle.get<IntArray>(LIST_POSITION)?.copyOf()
    SavedStateHandle(mapOf(SESSION to session, LIST_POSITION to position))
}

internal fun <T> runOnMain(action: () -> T): T {
    var result: Result<T>? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(action) }
    return checkNotNull(result).getOrThrow()
}

internal fun await(model: OilNoteViewModel, condition: (OilNoteUiState) -> Boolean): OilNoteUiState {
    awaitCondition { condition(model.state.value) }
    return model.state.value
}

internal fun awaitCondition(condition: () -> Boolean) {
    val timeout = SystemClock.uptimeMillis() + 5_000
    while (!condition() && SystemClock.uptimeMillis() < timeout) SystemClock.sleep(10)
    assertTrue("Expected condition within five seconds", condition())
}

internal class ReceiptFixture {
    @Volatile var candidates = ReceiptCandidates()
    private val active = ConcurrentHashMap.newKeySet<String>()
    private val sequence = AtomicInteger()
    val access = ReceiptAccess(
        create = { ("content://fixture/receipt-" + sequence.incrementAndGet()).also { active.add(it) } },
        discard = { active.remove(it) },
        cleanOrphans = { active.retainAll(it) },
        available = active::contains,
        read = { candidates },
    )

    fun hasFile(uri: String) = uri in active
    fun remove(uri: String) { active.remove(uri) }
}

internal class MemoryLedger : FuelRepository {
    val entries = MutableStateFlow<List<FuelEntry>>(emptyList())
    @Volatile var rejectReads = false
    @Volatile var rejectNextCreate = false
    @Volatile var rejectNextDelete = false
    @Volatile var createCalls = 0
        private set
    var pauseCreate: CompletableDeferred<Unit>? = null

    override fun observe(range: DateRange) = flow {
        check(!rejectReads)
        emitAll(entries.map { rows ->
            rows.filter { it.date >= range.start && it.date < range.endExclusive }.sortedWith(newestFirst)
        })
    }

    override fun observeHistory(on: LocalDate) =
        entries.map { rows -> rows.filter { it.date <= on }.sortedWith(newestFirst) }

    override suspend fun create(entry: FuelEntry) {
        createCalls++
        pauseCreate?.await()
        if (rejectNextCreate) {
            rejectNextCreate = false
            error("Write failed")
        }
        val existing = entries.value.firstOrNull { it.id == entry.id }
        check(existing == null || existing == entry)
        if (existing == null) entries.value = entries.value + entry
    }

    override suspend fun update(entry: FuelEntry) {
        check(entries.value.any { it.id == entry.id })
        entries.value = entries.value.map { if (it.id == entry.id) entry else it }
    }

    override suspend fun delete(id: String) {
        if (rejectNextDelete) {
            rejectNextDelete = false
            error("Delete failed")
        }
        entries.value = entries.value.filterNot { it.id == id }
    }

    private val newestFirst = compareByDescending<FuelEntry> { it.date }
        .thenByDescending { it.createdAt }.thenByDescending { it.id }
}

internal fun augustExample(): List<FuelEntry> = listOf(
    Triple("07-22", 40, 1849), Triple("07-23", 60, 1819), Triple("07-27", 60, 1819),
    Triple("08-03", 58, 1819), Triple("08-06", 58, 1819), Triple("08-10", 40, 1862),
    Triple("08-12", 60, 1819), Triple("08-14", 58, 1819), Triple("08-19", 50, 1819),
    Triple("08-21", 58, 1819), Triple("08-24", 60, 1819), Triple("08-26", 45, 1819),
    Triple("08-28", 40, 1819), Triple("08-31", 50, 1819),
).mapIndexed { index, (date, liters, price) ->
    FuelEntry(date, LocalDate.parse("2026-$date"), liters * 1000L, price * 100L, null, index.toLong())
}
