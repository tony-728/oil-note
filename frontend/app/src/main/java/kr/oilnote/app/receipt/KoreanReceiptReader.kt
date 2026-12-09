package kr.oilnote.app.receipt

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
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
        val text = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()).use { recognizer ->
            recognizer.process(image).await()
        }
        ensureActive()
        val lines = text.textBlocks.flatMap { block ->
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
        ReceiptParser.parse(lines)
    }
}

private fun Rect.toReceiptBounds() = ReceiptBounds(left, top, right, bottom)
