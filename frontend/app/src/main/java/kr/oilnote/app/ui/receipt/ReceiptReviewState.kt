package kr.oilnote.app.ui.receipt

import android.content.Context
import android.net.Uri
import kr.oilnote.app.receipt.KoreanReceiptReader
import kr.oilnote.app.receipt.ReceiptCandidates
import kr.oilnote.app.receipt.ReceiptFiles

internal enum class ReceiptStage { NONE, READING, REVIEW, FAILED, MANUAL, AWAITING_REPLACEMENT }

internal data class CaptureTicket(val draftId: String, val uri: String, val launched: Boolean = false)

internal data class ReceiptReviewState(
    val photo: String? = null,
    val stage: ReceiptStage = ReceiptStage.NONE,
    val expanded: Boolean = false,
    val capture: CaptureTicket? = null,
    val preparing: Boolean = false,
    val notice: String? = null,
    val pendingCandidates: ReceiptCandidates? = null,
) {
    val inReview get() = stage != ReceiptStage.NONE
    val busy get() = preparing || capture != null ||
        stage == ReceiptStage.READING || stage == ReceiptStage.AWAITING_REPLACEMENT
}

internal class ReceiptAccess(
    val create: () -> String,
    val discard: (String) -> Unit,
    val cleanOrphans: (Set<String>) -> Unit,
    val available: (String) -> Boolean,
    val read: suspend (String) -> ReceiptCandidates,
) {
    companion object {
        fun from(context: Context): ReceiptAccess {
            val files = ReceiptFiles(context)
            val reader = KoreanReceiptReader(context)
            return ReceiptAccess(
                create = { files.create().toString() },
                discard = { files.discard(Uri.parse(it)) },
                cleanOrphans = { active -> files.cleanOrphans(active.map { Uri.parse(it) }.toSet()) },
                available = { uri ->
                    context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
                },
                read = { reader.read(Uri.parse(it)) },
            )
        }
    }
}
