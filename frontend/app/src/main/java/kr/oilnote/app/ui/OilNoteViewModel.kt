package kr.oilnote.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.oilnote.app.OilNoteApplication
import kr.oilnote.app.data.FuelRepository
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.period
import kr.oilnote.app.domain.suggest
import kr.oilnote.app.domain.summarize
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.ui.entry.DraftText
import kr.oilnote.app.ui.entry.EntryDraft
import kr.oilnote.app.ui.entry.EntryField
import kr.oilnote.app.ui.entry.PaymentMode
import kr.oilnote.app.ui.entry.scaledInput
import kr.oilnote.app.ui.receipt.CaptureTicket
import kr.oilnote.app.ui.receipt.ReceiptAccess
import kr.oilnote.app.ui.receipt.ReceiptReviewState
import kr.oilnote.app.ui.receipt.ReceiptStage

internal class OilNoteViewModel(
    application: Application,
    private val saved: SavedStateHandle,
    private val repository: FuelRepository,
    private val receipts: ReceiptAccess,
    private val clock: Clock = Clock.systemDefaultZone(),
) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow(restoreOilNoteState(saved[SESSION], LocalDate.now(clock)))
    val state: StateFlow<OilNoteUiState> = mutable.asStateFlow()
    private val current get() = mutable.value
    private var ledgerJob: Job? = null
    private var historyJob: Job? = null
    private var readJob: Job? = null
    private var focusSerial = 0
    private val receiptStartup: Job

    init {
        observeLedger()
        observeSuggestions(suggestionKey(current.form))
        val restored = current.form
        receiptStartup = viewModelScope.launch {
            val active = setOfNotNull(restored?.receipt?.photo, restored?.receipt?.capture?.uri)
            withContext(Dispatchers.IO) { runCatching { receipts.cleanOrphans(active) } }
            if (restored != null && current.form?.draft?.id == restored.draft.id) {
                restored.receipt.capture?.let {
                    if (!isAvailable(it.uri)) cameraResult(it, false, unavailable = true)
                }
                restored.receipt.photo?.let {
                    if (restored.receipt.stage == ReceiptStage.READING) readReceipt(restored.draft.id, it)
                    else checkPhoto(it)
                }
            }
        }
    }

    fun listPosition(): ListPosition = saved.get<IntArray>(LIST_POSITION)?.let {
        ListPosition(it[0], it[1])
    } ?: ListPosition()

    fun setListPosition(range: DateRange, position: ListPosition) {
        if (range == current.range && position != listPosition()) {
            saved[LIST_POSITION] = intArrayOf(position.index, position.offset)
        }
    }

    fun onAction(action: UiAction) {
        when (action) {
            is UiAction.Navigation -> navigate(action)
            UiAction.RetryLedger -> observeLedger()
            UiAction.Delete -> if (!current.deleting && current.form == null) {
                current.selected?.let { publish(current.copy(confirmation = Confirmation.Delete(it))) }
            }
            UiAction.Confirm -> confirm()
            UiAction.Dismiss -> publish(current.copy(confirmation = null))
            is UiAction.ListFocusDone -> if (current.listFocus?.serial == action.serial) {
                publish(current.copy(listFocus = null))
            }
            UiAction.TakeReceipt -> takeReceipt()
            is UiAction.CameraLaunched -> {
                val form = current.form
                if (form != null && form.receipt.capture == action.ticket) {
                    setForm(form.copy(receipt = form.receipt.copy(capture = action.ticket.copy(launched = true))))
                }
            }
            is UiAction.CameraResult -> cameraResult(action.ticket, action.success, action.unavailable)
            is UiAction.CheckPhoto -> checkPhoto(action.uri)
            UiAction.TogglePhoto -> current.form?.let {
                setForm(it.copy(receipt = it.receipt.copy(expanded = !it.receipt.expanded)))
            }
            UiAction.ManualEntry -> current.form?.let { if (!it.saving) manualEntry(it) }
            else -> current.form?.takeIf { it.inputEnabled }?.let { editForm(it, action) }
        }
    }

    private fun editForm(form: EntryFormState, action: UiAction) {
        val draft = form.draft
        when (action) {
            is UiAction.SetDate -> setForm(form.copy(
                draft = draft.copy(
                    date = action.date,
                    dateNeedsConfirmation = false,
                    dirty = draft.dirty || draft.date != action.date || draft.dateNeedsConfirmation,
                ),
                saveFailed = false,
            ))
            is UiAction.ChangeText -> {
                val next = draft.withText(action.field, action.value)
                val unchangedText = next.volume.text == draft.volume.text &&
                    next.price.text == draft.price.text && next.paid.text == draft.paid.text
                setForm(form.copy(draft = next, saveFailed = form.saveFailed && unchangedText))
            }
            is UiAction.GotFocus -> setForm(form.copy(draft = draft.copy(focusedField = action.field)))
            is UiAction.Focus -> setForm(form.withFocus(action.field))
            is UiAction.UseSuggestion -> {
                val decimals = if (action.field == EntryField.VOLUME) 3 else 2
                val next = if (action.field == EntryField.VOLUME) EntryField.PRICE else EntryField.SAVE
                setForm(form.copy(
                    draft = draft.withText(action.field, DraftText(scaledInput(action.value, decimals))),
                    saveFailed = false,
                ).withFocus(next))
            }
            UiAction.SpecifyPayment -> {
                val specified = if (draft.paymentMode == PaymentMode.LINKED) {
                    draft.specifyPayment(draft.evaluate().calculated?.toString().orEmpty())
                } else draft
                setForm(form.copy(draft = specified, saveFailed = false).withFocus(EntryField.PAID))
            }
            UiAction.LinkPayment -> setForm(
                form.copy(draft = draft.linkPayment(), saveFailed = false).withFocus(EntryField.SAVE)
            )
            UiAction.Save -> save(form)
            else -> Unit
        }
    }

    private fun observeLedger() {
        ledgerJob?.cancel()
        val range = current.range
        publish(current.copy(load = LedgerLoad.Loading))
        ledgerJob = viewModelScope.launch {
            try {
                repository.observe(range).collect { rows ->
                    if (current.range != range) return@collect
                    val chosen = if (current.form != null || current.deleting || rows.any { it.id == current.selectedId }) {
                        current.selectedId
                    } else rows.firstOrNull()?.id
                    val destination = if (chosen == null && current.destination == Destination.DETAIL) {
                        Destination.LIST
                    } else current.destination
                    publish(current.copy(
                        load = LedgerLoad.Ready(rows, summarize(rows)),
                        selectedId = chosen,
                        destination = destination,
                    ))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (current.range == range) publish(current.copy(load = LedgerLoad.Failed))
            }
        }
    }

    private fun observeSuggestions(key: Pair<String, LocalDate>?) {
        historyJob?.cancel()
        if (key == null) return
        historyJob = viewModelScope.launch {
            try {
                repository.observeHistory(key.second).collect { rows ->
                    current.form?.takeIf { suggestionKey(it) == key }?.let {
                        setForm(it.copy(suggestions = suggest(rows, key.second)))
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                current.form?.takeIf { suggestionKey(it) == key }?.let { setForm(it.copy(suggestions = null)) }
            }
        }
    }

    private fun suggestionKey(form: EntryFormState?): Pair<String, LocalDate>? =
        form?.takeIf { it.canOfferSuggestions }?.draft?.let { it.id to it.date }

    private fun navigate(action: UiAction.Navigation) {
        if (current.form?.saving == true || current.deleting || current.confirmation != null) return
        if (action is UiAction.Navigation.ChangeUnit && action.unit == current.unit) return
        val form = current.form
        if (form != null) {
            if (form.draft.dirty || form.receipt.photo != null || form.receipt.capture != null || form.receipt.preparing) {
                publish(current.copy(confirmation = Confirmation.Discard(action)))
                return
            }
            closeForm(form)
            if (action == UiAction.Navigation.Back) return
        }
        performNavigation(action)
    }

    private fun performNavigation(action: UiAction.Navigation) {
        when (action) {
            UiAction.Navigation.Back -> if (current.destination == Destination.DETAIL) {
                publish(current.copy(destination = Destination.LIST, listFocus = newListFocus(current.selectedId)))
            }
            UiAction.Navigation.Add -> {
                val draft = EntryDraft(
                    UUID.randomUUID().toString(),
                    clock.millis(),
                    LocalDate.now(clock),
                    returnsToDetail = current.destination == Destination.DETAIL,
                )
                openForm(draft)
            }
            UiAction.Navigation.Edit -> current.selected?.let { openForm(EntryDraft.edit(it)) }
            is UiAction.Navigation.Select -> if (current.rows.any { it.id == action.id }) {
                publish(current.copy(destination = Destination.DETAIL, selectedId = action.id, deleteFailed = false))
            }
            is UiAction.Navigation.ChangeUnit -> {
                publish(current.copy(unit = action.unit, range = period(current.anchor, action.unit),
                    destination = Destination.LIST, selectedId = null, listFocus = null,
                    deleteFailed = false, load = LedgerLoad.Loading))
                observeLedger()
            }
            is UiAction.Navigation.ShiftPeriod -> {
                val range = period(current.anchor, current.unit, action.offset)
                publish(current.copy(range = range, anchor = range.start, destination = Destination.LIST,
                    selectedId = null, listFocus = null, deleteFailed = false, load = LedgerLoad.Loading))
                observeLedger()
            }
        }
    }

    private fun openForm(draft: EntryDraft) = publish(current.copy(
        destination = Destination.FORM, form = EntryFormState(draft), listFocus = null, deleteFailed = false
    ))

    private fun closeForm(form: EntryFormState) {
        val destination = if (form.draft.returnsToDetail && current.selectedId != null) {
            Destination.DETAIL
        } else Destination.LIST
        readJob?.cancel()
        publish(current.copy(form = null, destination = destination, confirmation = null,
            listFocus = if (destination == Destination.LIST) newListFocus(current.selectedId) else null))
        discard(form.receipt.photo, form.receipt.capture?.uri)
    }

    private fun confirm() {
        when (val confirmation = current.confirmation) {
            is Confirmation.Discard -> current.form?.let {
                closeForm(it)
                if (confirmation.next != UiAction.Navigation.Back) performNavigation(confirmation.next)
            }
            is Confirmation.Delete -> delete(confirmation.entry)
            null -> Unit
        }
    }

    private fun save(form: EntryFormState) {
        val validation = form.draft.evaluate()
        val entry = validation.entry
        if (entry == null) {
            val showingErrors = form.copy(showErrors = true)
            val first = validation.errors.keys.firstOrNull()
            setForm(if (first == null) showingErrors else showingErrors.withFocus(first))
            return
        }
        setForm(form.copy(saving = true, saveFailed = false))
        viewModelScope.launch {
            try {
                if (form.draft.editing) repository.update(entry) else repository.create(entry)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                setForm(form.copy(saving = false, saveFailed = true))
                return@launch
            }
            publish(current.copy(
                form = null, range = period(entry.date, current.unit), anchor = entry.date, destination = Destination.DETAIL,
                selectedId = entry.id, listFocus = newListFocus(entry.id), load = LedgerLoad.Loading,
            ))
            discard(form.receipt.photo)
            observeLedger()
        }
    }

    private fun delete(entry: FuelEntry) {
        val rows = current.rows
        val index = rows.indexOfFirst { it.id == entry.id }
        val next = if (index >= 0) (rows.getOrNull(index + 1) ?: rows.getOrNull(index - 1))?.id else null
        publish(current.copy(confirmation = null, deleting = true, deleteFailed = false))
        viewModelScope.launch {
            try {
                repository.delete(entry.id)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                publish(current.copy(deleting = false, deleteFailed = true, destination = Destination.DETAIL))
                return@launch
            }
            publish(current.copy(
                deleting = false, destination = Destination.LIST, selectedId = next,
                listFocus = newListFocus(next), load = LedgerLoad.Loading,
            ))
            observeLedger()
        }
    }

    private fun takeReceipt() {
        val form = current.form ?: return
        val receipt = form.receipt
        if (form.saving || receipt.busy || form.draft.editing || (form.draft.dirty && !receipt.inReview)) return
        val draftId = form.draft.id
        setForm(form.copy(receipt = receipt.copy(preparing = true, notice = null)))
        viewModelScope.launch {
            receiptStartup.join()
            val uri = withContext(Dispatchers.IO) { runCatching { receipts.create() }.getOrNull() }
            val latest = current.form
            if (latest == null || latest.draft.id != draftId) {
                discard(uri)
                return@launch
            }
            setForm(latest.copy(receipt = latest.receipt.copy(
                preparing = false,
                capture = uri?.let { CaptureTicket(draftId, it) },
                notice = if (uri == null) CAMERA_UNAVAILABLE else null,
            )))
        }
    }

    private fun cameraResult(ticket: CaptureTicket, success: Boolean, unavailable: Boolean) {
        val form = current.form ?: return
        val capture = form.receipt.capture ?: return
        // The launcher carries the identity it was registered with, even after the draft is gone.
        if (form.draft.id != ticket.draftId || capture.uri != ticket.uri) return
        if (!success) {
            setForm(form.copy(receipt = form.receipt.copy(
                capture = null,
                notice = if (unavailable) CAMERA_UNAVAILABLE else null,
            )))
            discard(ticket.uri)
            return
        }
        val previousPhoto = form.receipt.photo
        setForm(form.copy(receipt = ReceiptReviewState(photo = ticket.uri, stage = ReceiptStage.READING)))
        discard(previousPhoto)
        readReceipt(ticket.draftId, ticket.uri)
    }

    private fun readReceipt(draftId: String, uri: String) {
        if (current.form?.receipt?.photo != uri || current.form?.receipt?.stage != ReceiptStage.READING) return
        readJob?.cancel()
        readJob = viewModelScope.launch {
            val candidates = try {
                receipts.read(uri)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            val exists = isAvailable(uri)
            val form = current.form ?: return@launch
            if (form.draft.id != draftId || form.receipt.photo != uri) return@launch
            when {
                !exists -> manualEntry(form, PHOTO_UNAVAILABLE)
                candidates == null || candidates.isEmpty() ->
                    setForm(form.copy(receipt = form.receipt.copy(stage = ReceiptStage.FAILED, expanded = true)))
                else -> applyReceipt(form, candidates)
            }
        }
    }

    private fun applyReceipt(form: EntryFormState, candidates: ReceiptCandidates) {
        val draft = form.draft.copy(
            date = candidates.date ?: form.draft.date,
            dateNeedsConfirmation = candidates.date == null,
            volume = DraftText(candidates.volumeMl?.let { scaledInput(it, 3) }.orEmpty()),
            price = DraftText(candidates.unitPriceHundredths?.let { scaledInput(it, 2) }.orEmpty()),
            paid = DraftText(candidates.paidWon?.toString().orEmpty()),
            paymentMode = if (candidates.paidWon == null) PaymentMode.AWAITING_AMOUNT else PaymentMode.SPECIFIED,
            dirty = true,
            focusedField = null,
        )
        val review = form.copy(
            draft = draft,
            receipt = form.receipt.copy(stage = ReceiptStage.REVIEW, expanded = candidates.paidWon == null),
            showErrors = false, saveFailed = false, focus = null,
        )
        setForm(if (candidates.paidWon == null) review.withFocus(EntryField.PAID) else review)
    }

    private fun checkPhoto(uri: String) {
        viewModelScope.launch {
            if (!isAvailable(uri)) current.form?.takeIf { it.receipt.photo == uri }?.let {
                if (!it.saving) manualEntry(it, PHOTO_UNAVAILABLE)
            }
        }
    }

    private suspend fun isAvailable(uri: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { receipts.available(uri) }.getOrDefault(false)
    }

    private fun manualEntry(form: EntryFormState, notice: String? = null) {
        val draft = form.draft
        val receipt = ReceiptReviewState(
            capture = form.receipt.capture.takeIf { notice != null },
            preparing = form.receipt.preparing && notice != null,
            notice = notice,
        )
        val manual = form.copy(receipt = receipt, focus = null)
        val field = draft.focusedField ?: if (draft.dateNeedsConfirmation) EntryField.DATE else EntryField.VOLUME
        setForm(manual.withFocus(field))
        discard(form.receipt.photo, form.receipt.capture?.uri.takeIf { notice == null })
    }

    private fun discard(vararg references: String?) {
        if (references.all { it == null }) return
        viewModelScope.launch(Dispatchers.IO) {
            references.filterNotNull().forEach { runCatching { receipts.discard(it) } }
        }
    }

    private fun EntryFormState.withFocus(field: EntryField) =
        copy(draft = draft.copy(focusedField = field), focus = FormFocus(++focusSerial, field))

    private fun newListFocus(id: String?) = ListFocus(++focusSerial, id)

    private fun setForm(form: EntryFormState) = publish(current.copy(form = form))

    private fun publish(next: OilNoteUiState) {
        val previous = current
        if (next == previous) return
        val key = suggestionKey(next.form)
        val keyChanged = key != suggestionKey(previous.form)
        val state = if (keyChanged) next.copy(form = next.form?.copy(suggestions = null)) else next
        if (previous.range != state.range || previous.unit != state.unit) saved.remove<IntArray>(LIST_POSITION)
        if (previous.anchor != state.anchor || previous.unit != state.unit || previous.destination != state.destination ||
            previous.selectedId != state.selectedId || previous.form != state.form
        ) saved[SESSION] = state.saveSession()
        mutable.value = state
        if (keyChanged) observeSuggestions(key)
    }

    private fun ReceiptCandidates.isEmpty() =
        date == null && volumeMl == null && unitPriceHundredths == null && paidWon == null

    companion object {
        private const val CAMERA_UNAVAILABLE = "카메라를 열 수 없습니다. 다시 촬영하거나 직접 입력하세요."
        private const val PHOTO_UNAVAILABLE = "영수증 사진을 열 수 없어 수기 입력으로 돌아왔습니다."

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as OilNoteApplication
                OilNoteViewModel(app, createSavedStateHandle(), app.repository, ReceiptAccess.from(app))
            }
        }
    }
}
