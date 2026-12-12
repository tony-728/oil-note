package kr.oilnote.app.receipt

import org.junit.Assert.assertEquals
import org.junit.Test

class FuelAmountsTest {
    private fun parse(vararg rows: String) = ReceiptParser.parse(rows.map { ReceiptLine(it) })

    @Test fun tiltedTableKeepsThePrintedAmountInsteadOfRoundingUp() {
        assertEquals(
            ReceiptCandidates(null, 33580, 148900, 50000),
            parse("제품명 수량 단가", "금액", "경유 33.580 1489", "50,000", "공급가 45,455"),
        )
    }

    @Test fun skipsProductAndPumpIdentifiersInEitherColumnOrder() {
        assertEquals(
            ReceiptCandidates(null, 45272, 198800, 90000),
            parse("상품명 단가 수량 금액", "주유기 #04/04 휘발유", "1003 1,988 45.272 90,000"),
        )
        assertEquals(
            ReceiptCandidates(null, 13601, 166900, 22700),
            parse("수량 단가 금액", "19 Diesel", "13.601 1,669 22,700"),
        )
    }

    @Test fun rejectsMismatchedOrMultipleFuelRows() {
        assertEquals(ReceiptCandidates(), parse("수량 단가 금액", "경유 23.168 1295 30,000"))
        assertEquals(
            ReceiptCandidates(),
            parse("수량 단가 금액", "경유 23.166 1295 30,000", "경유 33.580 1489 50,000"),
        )
    }

    @Test fun repairsSlashedZeroOnlyWithMatchingTaxAndTotal() {
        val inline = "단가: 1768.0원 수량 33.378 고급휘발유"
        assertEquals(
            ReceiptCandidates(null, 33370, 176800, 59000),
            parse("공급 가역: 53.63794", "부가세 5.3631", "합 59. 0001", inline),
        )
        assertEquals(
            ReceiptCandidates(unitPriceHundredths = 176800),
            parse("공급가액 53,638원", "부가세 5,363원", "합계 59,000원", inline),
        )
    }

    @Test fun prefersExplicitPaymentAndDoesNotOverrideSplitTender() {
        val header = "수량 단가 금액"
        val fuel = "경유 23.166 1295 30,000"
        assertEquals(28000L, parse(header, fuel, "승인금액 28,000").paidWon)
        assertEquals(null, parse(header, fuel, "현금결제금액 10,000", "카드결제금액 20,000").paidWon)
    }

    @Test fun doesNotAutofillMissingDecimalOrConflictingTotal() {
        assertEquals(null, parse("A:33378L").volumeMl)
        assertEquals(null, parse("수량 단가 금액", "경유 23.166 1295 30,000", "합계 31,000").paidWon)
    }

    @Test fun usesStandaloneTotalOnlyWhenItAgreesWithBothFuelFields() {
        assertEquals(30000L, parse("단가 1295", "수량 23.166", "합계금액 30,000").paidWon)
        assertEquals(null, parse("단가 1295", "수량 23.166", "합계 30,000", "합계 31,000").paidWon)
    }
}
