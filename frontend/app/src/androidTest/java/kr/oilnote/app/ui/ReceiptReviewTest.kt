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

    @Test fun canceledCaptureAndTotalFailureKeepThePhotoForManualEntry() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        val cancelled = startCapture(model)
        val id = model.state.value.form?.draft?.id
        runOnMain { model.onAction(UiAction.CameraResult(cancelled, false)) }
        assertEquals(id, model.state.value.form?.draft?.id)
        assertFalse(model.state.value.form!!.receipt.inReview)
        finishCapture(model)
        val photo = await(model) { it.form?.receipt?.stage == ReceiptStage.FAILED }.form!!.receipt.photo!!
        runOnMain { model.onAction(UiAction.ManualEntry) }
        assertEquals(id, model.state.value.form?.draft?.id)
        assertEquals(photo, model.state.value.form?.receipt?.photo)
        assertTrue(camera.hasFile(photo))
        assertTrue(model.state.value.form!!.inputEnabled)
        assertEquals("", model.state.value.form?.draft?.volume?.text)
        assertEquals(0, ledger.createCalls)
    }

    @Test fun retakingAPartialReceiptRequiresConfirmationOfThePreviousOcrVolume() = withUiViewModels {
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
        assertEquals(0, ledger.createCalls)
        assertEquals(EntryField.VOLUME, model.state.value.form?.draft?.focusedField)
        runOnMain {
            model.onAction(UiAction.ConfirmReceiptField(EntryField.VOLUME))
            model.onAction(UiAction.Save)
        }
        val stored = await(model) { it.form == null && it.selected != null }.selected!!
        assertEquals(60_000L, stored.volumeMl)
        assertEquals(181_900L, stored.unitPriceHundredths)
        assertEquals(109_100L, stored.paidOverrideWon)
        assertEquals(1, ledger.createCalls)
    }

    @Test fun restoringLegacyReceiptDraftRequiresConfirmationOfUnlabeledOcrFields() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved)
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, 109_100)
        finishCapture(model)
        await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }
        val legacy = restoredHandle(saved)
        runOnMain {
            val form = legacy.get<android.os.Bundle>(SESSION)!!.getBundle("form")!!
            form.remove("volumeSource")
            form.remove("priceSource")
        }
        val restored = open(legacy)
        runOnMain { restored.onAction(UiAction.Save) }
        assertEquals(0, ledger.createCalls)
        assertEquals("60", restored.state.value.form?.draft?.volume?.text)
        assertTrue(restored.state.value.form!!.draft.evaluate().errors.containsKey(EntryField.PRICE))
    }

    @Test fun manualReceiptPhotoSurvivesRecreationAndIsRemovedOnDiscard() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved)
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        val photo = await(model) { it.form?.receipt?.stage == ReceiptStage.FAILED }.form!!.receipt.photo!!
        runOnMain { model.onAction(UiAction.ManualEntry) }
        val restored = open(restoredHandle(saved))
        val form = await(restored) { it.form?.receipt?.stage == ReceiptStage.MANUAL }.form!!
        assertEquals(photo, form.receipt.photo)
        assertTrue(camera.hasFile(photo))
        runOnMain {
            restored.onAction(UiAction.Navigation.Back)
            restored.onAction(UiAction.Confirm)
        }
        awaitCondition { !camera.hasFile(photo) }
    }

    @Test fun failedRetakeCannotSavePreviousOcrDuringManualFallback() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, 109_100)
        finishCapture(model)
        await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }
        camera.candidates = ReceiptCandidates()
        finishCapture(model)
        val failed = await(model) { it.form?.receipt?.stage == ReceiptStage.FAILED }.form!!
        runOnMain {
            model.onAction(UiAction.ManualEntry)
            model.onAction(UiAction.Save)
        }
        assertEquals(0, ledger.createCalls)
        val form = model.state.value.form!!
        assertEquals(failed.receipt.photo, form.receipt.photo)
        assertEquals("60", form.draft.volume.text)
        assertEquals(
            setOf(EntryField.DATE, EntryField.VOLUME, EntryField.PRICE, EntryField.PAID),
            form.draft.evaluate().errors.keys,
        )
    }

    @Test fun losingThePhotoBeforeAFailedRetakeDoesNotReuseItsDateOrPayment() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, 181_900, 109_100)
        finishCapture(model)
        val photo = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!.receipt.photo!!
        camera.remove(photo)
        runOnMain { model.onAction(UiAction.CheckPhoto(photo)) }
        await(model) { it.form?.receipt?.stage == ReceiptStage.NONE }
        camera.candidates = ReceiptCandidates()
        finishCapture(model)
        await(model) { it.form?.receipt?.stage == ReceiptStage.FAILED }
        runOnMain {
            model.onAction(UiAction.ManualEntry)
            model.onAction(UiAction.ConfirmReceiptField(EntryField.VOLUME))
            model.onAction(UiAction.ConfirmReceiptField(EntryField.PRICE))
            model.onAction(UiAction.Save)
        }
        assertEquals(0, ledger.createCalls)
        assertEquals(
            setOf(EntryField.DATE, EntryField.PAID),
            model.state.value.form!!.draft.evaluate().errors.keys,
        )
    }

    @Test fun pendingReplacementRestoresAndKeepsAnExplicitZeroAndFillsBlankFields() = withUiViewModels {
        val saved = SavedStateHandle()
        val model = open(saved)
        runOnMain {
            model.onAction(UiAction.Navigation.Add)
            model.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("33.58")))
            model.onAction(UiAction.SpecifyPayment)
            model.onAction(UiAction.ChangeText(EntryField.PAID, DraftText("0")))
        }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 58_000, 148_900, 50_000)
        finishCapture(model)
        await(model) { it.form?.receipt?.stage == ReceiptStage.AWAITING_REPLACEMENT }
        val restored = open(restoredHandle(saved))
        assertEquals("33.58", restored.state.value.form?.draft?.volume?.text)
        runOnMain {
            restored.onAction(UiAction.Save)
            restored.onAction(UiAction.ResolveReceiptReplacement(useReceiptValues = false))
        }
        assertEquals(0, ledger.createCalls)
        val draft = await(restored) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!.draft
        assertEquals("33.58", draft.volume.text)
        assertEquals("1489", draft.price.text)
        assertEquals(0L, draft.evaluate().actual)
    }

    @Test fun dirtyDraftUsesConflictingOcrOnlyAfterExplicitChoice() = withUiViewModels {
        val model = open()
        runOnMain {
            model.onAction(UiAction.Navigation.Add)
            model.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("33.58")))
            model.onAction(UiAction.LinkPayment)
        }
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 58_000, 148_900, 50_000)
        finishCapture(model)
        val waiting = await(model) { it.form?.receipt?.stage == ReceiptStage.AWAITING_REPLACEMENT }.form!!
        assertEquals("33.58", waiting.draft.volume.text)
        assertEquals(PaymentMode.LINKED, waiting.draft.paymentMode)
        runOnMain { model.onAction(UiAction.ResolveReceiptReplacement(useReceiptValues = true)) }
        val accepted = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!.draft
        assertEquals("58", accepted.volume.text)
        assertEquals(50_000L, accepted.evaluate().actual)
        assertEquals(0, ledger.createCalls)
    }
}
