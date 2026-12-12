package kr.oilnote.app.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class KoreanReceiptReader(context: Context) {
    private val appContext = context.applicationContext

    suspend fun read(uri: Uri): ReceiptCandidates = withContext(Dispatchers.IO) {
        // fromFilePath applies the capture's EXIF orientation before recognition.
        val image = InputImage.fromFilePath(appContext, uri)
        ensureActive()
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()).use { recognizer ->
            val lines = recognizer.lines(image)
            val first = ReceiptParser.parse(lines)
            if (first.complete) return@use first
            val bitmap = image.bitmapInternal ?: return@use first
            val label = lines.firstOrNull { it.text.contains("단가") && it.text.any(Char::isDigit) }?.bounds
            val region = label?.let { bitmap.priceRegion(it) } ?: bitmap
            if (maxOf(region.width, region.height) > 1200) return@use first
            ensureActive()
            val enlarged = Bitmap.createScaledBitmap(region, region.width * 2, region.height * 2, true)
            val retry = ReceiptParser.parse(recognizer.lines(InputImage.fromBitmap(enlarged, 0)))
            when {
                !retry.complete -> first
                first.paidWon != null -> retry.copy(date = first.date ?: retry.date, paidWon = first.paidWon)
                lines.any { paymentLabel.containsMatchIn(it.text.replace(" ", "")) } -> first
                else -> retry.copy(date = first.date ?: retry.date)
            }
        }
    }

    // A cropped second pass must not bypass ambiguous or split payments on the full receipt.
    private val paymentLabel = Regex("승인금액|승인액|결제금액|결제액")

    private val ReceiptCandidates.complete
        get() = volumeMl != null && unitPriceHundredths != null && paidWon != null

    // Include the totals above a dense inline price/volume line and the amount column to its right.
    private fun Bitmap.priceRegion(label: ReceiptBounds): Bitmap? {
        val h = label.height
        if (h > 32 || label.width < 4 * h) return null
        val left = (label.left - h).coerceAtLeast(0)
        val top = (label.top - 4 * h).coerceAtLeast(0)
        return Bitmap.createBitmap(this, left, top, minOf(width - left, label.width * 2), minOf(height - top, h * 6))
    }

    private suspend fun TextRecognizer.lines(image: InputImage): List<ReceiptLine> {
        val text = process(image).await()
        return text.textBlocks.flatMap { block ->
            block.lines.map { line ->
                ReceiptLine(
                    text = line.text,
                    bounds = line.boundingBox?.toReceiptBounds(),
                    elements = line.elements.map { element ->
                        ReceiptElement(element.text, element.boundingBox?.toReceiptBounds())
                    },
                )
            }
        }
    }
}

private fun Rect.toReceiptBounds() = ReceiptBounds(left, top, right, bottom)
