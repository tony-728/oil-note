package kr.oilnote.app.ui

import java.time.LocalDate
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.Suggestions
import kr.oilnote.app.domain.Totals
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryDraft
import kr.oilnote.app.ui.entry.EntryField
import kr.oilnote.app.ui.receipt.CaptureTicket
import kr.oilnote.app.ui.receipt.ReceiptReviewState
import kr.oilnote.app.ui.receipt.ReceiptStage

internal enum class Destination { LIST, DETAIL, FORM }

internal data class ListPosition(val index: Int = 0, val offset: Int = 0)
internal data class ListFocus(val serial: Int, val id: String?)
internal data class FormFocus(val serial: Int, val field: EntryField)

internal sealed interface LedgerLoad {
    data object Loading : LedgerLoad
    data object Failed : LedgerLoad
    data class Ready(val rows: List<FuelEntry>, val totals: Totals) : LedgerLoad
}

internal enum class FormWrite { READY, SAVING, FAILED, CHECKING, CHECK_FAILED }

internal data class EntryFormState(
    val draft: EntryDraft,
    val receipt: ReceiptReviewState = ReceiptReviewState(),
    val suggestions: Suggestions? = null,
    val showErrors: Boolean = false,
    val focus: FormFocus? = null,
    val write: FormWrite = FormWrite.READY,
) {
    val saving get() = write == FormWrite.SAVING
    val saveFailed get() = write == FormWrite.FAILED
    val checkingSave get() = write == FormWrite.CHECKING
    val saveCheckFailed get() = write == FormWrite.CHECK_FAILED
    val writeInProgress get() = saving || checkingSave
    val inputEnabled get() = !writeInProgress && !saveCheckFailed &&
        !receipt.busy && receipt.stage != ReceiptStage.FAILED
    val canOfferSuggestions get() = !draft.editing &&
        (receipt.stage == ReceiptStage.NONE || receipt.stage == ReceiptStage.MANUAL)
}

internal data class OilNoteUiState(
    val range: DateRange,
    val anchor: LocalDate = range.start,
    val unit: PeriodUnit = PeriodUnit.MONTH,
    val destination: Destination = Destination.LIST,
    val selectedId: String? = null,
    val load: LedgerLoad = LedgerLoad.Loading,
    val form: EntryFormState? = null,
    val listFocus: ListFocus? = null,
    val confirmation: Confirmation? = null,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
) {
    val rows: List<FuelEntry> get() = (load as? LedgerLoad.Ready)?.rows.orEmpty()
    val selected: FuelEntry? get() = rows.firstOrNull { it.id == selectedId }
}

internal sealed interface Confirmation {
    data class Discard(val next: UiAction.Navigation) : Confirmation
    data class Delete(val entry: FuelEntry) : Confirmation
}

internal sealed interface UiAction {
    sealed interface Navigation : UiAction {
        data object Back : Navigation
        data object Add : Navigation
        data object Edit : Navigation
        data class Select(val id: String) : Navigation
        data class ChangeUnit(val unit: PeriodUnit) : Navigation
        data class ShiftPeriod(val offset: Int) : Navigation
    }

    data object RetryLedger : UiAction
    data object Delete : UiAction
    data object Confirm : UiAction
    data object Dismiss : UiAction
    data class ListFocusDone(val serial: Int) : UiAction
    data class SetDate(val date: LocalDate) : UiAction
    data class ChangeText(val field: EntryField, val value: DraftText) : UiAction
    data class GotFocus(val field: EntryField) : UiAction
    data class Focus(val field: EntryField) : UiAction
    data class UseSuggestion(val field: EntryField, val value: Long) : UiAction
    data object SpecifyPayment : UiAction
    data object LinkPayment : UiAction
    data object Save : UiAction
    data object TakeReceipt : UiAction
    data class ConfirmReceiptField(val field: EntryField) : UiAction
    data class ResolveReceiptReplacement(val useReceiptValues: Boolean) : UiAction
    data class CameraLaunched(val ticket: CaptureTicket) : UiAction
    data class CameraResult(val ticket: CaptureTicket, val success: Boolean, val unavailable: Boolean = false) :
        UiAction
    data class CheckPhoto(val uri: String) : UiAction
    data object TogglePhoto : UiAction
    data object ManualEntry : UiAction
}
