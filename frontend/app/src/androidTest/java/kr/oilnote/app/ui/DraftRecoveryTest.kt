package kr.oilnote.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigInteger
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.actualWon
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DraftRecoveryTest {
    @Test fun restoresUnfinishedDecimalCursorFocusAndScroll() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved = saved)
        runOnMain {
            model.setListPosition(model.state.value.range, ListPosition(4, 18))
            model.onAction(UiAction.Navigation.Add)
            model.onAction(UiAction.GotFocus(EntryField.VOLUME))
            model.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("32.", 1, 2)))
        }
        val restored = open(saved = restoredHandle(saved))
        val form = restored.state.value.form!!
        assertEquals(model.state.value.form!!.draft.id, form.draft.id)
        assertEquals(DraftText("32.", 1, 2), form.draft.volume)
        assertEquals(EntryField.VOLUME, form.draft.focusedField)
        assertNull(form.draft.evaluate().calculated)
        assertEquals(ListPosition(4, 18), runOnMain { restored.listPosition() })
        runOnMain { restored.onAction(UiAction.Navigation.Back) }
        assertTrue(restored.state.value.confirmation is Confirmation.Discard)
        runOnMain { restored.onAction(UiAction.Dismiss) }
        assertEquals(DraftText("32.", 1, 2), restored.state.value.form!!.draft.volume)
    }

    @Test fun aDoubleTapWithFailedFirstWriteKeepsTotalsAndRetriesTheSameDraft() = withUiViewModels {
        val model = open()
        val hold = CompletableDeferred<Unit>()
        ledger.pauseCreate = hold
        ledger.rejectNextCreate = true
        addManualDraft(model)
        val id = model.state.value.form!!.draft.id
        runOnMain {
            model.onAction(UiAction.Save)
            model.onAction(UiAction.Save)
        }
        assertEquals(1, ledger.createCalls)
        hold.complete(Unit)
        val failed = await(model) { it.form?.saveFailed == true }
        assertEquals(BigInteger.ZERO, (failed.load as LedgerLoad.Ready).totals.paidWon)
        assertEquals(id, failed.form?.draft?.id)
        runOnMain { model.onAction(UiAction.Save) }
        val stored = await(model) { it.form == null && it.selected?.id == id }
        assertEquals(2, ledger.createCalls)
        assertEquals(1, stored.rows.size)
        assertEquals(109_140L, stored.selected?.actualWon())
    }

    @Test fun committedWriteDuringStoppedStateRestoresDetailAndEditsTheExistingRow() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved = saved)
        val hold = CompletableDeferred<Unit>()
        ledger.pauseCreate = hold
        addManualDraft(model)
        val draft = model.state.value.form!!.draft
        runOnMain { model.onAction(UiAction.Save) }
        val stoppedSnapshot = restoredHandle(saved)
        hold.complete(Unit)
        await(model) { it.form == null && it.selected?.id == draft.id }

        val restored = open(stoppedSnapshot)
        val detail = await(restored) { it.destination == Destination.DETAIL && it.selected?.id == draft.id }
        assertNull(detail.form)
        runOnMain {
            restored.onAction(UiAction.Navigation.Edit)
            restored.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("59")))
            restored.onAction(UiAction.Save)
        }
        val edited = await(restored) { it.form == null && it.selected?.volumeMl == 59_000L }
        assertEquals(draft.id, edited.selected?.id)
        assertEquals(draft.createdAt, edited.selected?.createdAt)
        assertEquals(1, ledger.createCalls)
        assertEquals(1, ledger.entries.value.size)
    }

    @Test fun pendingWriteWithNoCommitRestoresTheSameEditableDraftForRetry() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved = saved)
        val hold = CompletableDeferred<Unit>()
        ledger.pauseCreate = hold
        ledger.rejectNextCreate = true
        addManualDraft(model)
        val id = model.state.value.form!!.draft.id
        runOnMain { model.onAction(UiAction.Save) }
        val stoppedSnapshot = restoredHandle(saved)
        hold.complete(Unit)
        await(model) { it.form?.saveFailed == true }

        val restored = open(stoppedSnapshot)
        val retry = await(restored) { it.form?.inputEnabled == true }.form!!
        assertEquals(id, retry.draft.id)
        assertEquals("60", retry.draft.volume.text)
        assertTrue(ledger.entries.value.isEmpty())
        runOnMain { restored.onAction(UiAction.Save) }
        assertNotNull(await(restored) { it.form == null && it.selected?.id == id }.selected)
        assertEquals(1, ledger.entries.value.size)
    }

    @Test fun unavailableReadDuringRecoveryCanBeRetriedWithoutIssuingACreate() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved = saved)
        val hold = CompletableDeferred<Unit>()
        ledger.pauseCreate = hold
        addManualDraft(model)
        val id = model.state.value.form!!.draft.id
        runOnMain { model.onAction(UiAction.Save) }
        val stoppedSnapshot = restoredHandle(saved)
        hold.complete(Unit)
        await(model) { it.form == null && it.selected?.id == id }

        ledger.rejectReads = true
        val restored = open(stoppedSnapshot)
        val unavailable = await(restored) { it.form?.saveCheckFailed == true }.form!!
        assertFalse(unavailable.inputEnabled)
        runOnMain {
            restored.onAction(UiAction.Navigation.Back)
            restored.onAction(UiAction.Dismiss)
        }
        assertTrue(restored.state.value.form!!.saveCheckFailed)
        ledger.rejectReads = false
        runOnMain { restored.onAction(UiAction.Save) }
        await(restored) { it.form == null && it.selected?.id == id }
        assertEquals(1, ledger.createCalls)
    }

    @Test fun movingAnExistingEntryUpdatesTheNewAndOldPeriods() = withUiViewModels {
        val initial = FuelEntry("existing", LocalDate.of(2026, 12, 10), 40_000, 181_900, 72_700, 121)
        ledger.entries.value = listOf(initial)
        val model = open()
        await(model) { it.selected?.id == initial.id }
        runOnMain {
            model.onAction(UiAction.Navigation.Edit)
            model.onAction(UiAction.SetDate(LocalDate.of(2026, 11, 19)))
            model.onAction(UiAction.Save)
        }
        val moved = await(model) { it.form == null && it.selected?.date == LocalDate.of(2026, 11, 19) }
        assertEquals(initial.copy(date = LocalDate.of(2026, 11, 19)), moved.selected)
        assertEquals(BigInteger.valueOf(72_700), (moved.load as LedgerLoad.Ready).totals.paidWon)
        runOnMain { model.onAction(UiAction.Navigation.ShiftPeriod(1)) }
        val nowEmpty = await(model) { it.load is LedgerLoad.Ready }
        assertEquals(LocalDate.of(2026, 12, 1), nowEmpty.range.start)
        assertTrue(nowEmpty.rows.isEmpty())
    }

    @Test fun datedSuggestionsFillOnlyTheirOwnFields() = withUiViewModels {
        ledger.entries.value = augustExample()
        val model = open()
        runOnMain {
            model.onAction(UiAction.Navigation.Add)
            model.onAction(UiAction.SetDate(LocalDate.of(2026, 9, 1)))
        }
        val suggested = await(model) { it.form?.suggestions?.volumesMl?.isNotEmpty() == true }.form!!
        assertEquals(listOf(60_000L, 58_000L, 40_000L), suggested.suggestions?.volumesMl)
        assertEquals(181_900L, suggested.suggestions?.unitPriceHundredths)
        runOnMain { model.onAction(UiAction.UseSuggestion(EntryField.VOLUME, 58_000)) }
        assertEquals("", model.state.value.form!!.draft.price.text)
        runOnMain { model.onAction(UiAction.UseSuggestion(EntryField.PRICE, 181_900)) }
        val draft = model.state.value.form!!.draft
        assertEquals("58", draft.volume.text)
        assertEquals(105_502L, draft.evaluate().actual)
        assertFalse(draft.dateNeedsConfirmation)
    }

    private fun addManualDraft(model: OilNoteViewModel) = runOnMain {
        model.onAction(UiAction.Navigation.Add)
        model.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("60")))
        model.onAction(UiAction.ChangeText(EntryField.PRICE, DraftText("1819")))
    }
}
