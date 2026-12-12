package kr.oilnote.app.receipt

import kotlin.math.abs
import kr.oilnote.app.domain.NumberInput
import kr.oilnote.app.domain.calculatedWon
import kr.oilnote.app.domain.parsePaidWon
import kr.oilnote.app.domain.parseUnitPriceHundredths
import kr.oilnote.app.domain.parseVolumeMl

private const val PRICE = """(?:\d{1,2},\d{3}|\d{3,5})(?:\.\d{1,2})?"""
private const val VOLUME = """\d{1,4}(?:\.\d{1,3})?"""
private const val TOTAL = """(?:\d{1,3}(?:,\d{3})+|\d{4,9})"""
private val quantityFirst = Regex("""(?<![\d.,-])($VOLUME)\s+($PRICE)\s+($TOTAL)원?$""")
private val priceFirst = Regex("""(?<![\d.,-])($PRICE)\s+($VOLUME)\s+($TOTAL)원?$""")
private val inlineFuel = Regex("""단가[:=]?($PRICE)원?수량[:=]?($VOLUME)(?:[Ll]|리터)?(?:고급)?(?:휘발유|경유|LPG)?$""")
private val totalLabel = Regex("""^(?:합계금액|합계|총금액)[:=]?($TOTAL)원?$""")

internal data class FuelAmounts(val volume: Long, val price: Long, val total: Long)

private fun checkedFuel(volume: String, price: String, total: String): FuelAmounts? {
    val ml = (parseVolumeMl(volume) as? NumberInput.Valid)?.value ?: return null
    val rate = (parseUnitPriceHundredths(price) as? NumberInput.Valid)?.value ?: return null
    val won = (parsePaidWon(total) as? NumberInput.Valid)?.value ?: return null
    // Allow rounding of the printed liters. Keep the printed total, including the last won.
    return FuelAmounts(ml, rate, won).takeIf { abs(calculatedWon(ml, rate) - won) <= 2 }
}

internal fun verifiedTotal(rows: List<ReceiptRow>, volume: Long, price: Long, itemTotal: Long?): Long? {
    val totals = rows.mapNotNull { row ->
        totalLabel.matchEntire(row.text.replace(" ", ""))?.groupValues?.get(1)
            ?.let { (parsePaidWon(it) as? NumberInput.Valid)?.value }
    }
    val total = (totals + listOfNotNull(itemTotal)).distinct().singleOrNull() ?: return null
    val calculated = try {
        calculatedWon(volume, price)
    } catch (_: ArithmeticException) {
        return null
    }
    return total.takeIf { abs(calculated - it) <= 2 }
}

internal fun fuelAmounts(rows: List<ReceiptRow>): Set<FuelAmounts> {
    val result = mutableSetOf<FuelAmounts>()
    val compact = rows.map { it.text.replace(" ", "") }
    for ((index, heading) in compact.withIndex()) {
        val inline = inlineFuel.matchEntire(heading)
        if (inline != null) {
            val (price, volume) = inline.destructured
            val previous = compact.getOrNull(index - 1) ?: continue
            val total = totalLabel.matchEntire(previous)?.groupValues?.get(1)
            if (total != null) {
                checkedFuel(volume, price, total)?.let(result::add)
            } else {
                recoverSlashedZero(compact, index, volume, price)?.let(result::add)
            }
            continue
        }

        val columns = heading.removeSuffix("금액")
        val byVolume = columns.endsWith("수량단가")
        if (!byVolume && !columns.endsWith("단가수량")) continue
        val start = index + if (compact.getOrNull(index + 1) == "금액") 2 else 1
        // A pump/product row may intervene, and a tilted receipt can put the amount on its own row.
        for (i in start until minOf(start + 2, rows.size)) {
            val row = rows[i].text
            val amount = rows.getOrNull(i + 1)?.text
            val text = if (amount != null && amountOnly.matches(amount)) "$row $amount" else row
            val match = (if (byVolume) quantityFirst else priceFirst).find(text) ?: continue
            val (first, second, total) = match.destructured
            val fuel = if (byVolume) checkedFuel(first, second, total) else checkedFuel(second, first, total)
            fuel?.let(result::add)
        }
    }
    return result
}

private val amountOnly = Regex("""($TOTAL)원?""")

// On narrow thermal receipts ML Kit can read 원 as 1/94, and a slashed zero as 8.
// Only accept a repair when all three printed money rows independently agree.
private val taxAmount = Regex("""(?<![\d-])(\d{1,3})[.,](\d{3})(?:원|1|94)?$""")

private fun recoverSlashedZero(rows: List<String>, index: Int, volume: String, price: String): FuelAmounts? {
    if (index < 3 || !rows[index - 3].startsWith("공급") ||
        !rows[index - 2].startsWith("부가세") || !rows[index - 1].startsWith("합")
    ) return null
    fun amount(offset: Int): Long? {
        val (whole, tail) = taxAmount.find(rows[index - offset])?.destructured ?: return null
        return (whole + tail).toLong()
    }
    val total = amount(1) ?: return null
    if ((amount(3) ?: return null) + (amount(2) ?: return null) != total) return null
    checkedFuel(volume, price, total.toString())?.let { return it }
    if (volume.substringAfter('.', "").length != 3 || !volume.endsWith("8")) return null
    return checkedFuel(volume.dropLast(1) + "0", price, total.toString())
}
