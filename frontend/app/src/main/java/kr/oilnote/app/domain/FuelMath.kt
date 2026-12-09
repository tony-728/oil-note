package kr.oilnote.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

sealed interface NumberInput {
    data class Valid(val value: Long) : NumberInput
    data object Incomplete : NumberInput
    data object Invalid : NumberInput
}

fun parseVolumeMl(text: String): NumberInput = parseNumber(text, decimalPlaces = 3)

fun parseUnitPriceHundredths(text: String): NumberInput = parseNumber(text, decimalPlaces = 2)

fun parsePaidWon(text: String): NumberInput = parseNumber(text, decimalPlaces = 0, allowZero = true)

private val wholeDigits = Regex("[0-9]+|[0-9]{1,3}(?:,[0-9]{3})++")
private val fractionDigits = Regex("[0-9]+")

private fun parseNumber(text: String, decimalPlaces: Int, allowZero: Boolean = false): NumberInput {
    val input = text.trim()
    if (input.isEmpty() || (input == "." && decimalPlaces > 0)) return NumberInput.Incomplete

    val whole = input.substringBefore('.')
    val fraction = input.substringAfter('.', "")
    val hasDecimalPoint = '.' in input
    if (!wholeDigits.matches(whole)) return NumberInput.Invalid
    if (hasDecimalPoint && decimalPlaces == 0) return NumberInput.Invalid
    if (fraction.length > decimalPlaces) return NumberInput.Invalid
    if (fraction.isNotEmpty() && !fractionDigits.matches(fraction)) return NumberInput.Invalid

    val scaled = whole.replace(",", "") + fraction.padEnd(decimalPlaces, '0')
    val value = scaled.toLongOrNull() ?: return NumberInput.Invalid
    if (hasDecimalPoint && fraction.isEmpty()) return NumberInput.Incomplete
    return if (value > 0 || allowZero) NumberInput.Valid(value) else NumberInput.Invalid
}

// One liter is 1,000 mL and one won is 100 hundredths of a won.
private val wonDivisor = BigDecimal.valueOf(100_000L)

fun calculatedWon(volumeMl: Long, unitPriceHundredths: Long): Long =
    BigDecimal.valueOf(volumeMl)
        .multiply(BigDecimal.valueOf(unitPriceHundredths))
        .divide(wonDivisor, 0, RoundingMode.HALF_UP)
        .longValueExact()

fun FuelEntry.actualWon(): Long = paidOverrideWon ?: calculatedWon(volumeMl, unitPriceHundredths)

fun FuelEntry.differenceWon(): Long {
    val calculated = calculatedWon(volumeMl, unitPriceHundredths)
    return (paidOverrideWon ?: calculated) - calculated
}
