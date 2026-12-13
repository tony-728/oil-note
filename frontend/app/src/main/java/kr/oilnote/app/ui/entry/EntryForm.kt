package kr.oilnote.app.ui.entry

import android.app.DatePickerDialog
import android.content.DialogInterface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kr.oilnote.app.ui.EntryFormState
import kr.oilnote.app.ui.PrimaryAction
import kr.oilnote.app.ui.UiAction
import kr.oilnote.app.ui.dayLabel
import kr.oilnote.app.ui.differenceLabel
import kr.oilnote.app.ui.liters
import kr.oilnote.app.ui.price
import kr.oilnote.app.ui.receipt.ReceiptPhoto
import kr.oilnote.app.ui.receipt.ReceiptReview
import kr.oilnote.app.ui.receipt.ReceiptStage
import kr.oilnote.app.ui.won

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryForm(state: EntryFormState, onAction: (UiAction) -> Unit, wide: Boolean = false) {
    val draft = state.draft
    val evaluation = remember(draft) { draft.evaluate() }
    val errors = if (state.showErrors) evaluation.errors else emptyMap()
    val requesters = remember { EntryField.entries.associateWith { FocusRequester() } }
    val keyboard = LocalSoftwareKeyboardController.current
    val canTypePayment = draft.paymentMode != PaymentMode.LINKED
    val afterPrice = if (canTypePayment) EntryField.PAID else EntryField.SAVE

    LaunchedEffect(draft.id, state.focus?.serial, state.inputEnabled) {
        if (state.inputEnabled) draft.focusedField?.let {
            withFrameNanos { }
            requesters.getValue(it).requestFocus()
        }
    }

    val focusModifier: (EntryField) -> Modifier = { field ->
        Modifier.focusRequester(requesters.getValue(field)).onFocusChanged {
            if (it.isFocused) onAction(UiAction.GotFocus(field))
        }
    }
    val goTo: (EntryField) -> Unit = {
        if (it == EntryField.SAVE) keyboard?.hide()
        onAction(UiAction.Focus(it))
    }
    Column(
        Modifier.fillMaxSize().testTag("entry-form").verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = if (wide) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (draft.editing) "주유 기록 수정" else "주유 기록 추가",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (!draft.editing) {
                    ReceiptReview(state.receipt, onAction, enabled = !state.writeInProgress && !state.saveCheckFailed)
                }
                DateField(draft, state.inputEnabled, errors[EntryField.DATE], focusModifier(EntryField.DATE)) {
                    onAction(UiAction.SetDate(it))
                }
                val volumeField: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier) {
                        NumericField(
                            field = EntryField.VOLUME, value = draft.volume, label = "주유량", unit = "L",
                            error = errors[EntryField.VOLUME], enabled = state.inputEnabled,
                            hint = receiptHint(state, draft.volume, draft.volumeSource),
                            modifier = focusModifier(EntryField.VOLUME).focusProperties {
                                next = requesters.getValue(EntryField.PRICE)
                            },
                            onAdvance = { goTo(EntryField.PRICE) }, onAction = onAction,
                        )
                        if (draft.volumeSource == ReceiptFieldSource.PREVIOUS_OCR) {
                            ConfirmField("이 주유량 확인", EntryField.VOLUME, state.inputEnabled, onAction)
                        }
                        state.suggestions?.volumesMl?.takeIf { it.isNotEmpty() }?.let {
                            Suggestions("자주 넣은 양", it, ::liters, state.inputEnabled) { value ->
                                onAction(UiAction.UseSuggestion(EntryField.VOLUME, value))
                            }
                        }
                    }
                }
                val priceField: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier) {
                        NumericField(
                            field = EntryField.PRICE, value = draft.price, label = "리터당 단가", unit = "원/L",
                            error = errors[EntryField.PRICE], enabled = state.inputEnabled,
                            hint = receiptHint(state, draft.price, draft.priceSource),
                            modifier = focusModifier(EntryField.PRICE).focusProperties {
                                next = requesters.getValue(afterPrice)
                                previous = requesters.getValue(EntryField.VOLUME)
                            },
                            onAdvance = { goTo(afterPrice) }, onAction = onAction,
                        )
                        if (draft.priceSource == ReceiptFieldSource.PREVIOUS_OCR) {
                            ConfirmField("이 단가 확인", EntryField.PRICE, state.inputEnabled, onAction)
                        }
                        state.suggestions?.unitPriceHundredths?.let {
                            Suggestions("최근 단가", listOf(it), ::price, state.inputEnabled) { value ->
                                onAction(UiAction.UseSuggestion(EntryField.PRICE, value))
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val sideBySide = maxWidth >= 320.dp && LocalDensity.current.fontScale <= 1.15f &&
                        state.suggestions?.unitPriceHundredths == null
                    val fieldWidth = if (sideBySide) Modifier.width((maxWidth - 12.dp) / 2)
                        else Modifier.fillMaxWidth()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        volumeField(fieldWidth)
                        priceField(fieldWidth)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("계산 금액", Modifier.weight(1f))
                    Text(evaluation.calculated?.let { won(it) } ?: "—", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                }
                PaymentSection(
                    state, evaluation, errors[EntryField.PAID], wide,
                    focusModifier(EntryField.PAID).focusProperties {
                        next = requesters.getValue(EntryField.SAVE)
                        previous = requesters.getValue(EntryField.PRICE)
                    },
                    { goTo(EntryField.SAVE) },
                    onAction,
                )
                if (state.saveFailed) {
                    Text("저장하지 못했습니다. 입력한 내용은 남아 있습니다. 다시 저장하세요.", color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (state.saveCheckFailed) {
                    Text("저장 결과를 확인하지 못했습니다. 다시 확인하세요.", color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                val verb = when {
                    state.checkingSave -> "저장 확인 중"
                    state.saveCheckFailed -> "다시 확인"
                    state.saving -> "저장 중"
                    state.saveFailed -> "다시 저장"
                    state.receipt.stage == ReceiptStage.REVIEW -> "확인하고 저장"
                    else -> "저장"
                }
                val showAmount = !state.writeInProgress && !state.saveCheckFailed
                val saveLabel = if (evaluation.calculated != null && evaluation.actual != null && showAmount) {
                    won(evaluation.actual) + " " + verb
                } else verb
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onAction(UiAction.Navigation.Back) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = !state.writeInProgress,
                    ) { Text("취소") }
                    PrimaryAction(
                        saveLabel,
                        { onAction(UiAction.Save) },
                        focusModifier(EntryField.SAVE).focusProperties {
                            canFocus = state.inputEnabled || state.saveCheckFailed
                            previous = requesters.getValue(if (canTypePayment) EntryField.PAID else EntryField.PRICE)
                        }
                            .weight(1f).testTag("save-entry"),
                        state.inputEnabled || state.saveCheckFailed,
                    )
                }
            }
        }
    }
}
private fun receiptHint(state: EntryFormState, text: DraftText, source: ReceiptFieldSource): String? = when {
    source == ReceiptFieldSource.PREVIOUS_OCR -> PREVIOUS_RECEIPT_VALUE
    state.receipt.stage == ReceiptStage.REVIEW && text.text.isBlank() -> "직접 입력"
    else -> null
}

@Composable
private fun ConfirmField(label: String, field: EntryField, enabled: Boolean, onAction: (UiAction) -> Unit) {
    TextButton(
        onClick = { onAction(UiAction.ConfirmReceiptField(field)) },
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
    ) { Text(label) }
}

@Composable
private fun DateField(
    draft: EntryDraft,
    enabled: Boolean,
    error: String?,
    modifier: Modifier,
    onDate: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val update by rememberUpdatedState(onDate)
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    if (pickerOpen && enabled) {
        DisposableEffect(context) {
            val dialog = DatePickerDialog(
                context,
                { _, year, month, day -> update(LocalDate.of(year, month + 1, day)) },
                draft.date.year, draft.date.monthValue - 1, draft.date.dayOfMonth,
            )
            dialog.setOnDismissListener { pickerOpen = false }
            dialog.show()
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).text = "확인"
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text = "취소"
            onDispose {
                dialog.setOnDismissListener(null)
                dialog.dismiss()
            }
        }
    }
    Column {
        Text("주유일", style = MaterialTheme.typography.labelLarge)
        OutlinedButton(
            onClick = {
                keyboard?.hide()
                pickerOpen = true
            },
            enabled = enabled,
            modifier = modifier.focusProperties { canFocus = enabled }
                .fillMaxWidth().heightIn(min = 48.dp).testTag("fuel-date"),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(dayLabel(draft.date, year = true) + if (draft.dateNeedsConfirmation) " · 날짜 확인" else "")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

@Composable
private fun NumericField(
    field: EntryField,
    value: DraftText,
    label: String,
    unit: String,
    error: String?,
    enabled: Boolean,
    modifier: Modifier,
    onAdvance: () -> Unit,
    onAction: (UiAction) -> Unit,
    hint: String? = null,
) {
    val selection = TextRange(value.start, value.end)
    var imeValue by remember { mutableStateOf<TextFieldValue?>(null) }
    val editValue = imeValue?.takeIf { it.text == value.text && it.selection == selection }
        ?: TextFieldValue(value.text, selection)
    val help = error ?: hint
    OutlinedTextField(
        value = editValue,
        onValueChange = {
            imeValue = it
            onAction(UiAction.ChangeText(field, DraftText(it.text, it.selection.start, it.selection.end)))
        },
        modifier = modifier.fillMaxWidth().testTag("field-" + field.name)
            .semantics { contentDescription = "$label, $unit" },
        label = { Text(label) },
        suffix = { Text(unit) },
        supportingText = help?.let { message ->
            { Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        },
        enabled = enabled,
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (field == EntryField.PAID) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = if (field == EntryField.PAID) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onAdvance() }, onDone = { onAdvance() }),
        shape = RoundedCornerShape(8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(label: String, values: List<Long>, format: (Long) -> String, enabled: Boolean, use: (Long) -> Unit) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEach { value ->
                OutlinedButton(
                    onClick = { use(value) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = enabled,
                    shape = RoundedCornerShape(8.dp),
                ) { Text(format(value)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentSection(
    state: EntryFormState,
    evaluation: EntryEvaluation,
    error: String?,
    wide: Boolean,
    paidModifier: Modifier,
    advance: () -> Unit,
    onAction: (UiAction) -> Unit,
) {
    val mode = state.draft.paymentMode
    val specified = mode != PaymentMode.LINKED
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (specified) colors.tertiaryContainer else colors.primaryContainer,
        contentColor = if (specified) colors.onTertiaryContainer else colors.onPrimaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("실제 결제액", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (mode != PaymentMode.SPECIFIED) {
                    TextButton(
                        onClick = { onAction(UiAction.SpecifyPayment) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = state.inputEnabled,
                    ) {
                        Text(if (specified) "영수증 금액 입력" else "결제액 수정")
                    }
                }
                if (specified) {
                    TextButton(
                        onClick = { onAction(UiAction.LinkPayment) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = state.inputEnabled,
                    ) { Text("계산 금액 사용") }
                }
            }
            if (!wide) state.receipt.photo?.let { uri ->
                TextButton(
                    onClick = { onAction(UiAction.TogglePhoto) },
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        stateDescription = if (state.receipt.expanded) "펼쳐짐" else "접힘"
                    },
                ) { Text("영수증 보기") }
                if (state.receipt.expanded) ReceiptPhoto(uri, onAction)
            }
            if (specified) {
                NumericField(
                    EntryField.PAID, state.draft.paid, "실제 결제액", "원", error, state.inputEnabled,
                    paidModifier, advance, onAction,
                    if (mode == PaymentMode.AWAITING_AMOUNT) "결제액을 읽지 못했습니다." else null,
                )
            } else {
                Text(evaluation.actual?.let { won(it) } ?: "—",
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
            val actual = evaluation.actual
            val calculated = evaluation.calculated
            if (specified && actual != null && calculated != null) {
                val difference = actual - calculated
                Text(differenceLabel(difference) + " · 직접 지정",
                    modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
            } else if (!specified) {
                Text("계산 연동", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
