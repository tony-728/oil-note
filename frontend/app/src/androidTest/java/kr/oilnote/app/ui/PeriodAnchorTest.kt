package kr.oilnote.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryField
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PeriodAnchorTest {
    @Test fun firstUnitChangeUsesTodayAndRecreationKeepsThatAnchor() = withUiViewModels {
        val saved = SavedStateHandle()
        val first = open(saved = saved)
        assertEquals(LocalDate.of(2026, 12, 1), first.state.value.range.start)
        runOnMain { first.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.WEEK)) }
        assertEquals(LocalDate.of(2026, 12, 7), first.state.value.range.start)
        runOnMain { first.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.YEAR)) }

        val restored = open(saved = restoredHandle(saved))
        runOnMain { restored.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.WEEK)) }
        assertEquals(LocalDate.of(2026, 12, 7), restored.state.value.range.start)
    }

    @Test fun savingAnchorsUnitChangesToTheFuelDate() = withUiViewModels {
        val model = open()
        runOnMain {
            model.onAction(UiAction.Navigation.Add)
            model.onAction(UiAction.SetDate(LocalDate.of(2026, 8, 19)))
            model.onAction(UiAction.ChangeText(EntryField.VOLUME, DraftText("60")))
            model.onAction(UiAction.ChangeText(EntryField.PRICE, DraftText("1819")))
            model.onAction(UiAction.Save)
        }
        await(model) { it.destination == Destination.DETAIL && it.selected != null }
        runOnMain { model.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.WEEK)) }
        assertEquals(LocalDate.of(2026, 8, 17), model.state.value.range.start)
    }

    @Test fun arrowMovementReplacesTheAnchorWithTheMovedPeriodStart() = withUiViewModels {
        val model = open()
        runOnMain {
            model.onAction(UiAction.Navigation.ShiftPeriod(-1))
            model.onAction(UiAction.Navigation.ChangeUnit(PeriodUnit.WEEK))
        }
        assertEquals(LocalDate.of(2026, 10, 26), model.state.value.range.start)
        assertEquals(LocalDate.of(2026, 11, 2), model.state.value.range.endExclusive)
    }
}
