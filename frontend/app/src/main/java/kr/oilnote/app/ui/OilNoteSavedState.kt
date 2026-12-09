package kr.oilnote.app.ui

import android.os.Bundle
import java.time.LocalDate
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.period
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryDraft
import kr.oilnote.app.ui.entry.EntryField
import kr.oilnote.app.ui.entry.PaymentMode
import kr.oilnote.app.ui.receipt.CaptureTicket
import kr.oilnote.app.ui.receipt.ReceiptReviewState
import kr.oilnote.app.ui.receipt.ReceiptStage

internal const val SESSION = "ledgerSession"
internal const val LIST_POSITION = "ledgerPosition"

internal fun restoreOilNoteState(saved: Bundle?, today: LocalDate): OilNoteUiState {
    val unit = saved?.enum<PeriodUnit>("unit") ?: PeriodUnit.MONTH
    val anchor = saved?.localDate("periodAnchor") ?: today
    val form = saved?.getBundle("form")?.restoreForm()
    val destination = saved?.enum<Destination>("destination") ?: Destination.LIST
    return OilNoteUiState(
        range = period(anchor, unit),
        anchor = anchor,
        unit = unit,
        destination = if (destination == Destination.FORM && form == null) Destination.LIST else destination,
        selectedId = saved?.getString("selectedId"),
        form = form,
    )
}

internal fun OilNoteUiState.saveSession() = Bundle().apply {
    putString("unit", unit.name)
    putString("periodAnchor", anchor.toString())
    putString("destination", destination.name)
    putString("selectedId", selectedId)
    putBundle("form", form?.saveForm())
}

private fun Bundle.restoreForm(): EntryFormState? {
    val id = getString("id") ?: return null
    val date = localDate("date") ?: return null
    val draft = EntryDraft(
        id = id,
        createdAt = getLong("createdAt"),
        date = date,
        editing = getBoolean("editing"),
        returnsToDetail = getBoolean("returnsToDetail"),
        volume = text("volume"),
        price = text("price"),
        paid = text("paid"),
        paymentMode = enum<PaymentMode>("paymentMode") ?: PaymentMode.LINKED,
        dateNeedsConfirmation = getBoolean("dateNeedsConfirmation"),
        dateChosenByUser = getBoolean("dateChosenByUser"),
        paymentChosenByUser = getBoolean("paymentChosenByUser"),
        dirty = getBoolean("dirty"),
        focusedField = enum<EntryField>("focusedField"),
    )
    val capture = getString("captureUri")?.let { CaptureTicket(id, it, getBoolean("launched")) }
    val photo = getString("photo")
    return EntryFormState(
        draft = draft,
        receipt = ReceiptReviewState(
            photo = photo,
            stage = if (photo == null) ReceiptStage.NONE else enum<ReceiptStage>("stage") ?: ReceiptStage.REVIEW,
            expanded = getBoolean("expanded"),
            capture = capture,
            notice = getString("receiptNotice"),
        ),
        showErrors = getBoolean("showErrors"),
        write = when {
            getBoolean("pendingCreate") -> FormWrite.CHECKING
            getBoolean("saveFailed") -> FormWrite.FAILED
            else -> FormWrite.READY
        },
    )
}

private fun EntryFormState.saveForm() = Bundle().apply {
    putString("id", draft.id)
    putLong("createdAt", draft.createdAt)
    putString("date", draft.date.toString())
    putBoolean("editing", draft.editing)
    putBoolean("returnsToDetail", draft.returnsToDetail)
    putText("volume", draft.volume)
    putText("price", draft.price)
    putText("paid", draft.paid)
    putString("paymentMode", draft.paymentMode.name)
    putBoolean("dateNeedsConfirmation", draft.dateNeedsConfirmation)
    putBoolean("dateChosenByUser", draft.dateChosenByUser)
    putBoolean("paymentChosenByUser", draft.paymentChosenByUser)
    putBoolean("dirty", draft.dirty)
    putString("focusedField", draft.focusedField?.name)
    putString("photo", receipt.photo)
    putString("stage", receipt.stage.name)
    putBoolean("expanded", receipt.expanded)
    putString("captureUri", receipt.capture?.uri)
    putBoolean("launched", receipt.capture?.launched == true)
    putString("receiptNotice", receipt.notice)
    putBoolean("showErrors", showErrors)
    putBoolean("saveFailed", saveFailed)
    putBoolean("pendingCreate", !draft.editing && (writeInProgress || saveCheckFailed))
}

private fun Bundle.putText(key: String, value: DraftText) {
    putString(key, value.text)
    putIntArray(key + "Selection", intArrayOf(value.start, value.end))
}

private fun Bundle.text(key: String): DraftText {
    val text = getString(key).orEmpty()
    val selection = getIntArray(key + "Selection") ?: return DraftText(text)
    return DraftText(text, selection[0].coerceIn(0, text.length), selection[1].coerceIn(0, text.length))
}

private fun Bundle.localDate(key: String): LocalDate? =
    getString(key)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

private inline fun <reified T : Enum<T>> Bundle.enum(key: String): T? =
    getString(key)?.let { name -> enumValues<T>().firstOrNull { it.name == name } }
