package kr.oilnote.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigInteger
import java.time.LocalDate
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.Totals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerNavigationTest {
    @Test fun emptyLedgerAndReadFailureAreDifferentAndRetryRecovers() = withUiViewModels {
        val model = open()
        val empty = await(model) { it.load is LedgerLoad.Ready }
        assertEquals(LocalDate.of(2026, 12, 1), empty.range.start)
        assertEquals(Totals(0, BigInteger.ZERO, BigInteger.ZERO), (empty.load as LedgerLoad.Ready).totals)
        ledger.rejectReads = true
        runOnMain { model.onAction(UiAction.RetryLedger) }
        assertEquals(LedgerLoad.Failed, await(model) { it.load == LedgerLoad.Failed }.load)
        ledger.rejectReads = false
        runOnMain { model.onAction(UiAction.RetryLedger) }
        assertTrue(await(model) { it.load is LedgerLoad.Ready }.rows.isEmpty())
    }

    @Test fun aCrossMonthWeekIncludesSundayAndTheFollowingWeekStartsOnMonday() = withUiViewModels {
        ledger.entries.value = listOf(row("first", "2026-11-30"), row("sun", "2026-12-06"), row("mon", "2026-12-07"))
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.WEEK)) }
        assertEquals(listOf("mon"), await(model) { it.load is LedgerLoad.Ready }.rows.map { it.id })
        runOnMain { model.onAction(UiAction.Navigation.ShiftPeriod(-1)) }
        val prior = await(model) { it.load is LedgerLoad.Ready }
        assertEquals(LocalDate.of(2026, 11, 30), prior.range.start)
        assertEquals(LocalDate.of(2026, 12, 7), prior.range.endExclusive)
        assertEquals(listOf("sun", "first"), prior.rows.map { it.id })
    }

    @Test fun sampleTotalsAndBackSelectionMatchTheLedgerRows() = withUiViewModels {
        ledger.entries.value = augustExample()
        val model = open()
        runOnMain { repeat(4) { model.onAction(UiAction.Navigation.ShiftPeriod(-1)) } }
        val august = await(model) { it.load is LedgerLoad.Ready }
        assertTotals(11, 577_000, 1_051_283, august)
        runOnMain {
            model.onAction(UiAction.Navigation.Select("08-10"))
            model.onAction(UiAction.Navigation.Back)
        }
        assertEquals(Destination.LIST, model.state.value.destination)
        assertEquals("08-10", model.state.value.selectedId)
        assertEquals("08-10", model.state.value.listFocus?.id)
        runOnMain { model.onAction(UiAction.Navigation.ShiftPeriod(-1)) }
        assertTotals(3, 160_000, 292_240, await(model) { it.load is LedgerLoad.Ready })
        runOnMain { model.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.YEAR)) }
        assertTotals(14, 737_000, 1_343_523, await(model) { it.load is LedgerLoad.Ready })
    }

    @Test fun deletionCanCancelOrFailBeforeChoosingNextThenPreviousThenAdd() = withUiViewModels {
        ledger.entries.value = listOf(row("a", "2026-12-10"), row("b", "2026-12-09"), row("c", "2026-12-08"))
        val model = open()
        await(model) { it.selected?.id == "a" }
        runOnMain {
            model.onAction(UiAction.Navigation.Select("b"))
            model.onAction(UiAction.Delete)
            model.onAction(UiAction.Dismiss)
        }
        assertEquals(3, model.state.value.rows.size)
        assertEquals("b", model.state.value.selectedId)
        ledger.rejectNextDelete = true
        deleteSelected(model)
        assertEquals("b", await(model) { it.deleteFailed }.selectedId)
        assertEquals(3, model.state.value.rows.size)

        deleteSelected(model)
        val next = await(model) { it.rows.size == 2 && it.destination == Destination.LIST }
        assertEquals("c", next.selectedId)
        assertEquals("c", next.listFocus?.id)
        deleteSelected(model)
        val previous = await(model) { it.rows.size == 1 && it.destination == Destination.LIST }
        assertEquals("a", previous.selectedId)
        assertEquals("a", previous.listFocus?.id)
        deleteSelected(model)
        val empty = await(model) { it.load is LedgerLoad.Ready && it.rows.isEmpty() }
        assertNull(empty.selectedId)
        assertTrue(empty.listFocus != null)
        assertNull(empty.listFocus?.id)
    }

    private fun deleteSelected(model: OilNoteViewModel) = runOnMain {
        model.onAction(UiAction.Delete)
        model.onAction(UiAction.Confirm)
    }

    private fun row(id: String, date: String) = FuelEntry(id, LocalDate.parse(date), 60_000, 181_900, null, 123)

    private fun assertTotals(count: Int, ml: Long, won: Long, state: OilNoteUiState) {
        assertEquals(Totals(count, BigInteger.valueOf(ml), BigInteger.valueOf(won)),
            (state.load as LedgerLoad.Ready).totals)
    }
}
