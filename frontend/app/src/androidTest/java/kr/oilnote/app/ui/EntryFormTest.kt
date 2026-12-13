package kr.oilnote.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.ui.receipt.ReceiptReviewState
import kr.oilnote.app.ui.receipt.ReceiptStage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EntryFormTest {
    @get:Rule val compose = createComposeRule()

    @Test fun manualPaymentCanBeTypedAndTheButtonConfirmsTheExactAmount() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        display(model)

        compose.onNodeWithTag("field-VOLUME").performScrollTo().performTextReplacement("60")
        compose.onNodeWithTag("field-PRICE").performScrollTo().performTextReplacement("1819")
        compose.onNodeWithText("결제액 수정").performScrollTo().performClick()
        compose.onNodeWithTag("field-PAID").performScrollTo().performTextReplacement("109,100")
        assertEquals(0, ledger.createCalls)
        compose.onNodeWithTag("save-entry").performScrollTo().assertTextContains("109,100원 저장").performClick()
        await(model) { it.form == null && it.selected?.paidOverrideWon == 109_100L }
        assertEquals(1, ledger.createCalls)
    }

    @Test fun receiptReviewUsesTheSameFormAndShowsTheStoredDifference() = withUiViewModels {
        val model = open()
        camera.candidates = ReceiptCandidates(LocalDate.of(2026, 12, 10), 60_000, null, 109_100)
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        finishCapture(model)
        await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }
        display(model)

        compose.onNodeWithTag("field-PRICE").performScrollTo().performTextReplacement("1819")
        assertEquals(0, ledger.createCalls)
        compose.onNodeWithTag("save-entry").performScrollTo()
            .assertTextContains("109,100원 확인하고 저장").performClick()
        await(model) { it.form == null && it.selected?.paidOverrideWon == 109_100L }
        compose.onAllNodesWithText("40원 적게 결제").onFirst().assertExists()
    }

    @Test fun dirtyManualDraftKeepsReceiptActionInPlace() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        display(model)
        val capture = compose.onNodeWithText("영수증 촬영")
        val heading = compose.onNodeWithText("주유 기록 추가")
        val initial = capture.assertIsDisplayed().getUnclippedBoundsInRoot().top -
            heading.getUnclippedBoundsInRoot().top
        compose.onNodeWithTag("field-VOLUME").performTextReplacement("33.58")
        val afterTyping = capture.performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot().top -
            heading.getUnclippedBoundsInRoot().top
        assertEquals(initial.value, afterTyping.value, 1f)
    }

    @Test fun aDiscardPromptTakesPriorityOverAReceiptReplacementPrompt() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        val draftState = model.state.value
        val visibleState = mutableStateOf(draftState.copy(
            form = draftState.form!!.copy(receipt = ReceiptReviewState(
                stage = ReceiptStage.AWAITING_REPLACEMENT,
                pendingCandidates = ReceiptCandidates(volumeMl = 58_000),
            )),
            confirmation = Confirmation.Discard(UiAction.Navigation.Back),
        ))
        compose.setContent { OilNoteScreen(visibleState.value, {}) }
        compose.onNodeWithText("변경 내용을 버릴까요?").assertExists()
        compose.onNodeWithText("영수증 값으로 바꿀까요?").assertDoesNotExist()
        compose.runOnIdle { visibleState.value = visibleState.value.copy(confirmation = null) }
        compose.onNodeWithText("영수증 값으로 바꿀까요?").assertExists()
    }

    private fun display(model: OilNoteViewModel) {
        compose.setContent {
            val state by model.state.collectAsStateWithLifecycle()
            OilNoteScreen(state, model::onAction, readPosition = model::listPosition, onPosition = model::setListPosition)
        }
    }
}
