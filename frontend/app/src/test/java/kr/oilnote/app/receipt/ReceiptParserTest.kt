package kr.oilnote.app.receipt

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptParserTest {
    @Test
    fun readsThePrototypeReceiptWithoutReplacingThePrintedPayment() {
        val lines = listOf(
            line("예시 영수증", 0),
            line("2026.09.01　60.000L × 1,819원/L", 32),
            line("승인금액　109,100원", 64),
        )

        assertEquals(
            ReceiptCandidates(LocalDate.of(2026, 9, 1), 60_000L, 181_900L, 109_100L),
            ReceiptParser.parse(lines),
        )
    }

    @Test
    fun joinsLabelsAndValuesFromSeparateOcrBlocksOnTheSameRow() {
        val lines = listOf(
            line("109,100 원", 146, 242),
            line("수 량 (Ｌ)", 70),
            line("거래일시", 30),
            line("１, ８１９. ２５ 원 / ℓ", 109, 242),
            line("승 인 금 액", 150),
            line("2024년 2월 29일 13:53:27", 33, 242),
            line("３２.４７５", 72, 242),
            line("단가", 110),
        )

        assertEquals(
            ReceiptCandidates(LocalDate.of(2024, 2, 29), 32_475L, 181_925L, 109_100L),
            ReceiptParser.parse(lines),
        )
    }

    @Test
    fun alignsHeaderAndValueColumnsUsingElements() {
        val header = ReceiptLine(
            text = "품명 단가 수량 금액",
            bounds = ReceiptBounds(12, 20, 462, 40),
            elements = listOf(
                element("품명", 20, 12),
                element("단가", 20, 160),
                element("수량", 20, 285),
                element("금액", 20, 422),
            ),
        )
        val values = ReceiptLine(
            text = "휘발유 1,820 32.475 59,105",
            bounds = ReceiptBounds(12, 47, 488, 67),
            elements = listOf(
                element("휘발유", 47, 12, 54),
                element("1,820", 47, 154, 60),
                element("32.475", 47, 280, 74),
                element("59,105", 47, 418, 70),
            ),
        )

        assertEquals(
            ReceiptCandidates(volumeMl = 32_475L, unitPriceHundredths = 182_000L, paidWon = 59_105L),
            ReceiptParser.parse(listOf(values, header)),
        )
    }

    @Test
    fun readsAStackedApprovalAmountOnlyWhenItIsNearbyAndAligned() {
        val label = line("승인금액", 40, 12, 82)
        val expected = ReceiptCandidates(paidWon = 109_100L)

        assertEquals(expected, ReceiptParser.parse(listOf(line("109,100 원", 67), label)))
        assertEquals(
            ReceiptCandidates(),
            ReceiptParser.parse(listOf(label, line("109,100 원", 67, 252))),
        )
        assertEquals(
            ReceiptCandidates(),
            ReceiptParser.parse(listOf(label, line("109,100 원", 200))),
        )
    }

    @Test
    fun ignoresUnrelatedAmountsWithoutInferringMissingFields() {
        val lines = listOf(
            line("거래일자: 2026/9/1", 0),
            line("주유량 60 리터", 28),
            line("카드번호 1234-5678-9012-3456 승인번호 12345678", 56),
            line("할인 전 결제 금액 109,140원", 84),
            line("공급가액 99,181원 부가세 9,919원", 112),
            line("적립금액 800원 소계 109,140원 합계 109,100원", 140),
            line("취소 승인금액 109,100원", 168),
        )

        assertEquals(
            ReceiptCandidates(date = LocalDate.of(2026, 9, 1), volumeMl = 60_000L),
            ReceiptParser.parse(lines),
        )
    }

    @Test
    fun leavesConflictingApprovalAndPaymentAmountsBlank() {
        val lines = listOf(
            line("2026-09-01 60.000 L 1,819 원/L", 0),
            line("승인금액 109,100원", 30),
            line("카드번호 1234-5678 결제금액 105,000원", 60),
        )

        assertEquals(
            ReceiptCandidates(LocalDate.of(2026, 9, 1), 60_000L, 181_900L),
            ReceiptParser.parse(lines),
        )
    }

    @Test
    fun leavesEqualSplitTenderAmountsBlankAndKeepsTheFuelFields() {
        val fields = listOf(
            line("거래일시 2026-09-01", 0),
            line("수량 55.000 L", 28),
            line("단가 1,818.18 원/L", 56),
            line("카드 결제금액 50,000원", 84),
            line("합계 100,000원", 140),
        )
        for (otherTender in listOf("현금 결제금액", "상품권 결제금액", "포인트 결제금액")) {
            assertEquals(
                otherTender,
                ReceiptCandidates(LocalDate.of(2026, 9, 1), 55_000L, 181_818L),
                ReceiptParser.parse(fields + line("$otherTender 50,000원", 112)),
            )
        }
    }

    @Test
    fun keepsIdenticalApprovalAndPaymentAmountsForOneTender() {
        val lines = listOf(
            line("카드 승인금액 100,000원", 0),
            line("카드 결제금액 100,000원", 28),
            line("결제금액 100,000원", 56),
            line("합계 100,000원", 84),
            line("포인트 결제금액 0원", 112),
        )

        assertEquals(ReceiptCandidates(paidWon = 100_000L), ReceiptParser.parse(lines))
    }

    @Test
    fun keepsZeroAndRepeatedIdenticalPaymentAmounts() {
        val lines = listOf(
            line("카드 승인 금액: 0원", 0),
            line("최종 결제액 ₩0 (일시불)", 28),
            line("합계 109,100원", 56),
        )

        assertEquals(ReceiptCandidates(paidWon = 0L), ReceiptParser.parse(lines))
    }

    @Test
    fun doesNotPickAmongSeveralNumbersAfterOnePaymentLabel() {
        val lines = listOf(
            line("승인금액 109,100원 105,000원", 0),
            line("결제금액 109,100원", 29),
            line("부가세 9,919원", 58),
        )

        assertEquals(ReceiptCandidates(), ReceiptParser.parse(lines))
    }

    @Test
    fun rejectsUnitPricesTakenFromALabelledDiscountOrPayment() {
        val quantity = line("수량 60 L", 0)
        for (misleading in listOf("할인 단가 20 원/L", "승인금액 1,819 원/L")) {
            assertEquals(
                misleading,
                ReceiptCandidates(volumeMl = 60_000L),
                ReceiptParser.parse(listOf(quantity, line(misleading, 28))),
            )
        }
    }

    @Test
    fun validatesCalendarDatesAndPrefersExplicitTransactionDates() {
        val lines = listOf(
            line("재출력일시 2026-09-03", 0),
            line("거래일시 2026-9-1 14:30", 30),
            line("2026.09.02", 60),
        )

        assertEquals(
            ReceiptCandidates(date = LocalDate.of(2026, 9, 1)),
            ReceiptParser.parse(lines),
        )
        assertEquals(
            ReceiptCandidates(),
            ReceiptParser.parse(listOf(line("거래일시 2026.2.29", 0), line("08/24", 30))),
        )
        assertEquals(
            ReceiptCandidates(),
            ReceiptParser.parse(listOf(line("거래일시 2026-09-01", 0), line("승인일 2026-09-03", 30))),
        )
    }

    @Test
    fun appliesDomainPrecisionGroupingAndRangeToOcrNumbers() {
        val lines = listOf(
            line("0 L", 0),
            line("− 60 L", 29),
            line("60.0001 L", 58),
            line("60 LPG", 87),
            line("1, 81 원/L", 116),
            line("1,819.123 원/L", 145),
            line("결제금액 109,10원", 174),
            line("승인금액 9223372036854775808원", 203),
        )

        assertEquals(ReceiptCandidates(), ReceiptParser.parse(lines))
    }

    @Test
    fun leavesMissingUnitPriceBlankEvenWithAPaymentAndKnownVolume() {
        val lines = listOf(ReceiptLine("60L"), ReceiptLine("결제금액 109,100원"))

        assertEquals(
            ReceiptCandidates(volumeMl = 60_000L, paidWon = 109_100L),
            ReceiptParser.parse(lines),
        )
    }

    private fun line(text: String, top: Int, left: Int = 12, width: Int = 210) =
        ReceiptLine(text, ReceiptBounds(left, top, left + width, top + 20))

    private fun element(text: String, top: Int, left: Int, width: Int = 40) =
        ReceiptElement(text, ReceiptBounds(left, top, left + width, top + 20))
}
