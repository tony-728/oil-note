package kr.oilnote.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.actualWon
import kr.oilnote.app.ui.entry.EntryForm
import kr.oilnote.app.ui.ledger.EntryDetail
import kr.oilnote.app.ui.ledger.LedgerScreen
import kr.oilnote.app.ui.receipt.ReceiptCamera
import kr.oilnote.app.ui.receipt.ReceiptSourcePane

@Composable
fun OilNoteApp() {
    OilNoteApp(viewModel(factory = OilNoteViewModel.Factory))
}

@Composable
internal fun OilNoteApp(viewModel: OilNoteViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ReceiptCamera(state.form?.receipt?.capture, viewModel::onAction)
    OilNoteScreen(state, viewModel::onAction, readPosition = viewModel::listPosition, onPosition = viewModel::setListPosition)
}

@Composable
internal fun OilNoteScreen(
    state: OilNoteUiState,
    onAction: (UiAction) -> Unit,
    modifier: Modifier = Modifier,
    readPosition: () -> ListPosition = { ListPosition() },
    onPosition: (DateRange, ListPosition) -> Unit = { _, _ -> },
) {
    val listState = key(state.range, state.unit) {
        remember { readPosition().let { LazyListState(it.index, it.offset) } }
    }
    BackHandler(state.destination != Destination.LIST || state.confirmation != null || state.deleting) {
        onAction(if (state.confirmation != null) UiAction.Dismiss else UiAction.Navigation.Back)
    }
    OilNoteTheme {
        Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().imePadding()) {
            AppHeader()
            AdaptiveLedgerLayout(
                showWorkspace = state.destination != Destination.LIST,
                modifier = Modifier.weight(1f).background(MaterialTheme.colorScheme.background),
                leftPane = { wide ->
                    val receipt = state.form?.receipt
                    if (wide && receipt?.photo != null) {
                        ReceiptSourcePane(receipt.photo, onAction)
                    } else {
                        LedgerScreen(state, wide, listState, onAction, onPosition)
                    }
                },
                rightPane = { wide ->
                    val form = state.form
                    if (form != null) key(form.draft.id) { EntryForm(form, onAction, wide) }
                    else EntryDetail(state, wide, onAction)
                },
            )
        }
        if (state.confirmation != null) {
            ConfirmationDialog(state.confirmation, onAction)
        } else if (state.form?.receipt?.pendingCandidates != null) {
            ReceiptReplacementDialog(onAction)
        }
    }
}

@Composable
private fun ReceiptReplacementDialog(onAction: (UiAction) -> Unit) {
    val keep = { onAction(UiAction.ResolveReceiptReplacement(useReceiptValues = false)) }
    AlertDialog(
        onDismissRequest = keep,
        title = { Text("영수증 값으로 바꿀까요?") },
        text = { Text("직접 입력한 값과 새 영수증에서 읽은 값이 다릅니다.") },
        confirmButton = {
            TextButton(onClick = { onAction(UiAction.ResolveReceiptReplacement(useReceiptValues = true)) }) {
                Text("영수증 값 사용")
            }
        },
        dismissButton = { TextButton(onClick = keep) { Text("입력값 유지") } },
    )
}

@Composable
private fun AppHeader() {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(32.dp).background(colors.primary, RoundedCornerShape(8.dp)).padding(4.dp)) {
            scale(size.width / 32f, size.height / 32f, pivot = Offset.Zero) {
                val pump = Path().apply {
                    moveTo(6f, 26f); lineTo(6f, 6f); lineTo(19f, 6f); lineTo(19f, 26f)
                    moveTo(4f, 26f); lineTo(21f, 26f)
                    moveTo(9f, 10f); lineTo(16f, 10f); lineTo(16f, 16f); lineTo(9f, 16f); close()
                    moveTo(19f, 17f); lineTo(21f, 17f)
                    cubicTo(26f, 17f, 21f, 25f, 26f, 25f)
                    cubicTo(28f, 25f, 28f, 23f, 28f, 21f)
                    lineTo(28f, 14f); lineTo(23f, 9f)
                }
                drawPath(pump, colors.onPrimary, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Text(
            "주유 메모",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
    HorizontalDivider(color = colors.outlineVariant)
}

@Composable
private fun ConfirmationDialog(confirmation: Confirmation, onAction: (UiAction) -> Unit) {
    val title: String
    val message: String
    val confirm: String
    val dismiss: String
    when (confirmation) {
        is Confirmation.Delete -> {
            title = "기록을 삭제할까요?"
            message = dayLabel(confirmation.entry.date, year = true) + " · " + won(confirmation.entry.actualWon())
            confirm = "삭제"
            dismiss = "취소"
        }
        is Confirmation.Discard -> {
            title = "변경 내용을 버릴까요?"
            message = "작성 중인 내용이 사라집니다."
            confirm = "변경 버리기"
            dismiss = "계속 입력"
        }
    }
    AlertDialog(
        onDismissRequest = { onAction(UiAction.Dismiss) },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = { onAction(UiAction.Confirm) }) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { onAction(UiAction.Dismiss) }) { Text(dismiss) } },
    )
}
