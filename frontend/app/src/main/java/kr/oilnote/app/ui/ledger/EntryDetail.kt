package kr.oilnote.app.ui.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.oilnote.app.domain.actualWon
import kr.oilnote.app.domain.calculatedWon
import kr.oilnote.app.domain.differenceWon
import kr.oilnote.app.ui.LedgerLoad
import kr.oilnote.app.ui.OilNoteUiState
import kr.oilnote.app.ui.PrimaryAction
import kr.oilnote.app.ui.UiAction
import kr.oilnote.app.ui.dayLabel
import kr.oilnote.app.ui.differenceLabel
import kr.oilnote.app.ui.liters
import kr.oilnote.app.ui.price
import kr.oilnote.app.ui.won

@Composable
internal fun EntryDetail(state: OilNoteUiState, wide: Boolean, onAction: (UiAction) -> Unit) {
    val row = state.selected
    key(state.selectedId) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (!wide) {
                TextButton(
                    onClick = { onAction(UiAction.Navigation.Back) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = !state.deleting,
                ) { Text("목록으로") }
            }
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        row?.let { dayLabel(it.date, year = true) + " 주유" } ?: "기록 상세",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (row == null) {
                        Text(when (state.load) {
                            LedgerLoad.Loading -> "주유 기록을 불러오는 중입니다."
                            LedgerLoad.Failed -> "주유 기록을 불러오지 못했습니다."
                            is LedgerLoad.Ready -> "주유 내역을 선택하세요."
                        }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!wide && state.load == LedgerLoad.Failed) {
                            OutlinedButton(
                                onClick = { onAction(UiAction.RetryLedger) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("다시 시도") }
                        }
                    } else {
                        DetailLine("주유량", liters(row.volumeMl))
                        DetailLine("리터당 단가", price(row.unitPriceHundredths))
                        DetailLine("계산 금액", won(calculatedWon(row.volumeMl, row.unitPriceHundredths)))
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(9.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Text("실제 결제액", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(won(row.actualWon()), color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                val difference = row.differenceWon()
                                Text(
                                    differenceLabel(difference),
                                    color = if (difference == 0L) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                        if (state.deleteFailed) {
                            Text("삭제하지 못했습니다. 다시 시도하세요.", color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onAction(UiAction.Delete) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                enabled = !state.deleting,
                            ) {
                                Text(when {
                                    state.deleting -> "삭제 중"
                                    state.deleteFailed -> "다시 삭제"
                                    else -> "삭제"
                                }, color = MaterialTheme.colorScheme.error)
                            }
                            PrimaryAction("기록 수정", { onAction(UiAction.Navigation.Edit) },
                                Modifier.weight(1f), !state.deleting)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(value, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
