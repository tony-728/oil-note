package kr.oilnote.app.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FuelMathTest {
    @Test
    fun calculatesWonWithOneHalfUpRounding() {
        assertEquals(59_105L, calculatedWon(32_475, 182_000))
        assertEquals(59_103L, calculatedWon(32_474, 182_000))
        assertEquals(109_140L, calculatedWon(60_000, 181_900))
        assertEquals(0L, calculatedWon(1, 1))
    }

    @Test
    fun editingTheVolumePreservesTheOverrideUntilItIsCleared() {
        val specified = entry.copy(paidOverrideWon = 109_100)
        assertEquals(109_100L, specified.actualWon())
        assertEquals(-40L, specified.differenceWon())

        val edited = specified.copy(volumeMl = 59_000)
        assertEquals(107_321L, calculatedWon(edited.volumeMl, edited.unitPriceHundredths))
        assertEquals(109_100L, edited.actualWon())
        assertEquals(1_779L, edited.differenceWon())

        val linked = edited.copy(paidOverrideWon = null)
        assertEquals(107_321L, linked.actualWon())
        assertEquals(0L, linked.differenceWon())
    }

    @Test
    fun zeroAndAnAmountEqualToTheCalculationAreBothOverrides() {
        val zero = entry.copy(paidOverrideWon = 0)
        assertEquals(0L, zero.actualWon())
        assertEquals(-109_140L, zero.differenceWon())

        val equal = entry.copy(paidOverrideWon = 109_140)
        assertEquals(0L, equal.differenceWon())
        assertEquals(109_140L, equal.copy(volumeMl = 59_000).actualWon())
    }

    @Test
    fun parsesScaledDecimalsAndGroupedWholeAmounts() {
        assertEquals(NumberInput.Valid(32_475), parseVolumeMl("32.475"))
        assertEquals(NumberInput.Valid(1_234_500), parseVolumeMl(" 1,234.5 "))
        assertEquals(NumberInput.Valid(1), parseVolumeMl("0.001"))
        assertEquals(NumberInput.Valid(181_925), parseUnitPriceHundredths("1,819.25"))
        assertEquals(NumberInput.Valid(181_900), parseUnitPriceHundredths("1819"))
        assertEquals(NumberInput.Valid(1), parseUnitPriceHundredths("0.01"))
        assertEquals(NumberInput.Valid(109_100), parsePaidWon("109,100"))
        assertEquals(NumberInput.Valid(0), parsePaidWon("0"))
    }

    @Test
    fun recognizesIncompleteInputWithoutTreatingMalformedTextAsIncomplete() {
        assertEquals(NumberInput.Incomplete, parseVolumeMl(" "))
        assertEquals(NumberInput.Incomplete, parseUnitPriceHundredths(""))
        assertEquals(NumberInput.Incomplete, parsePaidWon(""))
        assertEquals(NumberInput.Incomplete, parseVolumeMl("32."))
        assertEquals(NumberInput.Incomplete, parseUnitPriceHundredths("1,819."))
        assertEquals(NumberInput.Incomplete, parseVolumeMl("."))
        assertEquals(NumberInput.Invalid, parseVolumeMl("1,00."))
        assertEquals(NumberInput.Invalid, parsePaidWon("1."))
    }

    @Test
    fun rejectsNonpositiveVolumeOrPriceAndInvalidNumericSyntax() {
        for (text in listOf("0", "-1", "+1", "1,81", "1,00,000", "1 819", "1e3", ".5", "1.2.3")) {
            assertEquals(text, NumberInput.Invalid, parseVolumeMl(text))
            assertEquals(text, NumberInput.Invalid, parseUnitPriceHundredths(text))
        }
        assertEquals(NumberInput.Invalid, parseVolumeMl("32.4750"))
        assertEquals(NumberInput.Invalid, parseUnitPriceHundredths("1,819.250"))
        assertEquals(NumberInput.Invalid, parsePaidWon("109,10"))
        assertEquals(NumberInput.Invalid, parsePaidWon("-1"))
        assertEquals(NumberInput.Invalid, parsePaidWon("0.0"))
    }

    @Test
    fun acceptsLongMaxInStorageUnitsAndRejectsTheNextValue() {
        val max = NumberInput.Valid(Long.MAX_VALUE)
        assertEquals(max, parseVolumeMl("9,223,372,036,854,775.807"))
        assertEquals(max, parseUnitPriceHundredths("92,233,720,368,547,758.07"))
        assertEquals(max, parsePaidWon("9,223,372,036,854,775,807"))
        assertEquals(NumberInput.Invalid, parseVolumeMl("9223372036854775.808"))
        assertEquals(NumberInput.Invalid, parseUnitPriceHundredths("92233720368547758.08"))
        assertEquals(NumberInput.Invalid, parsePaidWon("9223372036854775808"))
    }

    @Test
    fun rejectsOverflowOnlyWhenTheRoundedAmountExceedsLong() {
        assertEquals(Long.MAX_VALUE, calculatedWon(Long.MAX_VALUE, 100_000))
        assertThrows(ArithmeticException::class.java) {
            calculatedWon(Long.MAX_VALUE, 100_001)
        }
    }

    private val entry = FuelEntry(
        id = "entry",
        date = LocalDate.of(2026, 8, 24),
        volumeMl = 60_000,
        unitPriceHundredths = 181_900,
        paidOverrideWon = null,
        createdAt = 1,
    )
}
