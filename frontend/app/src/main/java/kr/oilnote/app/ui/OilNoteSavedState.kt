package kr.oilnote.app.ui

import android.os.Bundle
import java.time.LocalDate
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.period
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryDraft
import kr.oilnote.app.ui.entry.EntryField
import kr.oilnote.app.ui.entry.PaymentMode
import kr.oilnote.app.ui.entry.ReceiptFieldSource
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
    val photo = getString("photo")
    val volume = text("volume")
    val price = text("price")
    val pending = getBundle("pendingReceipt")?.let {
        ReceiptCandidates(it.localDate("date"), it.receiptLong("volume"), it.receiptLong("price"), it.receiptLong("paid"))
    }
    val stage = when {
        photo == null -> ReceiptStage.NONE
        else -> enum<ReceiptStage>("stage") ?: ReceiptStage.REVIEW
    }
    val draft = EntryDraft(
        id = id,
        createdAt = getLong("createdAt"),
        date = date,
        editing = getBoolean("editing"),
        returnsToDetail = getBoolean("returnsToDetail"),
        volume = volume,
        price = price,
        volumeSource = enum<ReceiptFieldSource>("volumeSource") ?: legacySource(photo, volume),
        priceSource = enum<ReceiptFieldSource>("priceSource") ?: legacySource(photo, price),
        paid = text("paid"),
        paymentMode = enum<PaymentMode>("paymentMode") ?: PaymentMode.LINKED,
        dateNeedsConfirmation = getBoolean("dateNeedsConfirmation"),
        dateChosenByUser = getBoolean("dateChosenByUser"),
        paymentChosenByUser = getBoolean("paymentChosenByUser"),
        receiptReviewed = getBoolean("receiptReviewed", stage == ReceiptStage.REVIEW),
        dirty = getBoolean("dirty"),
        focusedField = enum<EntryField>("focusedField"),
    )
    val capture = getString("captureUri")?.let { CaptureTicket(id, it, getBoolean("launched")) }
    return EntryFormState(
        draft = draft,
        receipt = ReceiptReviewState(
            photo = photo,
            stage = if (stage == ReceiptStage.AWAITING_REPLACEMENT && pending == null) ReceiptStage.MANUAL else stage,
            expanded = getBoolean("expanded"),
            capture = capture,
            notice = getString("receiptNotice"),
            pendingCandidates = pending.takeIf { stage == ReceiptStage.AWAITING_REPLACEMENT },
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
    putString("volumeSource", draft.volumeSource.name)
    putString("priceSource", draft.priceSource.name)
    putText("paid", draft.paid)
    putString("paymentMode", draft.paymentMode.name)
    putBoolean("dateNeedsConfirmation", draft.dateNeedsConfirmation)
    putBoolean("dateChosenByUser", draft.dateChosenByUser)
    putBoolean("paymentChosenByUser", draft.paymentChosenByUser)
    putBoolean("receiptReviewed", draft.receiptReviewed)
    putBoolean("dirty", draft.dirty)
    putString("focusedField", draft.focusedField?.name)
    putString("photo", receipt.photo)
    putString("stage", receipt.stage.name)
    putBoolean("expanded", receipt.expanded)
    putString("captureUri", receipt.capture?.uri)
    putBoolean("launched", receipt.capture?.launched == true)
    putString("receiptNotice", receipt.notice)
    receipt.pendingCandidates?.let { candidate ->
        putBundle("pendingReceipt", Bundle().apply {
            putString("date", candidate.date?.toString())
            candidate.volumeMl?.let { putLong("volume", it) }
            candidate.unitPriceHundredths?.let { putLong("price", it) }
            candidate.paidWon?.let { putLong("paid", it) }
        })
    }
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

private fun Bundle.receiptLong(key: String): Long? = if (containsKey(key)) getLong(key) else null

private fun legacySource(photo: String?, value: DraftText): ReceiptFieldSource =
    if (photo != null && value.text.isNotBlank()) ReceiptFieldSource.PREVIOUS_OCR else ReceiptFieldSource.USER_INPUT

private inline fun <reified T : Enum<T>> Bundle.enum(key: String): T? =
    getString(key)?.let { name -> enumValues<T>().firstOrNull { it.name == name } }
