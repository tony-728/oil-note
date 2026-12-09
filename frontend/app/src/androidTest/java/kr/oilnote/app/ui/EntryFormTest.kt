package kr.oilnote.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextContains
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

    private fun display(model: OilNoteViewModel) {
        compose.setContent {
            val state by model.state.collectAsStateWithLifecycle()
            OilNoteScreen(state, model::onAction, readPosition = model::listPosition, onPosition = model::setListPosition)
        }
    }
}
