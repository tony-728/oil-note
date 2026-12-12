package kr.oilnote.app.receipt

import java.time.DateTimeException
import java.time.LocalDate
import kr.oilnote.app.domain.NumberInput
import kr.oilnote.app.domain.parsePaidWon
import kr.oilnote.app.domain.parseUnitPriceHundredths
import kr.oilnote.app.domain.parseVolumeMl

data class ReceiptCandidates(
    val date: LocalDate? = null,
    val volumeMl: Long? = null,
    val unitPriceHundredths: Long? = null,
    val paidWon: Long? = null,
)

internal object ReceiptParser {
    fun parse(lines: List<ReceiptLine>): ReceiptCandidates {
        val rows = receiptRows(lines)
        val transactionDates = mutableSetOf<LocalDate>()
        val unlabelledDates = mutableSetOf<LocalDate>()
        val volumes = mutableSetOf<Long>()
        val prices = mutableSetOf<Long>()
        val payments = mutableSetOf<Long>()
        val paymentTenders = mutableSetOf<String>()
        var hasTransactionDateLabel = false
        var hasAmbiguousPayment = false

        for ((index, row) in rows.withIndex()) {
            val labels = labelPattern.findAll(row.text).toList()
            val prefix = row.text.substring(0, labels.firstOrNull()?.range?.first ?: row.text.length)
            unlabelledDates.addAll(datesIn(prefix))
            addValuesWithUnits(prefix, volumes, prices)

            for ((labelIndex, label) in labels.withIndex()) {
                val name = label.value.withoutSpaces()
                val field = labelsByName.getValue(name)
                val tender = paidTenderByLabel[name] ?: ignoredTenderByLabel[name]
                if (field == Field.IGNORED && tender == null) continue
                val end = labels.getOrNull(labelIndex + 1)?.range?.first ?: row.text.length
                val suffix = row.text.substring(label.range.last + 1, end).trimDecorations()
                val inline = field.removeHeadingUnit(suffix)
                val value = if (inline.isEmpty()) {
                    alignedValue(row, label.range, rows.getOrNull(index + 1))
                } else {
                    inline
                }

                val amount = if (field == Field.PAID || tender != null) value?.let(Field.PAID::numberIn) else null
                if (tender != null && amount != 0L) paymentTenders.add(tender)
                if (field == Field.DATE) hasTransactionDateLabel = true
                if (value == null) continue
                when (field) {
                    Field.DATE -> transactionDates.addAll(datesIn(value))
                    Field.VOLUME, Field.PRICE -> {
                        val values = if (field == Field.VOLUME) volumes else prices
                        field.numberIn(value)?.let(values::add)
                        addValuesWithUnits(value, volumes, prices)
                    }
                    Field.PAID -> {
                        if (amount != null) {
                            payments.add(amount)
                        } else if (hasCompetingAmounts(value)) {
                            hasAmbiguousPayment = true
                        }
                    }
                    Field.IGNORED -> Unit
                }
            }
        }

        val fuel = fuelAmounts(rows)
        volumes.addAll(fuel.map { it.volume })
        prices.addAll(fuel.map { it.price })
        // A lost decimal point can turn a normal fill into tens of thousands of liters.
        val volume = volumes.singleOrNull()?.takeIf { it < 10_000_000L }
        val price = prices.singleOrNull()
        val paid = when {
            hasAmbiguousPayment || paymentTenders.size > 1 -> null
            payments.isNotEmpty() -> payments.singleOrNull()
            volume == null || price == null || fuel.size > 1 -> null
            else -> verifiedTotal(rows, volume, price, fuel.singleOrNull()?.total)
        }
        return ReceiptCandidates(
            date = (if (hasTransactionDateLabel) transactionDates else unlabelledDates).singleOrNull(),
            volumeMl = volume,
            unitPriceHundredths = price,
            paidWon = paid,
        )
    }

    private fun alignedValue(row: ReceiptRow, label: IntRange, next: ReceiptRow?): String? {
        if (next == null || labelPattern.containsMatchIn(next.text)) return null
        val bounds = row.boundsOf(label) ?: return null
        return next.valueBelow(bounds)?.trimDecorations()
    }

    private fun addValuesWithUnits(text: String, volumes: MutableSet<Long>, prices: MutableSet<Long>) {
        for (match in volumeWithUnit.findAll(text)) {
            parseVolumeMl(match.groupValues[1].withoutSpaces()).valueOrNull()?.let(volumes::add)
        }
        for (match in priceWithUnit.findAll(text)) {
            val number = match.groups[1]?.value ?: match.groupValues[2]
            parseUnitPriceHundredths(number.withoutSpaces()).valueOrNull()?.let(prices::add)
        }
    }

    private fun hasCompetingAmounts(text: String): Boolean =
        numberToken.findAll(text)
            .mapNotNull { parsePaidWon(it.value.withoutSpaces()).valueOrNull() }
            .distinct()
            .take(2)
            .count() > 1

    private fun datesIn(text: String): Sequence<LocalDate> =
        dateWithSeparators.findAll(text).mapNotNull { match ->
            receiptDate(match.groupValues[1], match.groupValues[3], match.groupValues[4])
        } + dateWithKoreanUnits.findAll(text).mapNotNull { match ->
            receiptDate(match.groupValues[1], match.groupValues[2], match.groupValues[3])
        }

