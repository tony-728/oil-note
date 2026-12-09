package kr.oilnote.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kr.oilnote.app.domain.differenceWon
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryField
import kr.oilnote.app.ui.entry.PaymentMode
import kr.oilnote.app.ui.receipt.ReceiptStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReceiptReviewTest {
    @Test fun recognizedAmountsAreExplicitAndSaveOnlyAfterReview() = withUiViewModels {
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, 109_100)
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        val review = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!
        assertEquals(PaymentMode.SPECIFIED, review.draft.paymentMode)
        assertEquals(0, ledger.createCalls)
        ledger.rejectNextCreate = true
        runOnMain { model.onAction(UiAction.Save) }
        val retry = await(model) { it.form?.saveFailed == true }.form!!
        assertEquals(review.receipt.photo, retry.receipt.photo)
        assertTrue(camera.hasFile(retry.receipt.photo!!))
        runOnMain { model.onAction(UiAction.Save) }
        val saved = await(model) { it.selected?.paidOverrideWon == 109_100L && it.form == null }
        assertEquals(1, saved.rows.size)
        assertEquals("40원 적게 결제", differenceLabel(saved.selected!!.differenceWon()))
        awaitCondition { !camera.hasFile(review.receipt.photo!!) }
    }

    @Test fun missingPaymentOpensSourceAndRequiresTypedOrLinkedAmount() = withUiViewModels {
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, null)
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        val review = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!
        assertTrue(review.receipt.expanded)
        assertEquals(EntryField.PAID, review.draft.focusedField)
        runOnMain { model.onAction(UiAction.Save) }
        assertEquals(0, ledger.createCalls)
        runOnMain {
            model.onAction(UiAction.ChangeText(EntryField.PAID, DraftText("109,100")))
            model.onAction(UiAction.Save)
        }
        val saved = await(model) { it.selected?.paidOverrideWon == 109_100L && it.form == null }
        assertEquals(1, saved.rows.size)
        assertEquals(1, ledger.createCalls)
    }

    @Test fun losingRestoredPhotoDoesNotConfirmMissingDateOrPayment() = withUiViewModels {
        camera.candidates = ReceiptCandidates(null, 60_000, 181_900, null)
        val saved = SavedStateHandle()
        val model = open(saved = saved)
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        val draft = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!
        camera.remove(draft.receipt.photo!!)

        val restored = open(saved = restoredHandle(saved))
        val fallback = await(restored) { it.form?.receipt?.stage == ReceiptStage.NONE }.form!!
        assertEquals(draft.draft.id, fallback.draft.id)
        assertEquals("60", fallback.draft.volume.text)
        assertEquals("1819", fallback.draft.price.text)
        assertTrue(fallback.draft.dateNeedsConfirmation)
        assertEquals(PaymentMode.AWAITING_AMOUNT, fallback.draft.paymentMode)
        runOnMain { restored.onAction(UiAction.Save) }
        assertEquals(0, ledger.createCalls)
        runOnMain {
            restored.onAction(UiAction.SetDate(LocalDate.of(2026, 12, 10)))
            restored.onAction(UiAction.Save)
        }
        assertEquals(0, ledger.createCalls)
        runOnMain {
            restored.onAction(UiAction.LinkPayment)
            restored.onAction(UiAction.Save)
        }
        val stored = await(restored) { it.form == null && it.selected != null }
        assertEquals(1, ledger.createCalls)
        assertNull(stored.selected?.paidOverrideWon)
    }

    @Test fun recreationAndRetakeCancellationKeepThePreviousReviewAndIgnoreStaleResults() = withUiViewModels {
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, 109_100)
        val saved = SavedStateHandle()
        val original = open(saved = saved)
        runOnMain { original.onAction(UiAction.Navigation.Add) }
        val ticket = startCapture(original)
        runOnMain { original.onAction(UiAction.CameraLaunched(ticket)) }
        val restored = open(saved = restoredHandle(saved))
        assertEquals(ticket.copy(launched = true), restored.state.value.form?.receipt?.capture)
        runOnMain { restored.onAction(UiAction.CameraResult(ticket, true)) }
        await(restored) { it.form?.receipt?.stage == ReceiptStage.REVIEW }

        val retake = startCapture(restored)
        runOnMain { restored.onAction(UiAction.CameraResult(retake, false)) }
        val review = restored.state.value.form!!
        assertEquals(ticket.uri, review.receipt.photo)
        assertEquals("109100", review.draft.paid.text)
        awaitCondition { !camera.hasFile(retake.uri) }

        val abandoned = startCapture(restored)
        runOnMain {
            restored.onAction(UiAction.Navigation.Back)
            restored.onAction(UiAction.Confirm)
            restored.onAction(UiAction.Navigation.Add)
            restored.onAction(UiAction.CameraResult(abandoned, true))
        }
        assertNull(restored.state.value.form?.receipt?.photo)
        assertEquals(0, ledger.createCalls)
        awaitCondition { !camera.hasFile(abandoned.uri) && !camera.hasFile(ticket.uri) }
    }

    @Test fun canceledCaptureAndTotalFailureAllowManualEntry() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        val cancelled = startCapture(model)
        val id = model.state.value.form?.draft?.id
        runOnMain { model.onAction(UiAction.CameraResult(cancelled, false)) }
        assertEquals(id, model.state.value.form?.draft?.id)
        assertFalse(model.state.value.form!!.receipt.inReview)
        finishCapture(model)
        assertNotNull(await(model) { it.form?.receipt?.stage == ReceiptStage.FAILED }.form?.receipt?.photo)
        runOnMain { model.onAction(UiAction.ManualEntry) }
        assertEquals(id, model.state.value.form?.draft?.id)
        assertEquals("", model.state.value.form?.draft?.volume?.text)
        assertEquals(0, ledger.createCalls)
    }

    @Test fun retakingAPartialReceiptKeepsTheManuallySuppliedPrice() = withUiViewModels {
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, null, 109_100)
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        val first = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!
        runOnMain { model.onAction(UiAction.ChangeText(EntryField.PRICE, DraftText("1819"))) }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), null, null, 109_100)
        finishCapture(model)
        val retaken = await(model) {
            it.form?.receipt?.stage == ReceiptStage.REVIEW && it.form.receipt.photo != first.receipt.photo
        }.form!!
        assertEquals("1819", retaken.draft.price.text)
        assertEquals("60", retaken.draft.volume.text)
        assertEquals(109_100L, retaken.draft.evaluate().actual)
        assertEquals(0, ledger.createCalls)
        runOnMain { model.onAction(UiAction.Save) }
        assertEquals(1, await(model) { it.form == null && it.selected != null }.rows.size)
    }
}
