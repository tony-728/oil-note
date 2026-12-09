package kr.oilnote.app.receipt

import java.text.Normalizer

internal data class ReceiptBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val height: Int get() = bottom - top
    val width: Int get() = right - left
    val centerY: Int get() = top + height / 2

    fun sharesRow(other: ReceiptBounds): Boolean {
        val overlap = minOf(bottom, other.bottom) - maxOf(top, other.top)
        return overlap * 2 >= minOf(height, other.height)
    }

    fun isJustBelow(other: ReceiptBounds): Boolean {
        val overlap = minOf(right, other.right) - maxOf(left, other.left)
        val gap = top - other.bottom
        val maximumGap = 2 * maxOf(height, other.height)
        val allowedOverlap = minOf(height, other.height) / 4
        return overlap * 2 >= minOf(width, other.width) && gap in -allowedOverlap..maximumGap
    }
}

internal data class ReceiptElement(val text: String, val bounds: ReceiptBounds? = null)

internal data class ReceiptLine(
    val text: String,
    val bounds: ReceiptBounds? = null,
    val elements: List<ReceiptElement> = emptyList(),
)

internal class ReceiptRow(private val elements: List<ReceiptElement>) {
    val text: String = elements.joinToString(" ") { it.text }

    fun boundsOf(range: IntRange): ReceiptBounds? {
        var start = 0
        return elements.mapNotNull { (text, bounds) ->
            val first = maxOf(range.first - start, 0)
            val end = minOf(range.last + 1 - start, text.length)
            start += text.length + 1
            if (bounds == null || first >= end) {
                null
            } else {
                bounds.copy(
                    left = bounds.left + bounds.width * first / text.length,
                    right = bounds.left + bounds.width * end / text.length,
                )
            }
        }.enclosingBounds()
    }

    fun valueBelow(label: ReceiptBounds): String? {
        // Keep nearby parts such as an amount and its currency in one cell.
        val cells = mutableListOf<MutableList<ReceiptElement>>()
        var previous: ReceiptBounds? = null
        for (element in elements) {
            val bounds = element.bounds ?: return null
            if (previous == null || bounds.left - previous.right > minOf(previous.height, bounds.height)) {
                cells.add(mutableListOf())
            }
            cells.last().add(element)
            previous = bounds
        }
        return cells.filter { cell ->
            val bounds = cell.mapNotNull(ReceiptElement::bounds).enclosingBounds()
            bounds?.isJustBelow(label) == true
        }.singleOrNull()?.joinToString(" ") { it.text }
    }
}

internal fun receiptRows(lines: List<ReceiptLine>): List<ReceiptRow> {
    val positioned = mutableListOf<Pair<ReceiptBounds, List<ReceiptElement>>>()
    val unpositioned = mutableListOf<ReceiptRow>()
    for (line in lines) {
        val elements = line.elements.map(ReceiptElement::normalized).filter { it.text.isNotEmpty() }
        val parts = if (elements.isNotEmpty() && elements.all { it.bounds != null }) {
            elements
        } else {
            listOf(ReceiptElement(line.text, line.bounds).normalized()).filter { it.text.isNotEmpty() }
        }
        if (parts.isEmpty()) continue
        val bounds = parts.mapNotNull(ReceiptElement::bounds).enclosingBounds()
        if (bounds == null) unpositioned.add(ReceiptRow(parts)) else positioned.add(bounds to parts)
    }

    val rows = mutableListOf<MutableList<ReceiptElement>>()
    var anchor: ReceiptBounds? = null
    for ((bounds, elements) in positioned.sortedWith(compareBy({ it.first.centerY }, { it.first.left }))) {
        if (anchor == null || !anchor.sharesRow(bounds)) {
            rows.add(mutableListOf())
            anchor = bounds
        }
        rows.last().addAll(elements)
    }
    return rows.map { row -> ReceiptRow(row.sortedBy { it.bounds?.left }) } + unpositioned
}

private val whitespace = Regex("""[\s\p{Zs}]+""")

private fun ReceiptElement.normalized() = ReceiptElement(
    text = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .replace('−', '-')
        .replace(whitespace, " ")
        .trim(),
    bounds = bounds?.takeIf { it.width > 0 && it.height > 0 },
)

private fun List<ReceiptBounds>.enclosingBounds(): ReceiptBounds? {
    if (isEmpty()) return null
    return ReceiptBounds(minOf { it.left }, minOf { it.top }, maxOf { it.right }, maxOf { it.bottom })
}
