package kr.oilnote.app.ui.receipt

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.oilnote.app.ui.DarkGreen
import kr.oilnote.app.ui.Muted
import kr.oilnote.app.ui.UiAction
import kr.oilnote.app.ui.Warning

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReceiptReview(
    state: ReceiptReviewState,
    onAction: (UiAction) -> Unit,
    showCapture: Boolean = true,
    enabled: Boolean = true,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val capture: () -> Unit = {
        keyboard?.hide()
        onAction(UiAction.TakeReceipt)
    }
    val status = when {
        state.preparing || state.capture != null -> "카메라를 여는 중입니다."
        state.stage == ReceiptStage.READING -> "영수증을 읽는 중입니다."
        state.stage == ReceiptStage.FAILED -> "영수증에서 주유 정보를 읽지 못했습니다."
        state.stage == ReceiptStage.REVIEW -> "영수증과 입력한 값을 확인하세요."
        else -> null
    }
    if (status != null || state.notice != null || showCapture) {
        Column(Modifier.fillMaxWidth()) {
            status?.let { Status(it, state.stage == ReceiptStage.FAILED) }
            state.notice?.let { Status(it, true) }
            if (!state.busy) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.inReview || showCapture) {
                        OutlinedButton(capture, modifier = Modifier.heightIn(min = 48.dp), enabled = enabled) {
                            Text(if (state.inReview) "다시 촬영" else "영수증 촬영")
                        }
                    }
                    if (state.stage == ReceiptStage.FAILED) {
                        TextButton(
                            onClick = { onAction(UiAction.ManualEntry) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            enabled = enabled,
                        ) { Text("직접 입력") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(message: String, warning: Boolean = false) {
    Text(message, color = if (warning) Warning else Muted,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun ReceiptSourcePane(uri: String, onAction: (UiAction) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("영수증 대조", Modifier.semantics { heading() }, color = DarkGreen,
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        ReceiptPhoto(uri, onAction)
    }
}

@Composable
internal fun ReceiptPhoto(uri: String, onAction: (UiAction) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val photo by produceState<PhotoPreview>(PhotoPreview.Loading, uri) {
        value = PhotoPreview.Loading
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { decode(resolver, Uri.parse(uri)) }.getOrNull()
        }
        value = if (bitmap == null) PhotoPreview.Unavailable else PhotoPreview.Ready(bitmap)
    }
    var enlarged by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(photo, uri) {
        if (photo == PhotoPreview.Unavailable) onAction(UiAction.CheckPhoto(uri))
    }
    Surface(color = Color(0xfffaf7ee), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.padding(8.dp)) {
            when (val current = photo) {
                PhotoPreview.Loading -> Status("사진을 불러오는 중입니다.")
                PhotoPreview.Unavailable -> Status("사진을 표시할 수 없습니다.", true)
                is PhotoPreview.Ready -> {
                    val image = remember(current) { current.bitmap.asImageBitmap() }
                    Image(
                        image,
                        contentDescription = "촬영한 주유 영수증",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp)
                            .clickable(onClickLabel = "영수증 확대") { enlarged = true },
                        contentScale = ContentScale.Fit,
                    )
                    if (enlarged) {
                        Dialog(
                            onDismissRequest = { enlarged = false },
                            properties = DialogProperties(usePlatformDefaultWidth = false),
                        ) {
                            var zoom by remember { mutableFloatStateOf(1f) }
                            var offset by remember { mutableStateOf(Offset.Zero) }
                            val gestures = rememberTransformableState { zoomChange, pan, _ ->
                                zoom = (zoom * zoomChange).coerceIn(1f, 6f)
                                offset = if (zoom > 1f) offset + pan else Offset.Zero
                            }
                            Box(Modifier.fillMaxSize().background(Color(0xff15221f))) {
                                Image(
                                    image, contentDescription = "확대한 주유 영수증",
                                    modifier = Modifier.fillMaxSize().padding(12.dp)
                                        .transformable(gestures).graphicsLayer {
                                            scaleX = zoom
                                            scaleY = zoom
                                            translationX = offset.x
                                            translationY = offset.y
                                        },
                                    contentScale = ContentScale.Fit,
                                )
                                OutlinedButton(
                                    onClick = { enlarged = false },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).heightIn(min = 48.dp),
                                ) { Text("닫기", color = Color.White) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private sealed interface PhotoPreview {
    data object Loading : PhotoPreview
    data object Unavailable : PhotoPreview
    data class Ready(val bitmap: Bitmap) : PhotoPreview
}

private fun decode(resolver: ContentResolver, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val largest = maxOf(info.size.width, info.size.height)
            decoder.setTargetSampleSize(maxOf(1, (largest - 1) / 2400 + 1))
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > 2400) {
            inSampleSize = inSampleSize.coerceAtLeast(1) * 2
        }
    }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val orientation = resolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }
    val transform = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
        }
    }
    return if (transform.isIdentity) bitmap
    else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
}
