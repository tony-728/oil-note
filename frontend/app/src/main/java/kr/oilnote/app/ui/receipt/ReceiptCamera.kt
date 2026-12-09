package kr.oilnote.app.ui.receipt

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kr.oilnote.app.ui.UiAction

@Composable
internal fun ReceiptCamera(ticket: CaptureTicket?, onAction: (UiAction) -> Unit) {
    val dispatch by rememberUpdatedState(onAction)
    val registry = LocalActivityResultRegistryOwner.current?.activityResultRegistry
    if (ticket != null) {
        DisposableEffect(registry, ticket.draftId, ticket.uri) {
            // Bind each result to its original URI, including a result delivered after recreation.
            val key = "oilnote-camera:" + ticket.draftId + ":" + ticket.uri
            val launcher = registry?.register(key, ReceiptPicture()) { success ->
                dispatch(UiAction.CameraResult(ticket, success))
            }
            if (launcher == null) {
                dispatch(UiAction.CameraResult(ticket, false, unavailable = true))
            } else if (!ticket.launched) {
                dispatch(UiAction.CameraLaunched(ticket))
                try {
                    launcher.launch(Uri.parse(ticket.uri))
                } catch (_: RuntimeException) {
                    dispatch(UiAction.CameraResult(ticket, false, unavailable = true))
                }
            }
            onDispose { launcher?.unregister() }
        }
    }
}

private class ReceiptPicture : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent =
        super.createIntent(context, input).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            clipData = ClipData.newRawUri("receipt", input)
        }
}
