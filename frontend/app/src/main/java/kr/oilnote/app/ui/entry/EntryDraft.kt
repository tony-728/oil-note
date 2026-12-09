package kr.oilnote.app.ui.entry

import java.math.BigDecimal
import java.time.LocalDate
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.NumberInput
import kr.oilnote.app.domain.calculatedWon
import kr.oilnote.app.domain.parsePaidWon
import kr.oilnote.app.domain.parseUnitPriceHundredths
import kr.oilnote.app.domain.parseVolumeMl

internal enum class EntryField { DATE, VOLUME, PRICE, PAID, SAVE }
internal enum class PaymentMode { LINKED, SPECIFIED, AWAITING_AMOUNT }

internal data class DraftText(
    val text: String = "",
    val start: Int = text.length,
    val end: Int = start,
)

internal data class EntryDraft(
    val id: String,
    val createdAt: Long,
    val date: LocalDate,
    val editing: Boolean = false,
    val returnsToDetail: Boolean = false,
    val volume: DraftText = DraftText(),
    val price: DraftText = DraftText(),
    val paid: DraftText = DraftText(),
    val paymentMode: PaymentMode = PaymentMode.LINKED,
    val dateNeedsConfirmation: Boolean = false,
    val dateChosenByUser: Boolean = false,
    val paymentChosenByUser: Boolean = false,
    val dirty: Boolean = false,
    val focusedField: EntryField? = null,
) {
    fun withText(field: EntryField, value: DraftText): EntryDraft = when (field) {
        EntryField.VOLUME -> copy(volume = value, dirty = dirty || value.text != volume.text)
        EntryField.PRICE -> copy(price = value, dirty = dirty || value.text != price.text)
        EntryField.PAID -> if (paymentMode == PaymentMode.LINKED) this else copy(
            paid = value,
            paymentMode = if (value.text.isNotBlank()) PaymentMode.SPECIFIED else paymentMode,
            paymentChosenByUser = paymentChosenByUser || value.text != paid.text,
            dirty = dirty || value.text != paid.text,
        )
        else -> this
    }

    fun specifyPayment(text: String) = copy(
        paymentMode = PaymentMode.SPECIFIED,
        paid = DraftText(text, 0, text.length),
        paymentChosenByUser = true,
        dirty = true,
    )

    fun linkPayment() = copy(
        paymentMode = PaymentMode.LINKED, paid = DraftText(), paymentChosenByUser = true, dirty = true,
    )

    fun evaluate(): EntryEvaluation {
        val errors = linkedMapOf<EntryField, String>()
        if (dateNeedsConfirmation) errors[EntryField.DATE] = "주유일을 확인하세요."
        val ml = parseVolumeMl(volume.text).valueOrNull()
        val cents = parseUnitPriceHundredths(price.text).valueOrNull()
        if (ml == null) {
            errors[EntryField.VOLUME] = if (volume.text.isBlank()) "주유량을 입력하세요."
            else "0보다 큰 숫자를 소수 셋째 자리까지 입력하세요. 형식과 범위를 확인하세요."
        }
        if (cents == null) {
            errors[EntryField.PRICE] = if (price.text.isBlank()) "리터당 단가를 입력하세요."
            else "0보다 큰 숫자를 소수 둘째 자리까지 입력하세요. 형식과 범위를 확인하세요."
        }
        val calculated = if (ml != null && cents != null) {
            try {
                calculatedWon(ml, cents)
            } catch (_: ArithmeticException) {
                errors[EntryField.PRICE] = "계산 금액이 너무 큽니다. 주유량과 단가를 확인하세요."
                null
            }
        } else null
        val override = if (paymentMode == PaymentMode.SPECIFIED) {
            parsePaidWon(paid.text).valueOrNull().also {
                if (it == null) errors[EntryField.PAID] =
                    "0원 이상의 정수를 입력하세요. 숫자와 천 단위 쉼표를 확인하세요."
            }
        } else null
        if (paymentMode == PaymentMode.AWAITING_AMOUNT) {
            errors[EntryField.PAID] = "영수증 금액을 입력하거나 계산 금액 사용을 선택하세요."
        }
        val actual = if (paymentMode == PaymentMode.LINKED) calculated else override
        val entry = if (errors.isEmpty() && ml != null && cents != null && calculated != null) {
            FuelEntry(id, date, ml, cents, override, createdAt)
        } else null
        return EntryEvaluation(calculated, actual, entry, errors)
    }

    companion object {
        fun edit(entry: FuelEntry) = EntryDraft(
            id = entry.id,
            createdAt = entry.createdAt,
            date = entry.date,
            editing = true,
            returnsToDetail = true,
            volume = DraftText(scaledInput(entry.volumeMl, 3)),
            price = DraftText(scaledInput(entry.unitPriceHundredths, 2)),
            paid = DraftText(entry.paidOverrideWon?.toString().orEmpty()),
            paymentMode = if (entry.paidOverrideWon == null) PaymentMode.LINKED else PaymentMode.SPECIFIED,
        )
    }
}

internal data class EntryEvaluation(
    val calculated: Long?,
    val actual: Long?,
    val entry: FuelEntry?,
    val errors: Map<EntryField, String>,
)

internal fun scaledInput(value: Long, decimals: Int): String =
    BigDecimal.valueOf(value, decimals).stripTrailingZeros().toPlainString()

private fun NumberInput.valueOrNull(): Long? = (this as? NumberInput.Valid)?.value