    private fun receiptDate(year: String, month: String, day: String): LocalDate? {
        if (year == "0000") return null
        return try {
            LocalDate.of(year.toInt(), month.toInt(), day.toInt())
        } catch (_: DateTimeException) {
            null
        }
    }
}

private const val NUMBER = """[+-]?\s*[0-9]+(?:\s*[.,]\s*[0-9]*)*"""
private const val NUMBER_START = """(?<![\d.,+-])"""
private const val LITER = """(?:(?i:l)|리터)"""
private const val UNIT_END = """(?![\p{L}\d])"""

private val numberToken = Regex("""$NUMBER_START$NUMBER""")
private val volumeWithUnit = Regex("""$NUMBER_START($NUMBER)\s*$LITER$UNIT_END""")
private val priceWithUnit = Regex("""$NUMBER_START(?:₩\s*($NUMBER)\s*(?:원\s*)?|($NUMBER)\s*원\s*)/\s*$LITER$UNIT_END""")
private val dateWithSeparators = Regex(
    """$NUMBER_START([0-9]{4})\s*([./-])\s*([0-9]{1,2})\s*\2\s*([0-9]{1,2})(?![0-9]|[./-]\s*[0-9])""",
)
private val dateWithKoreanUnits = Regex("""$NUMBER_START([0-9]{4})\s*년\s*([0-9]{1,2})\s*월\s*([0-9]{1,2})\s*일""")

private enum class Field(
    val headingUnit: Regex? = null,
    val numberPattern: Regex? = null,
    val parseNumber: ((String) -> NumberInput)? = null,
) {
    DATE,
    VOLUME(
        Regex("""^\(\s*$LITER\s*\)"""),
        Regex("""($NUMBER)(?:\s*$LITER)?"""),
        ::parseVolumeMl,
    ),
    PRICE(
        Regex("""^\(\s*원(?:\s*/\s*$LITER)?\s*\)"""),
        Regex("""(?:₩\s*)?($NUMBER)(?:\s*원)?(?:\s*/\s*$LITER)?"""),
        ::parseUnitPriceHundredths,
    ),
    PAID(
        Regex("""^\(\s*원\s*\)"""),
        Regex("""(?:₩\s*)?($NUMBER)(?:\s*원)?(?:\s*(?:일시불|\(일시불\)))?"""),
        ::parsePaidWon,
    ),
    IGNORED;

    fun removeHeadingUnit(text: String): String =
        (headingUnit?.replaceFirst(text, "") ?: text).trimDecorations()

    fun numberIn(text: String): Long? {
        val number = numberPattern?.matchEntire(text)?.groupValues?.get(1) ?: return null
        return parseNumber?.invoke(number.withoutSpaces())?.valueOrNull()
    }
}

private val paidTenderByLabel = mapOf(
    "카드승인금액" to "카드",
    "카드결제금액" to "카드",
    "현금결제금액" to "현금",
    "현금결제액" to "현금",
)

private val ignoredTenderByLabel = mapOf(
    "상품권결제금액" to "상품권",
    "포인트결제금액" to "포인트",
    "적립결제금액" to "포인트",
)

private val labelsByName = mapOf(
    Field.DATE to listOf(
        "거래일시", "거래일자", "거래일", "주유일시", "주유일자", "주유일",
        "승인일시", "승인일자", "승인일", "결제일시", "결제일자", "결제일",
        "판매일시", "판매일자", "판매일",
    ),
    Field.VOLUME to listOf("주유수량", "주유량", "수량", "판매량"),
    Field.PRICE to listOf("리터당단가", "리터당가격", "주유단가", "판매단가", "단가"),
    Field.PAID to listOf(
        "최종결제금액", "최종결제액", "실결제금액", "실결제액", "총결제금액", "총결제액",
        "승인금액", "승인액", "결제금액", "결제액",
    ) + paidTenderByLabel.keys,
    Field.IGNORED to listOf(
        "취소승인금액", "승인취소금액", "취소결제금액", "환불금액",
        "할인전결제금액", "할인전결제액", "할인전금액", "할인금액", "할인액",
        "할인단가", "할인전단가", "리터당할인금액", "리터당할인액",
        "적립금액", "적립액", "포인트",
        "카드번호", "승인번호", "거래번호", "사업자등록번호", "결제수단",
        "공급가액", "과세금액", "면세금액", "부가가치세", "부가세",
        "합계금액", "합계", "소계", "총금액", "금액",
        "유효기간", "재출력일시", "출력일시", "출력일자", "출력일",
        "인쇄일시", "인쇄일자", "인쇄일", "발행일시", "발행일자", "발행일",
    ) + ignoredTenderByLabel.keys,
).flatMap { (field, names) -> names.map { name -> name to field } }.toMap()

private val labelPattern = Regex(
    labelsByName.keys.sortedByDescending(String::length)
        .joinToString("|", prefix = """(?<!\p{L})(?:""", postfix = """)(?!\p{L})""") { name ->
            name.toList().joinToString("""\s*""")
        },
)

private fun NumberInput.valueOrNull(): Long? = (this as? NumberInput.Valid)?.value
private fun String.trimDecorations(): String = trim { it.isWhitespace() || it in ":=|·" }
private fun String.withoutSpaces(): String = replace(" ", "")
