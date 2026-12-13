package kr.oilnote.app.ui.ledger

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.oilnote.app.domain.DateRange
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.actualWon
import kr.oilnote.app.domain.differenceWon
import kr.oilnote.app.ui.LedgerLoad
import kr.oilnote.app.ui.ListPosition
import kr.oilnote.app.ui.OilNoteUiState
import kr.oilnote.app.ui.PrimaryAction
import kr.oilnote.app.ui.UiAction
import kr.oilnote.app.ui.dayLabel
import kr.oilnote.app.ui.differenceLabel
import kr.oilnote.app.ui.integer
import kr.oilnote.app.ui.liters
import kr.oilnote.app.ui.price
import kr.oilnote.app.ui.won

private const val INTRO = "ledger-intro"
private const val HEADING = "ledger-heading"
private const val BEFORE_ROWS = 2

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LedgerScreen(
    state: OilNoteUiState,
    wide: Boolean,
    listState: LazyListState,
    onAction: (UiAction) -> Unit,
    onPosition: (DateRange, ListPosition) -> Unit,
) {
    val ready = state.load as? LedgerLoad.Ready
    val loadingListState = rememberLazyListState()
    val request = state.listFocus
    val rowFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    val addFocusModifier = Modifier.focusRequester(addFocus)
    var headingHeight by remember { mutableIntStateOf(0) }
    val enabled = state.form?.writeInProgress != true && !state.deleting

    LaunchedEffect(state.range, listState, ready != null) {
        if (ready == null) return@LaunchedEffect
        snapshotFlow { ListPosition(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
            .collect { onPosition(state.range, it) }
    }
    LaunchedEffect(request, ready != null, wide) {
        if (request == null || ready == null) return@LaunchedEffect
        withFrameNanos { }
        val targetId = request.id?.takeIf { it == state.selectedId }
        val rowIndex = ready.rows.indexOfFirst { it.id == targetId }
        if (rowIndex >= 0) {
            val layout = listState.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.key == targetId }
            val heading = layout.visibleItemsInfo.firstOrNull { it.key == HEADING }
            val unobscuredTop = if (wide && heading != null) maxOf(0, heading.offset + heading.size) else 0
            if (row == null || row.offset < unobscuredTop || row.offset + row.size > layout.viewportEndOffset) {
                listState.scrollToItem(BEFORE_ROWS + rowIndex, if (wide) -headingHeight else 0)
            }
        } else if (wide) {
            listState.scrollToItem(BEFORE_ROWS - 1)
        }
        withFrameNanos { }
        runCatching { (if (rowIndex >= 0) rowFocus else addFocus).requestFocus() }
        onAction(UiAction.ListFocusDone(request.serial))
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("ledger-list"),
            state = if (ready != null) listState else loadingListState,
        ) {
            item(key = INTRO) { PeriodSummary(state, enabled, onAction) }
            val header: @Composable () -> Unit = {
                LedgerHeading(
                    wide,
                    enabled,
                    addFocusModifier,
                    Modifier.onSizeChanged { headingHeight = it.height },
                    onAction,
                )
            }
            if (wide) stickyHeader(key = HEADING) { header() } else item(key = HEADING) { header() }
            if (ready == null || ready.rows.isEmpty()) {
                item(key = "ledger-status") {
                    LedgerStatus(state.load) { onAction(UiAction.RetryLedger) }
                }
            } else {
                items(ready.rows, key = { it.id }, contentType = { "fuel-entry" }) { entry ->
                    val selected = state.selectedId == entry.id
                    val modifier = if (selected) Modifier.focusRequester(rowFocus) else Modifier
                    LedgerRow(entry, selected, enabled, modifier) {
                        onAction(UiAction.Navigation.Select(entry.id))
                    }
                }
            }
        }
        if (!wide) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AddButton(addFocusModifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled, onAction)
                }
            }
        }
    }
}

@Composable
private fun PeriodSummary(state: OilNoteUiState, enabled: Boolean, onAction: (UiAction) -> Unit) {
    val totals = (state.load as? LedgerLoad.Ready)?.totals
    val horizontalPadding = 16.dp
    Column(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding).padding(top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Row(
                Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(3.dp).selectableGroup(),
            ) {
                for ((unit, label) in listOf(PeriodUnit.WEEK to "주", PeriodUnit.MONTH to "월", PeriodUnit.YEAR to "연")) {
                    val selected = unit == state.unit
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(7.dp))
                            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .selectable(selected, enabled = enabled, role = Role.Tab,
                                onClick = { onAction(UiAction.Navigation.ChangeUnit(unit)) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        rangeLabel(state.range, state.unit),
                        Modifier.weight(1f).testTag("ledger-period"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    PeriodArrow("‹", "이전 기간", enabled) { onAction(UiAction.Navigation.ShiftPeriod(-1)) }
                    PeriodArrow("›", "다음 기간", enabled) { onAction(UiAction.Navigation.ShiftPeriod(1)) }
                }
                Text("실제 지출", Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.labelLarge)
                Text(totals?.let { won(it.paidWon) } ?: "—",
                    Modifier.testTag("total-paid").padding(bottom = 12.dp),
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                HorizontalDivider(color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.30f))
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Metric("총 주유량", totals?.let { liters(it.volumeMl) } ?: "—", Modifier.weight(1f))
                    Metric("주유 횟수", totals?.let { integer(it.count) + "건" } ?: "—", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PeriodArrow(glyph: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description },
        enabled = enabled,
    ) {
        Box(
            Modifier.size(38.dp).border(
                1.dp, MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.55f), RoundedCornerShape(7.dp),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelMedium)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

private fun rangeLabel(range: DateRange, unit: PeriodUnit): String = when (unit) {
    PeriodUnit.YEAR -> range.start.year.toString() + "년"
    PeriodUnit.MONTH -> range.start.year.toString() + "년 " + range.start.monthValue + "월"
    PeriodUnit.WEEK -> {
        val last = range.endExclusive.minusDays(1)
        dayLabel(range.start, year = true) + " ~ " + dayLabel(last, year = last.year != range.start.year)
    }
}

@Composable
private fun LedgerHeading(
    wide: Boolean,
    enabled: Boolean,
    addFocus: Modifier,
    modifier: Modifier,
    onAction: (UiAction) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 5.dp)
            .heightIn(min = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("주유 내역", Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (wide) AddButton(addFocus, enabled, onAction)
    }
}

@Composable
private fun AddButton(modifier: Modifier, enabled: Boolean, onAction: (UiAction) -> Unit) {
    PrimaryAction(
        "＋ 주유 기록 추가",
        { onAction(UiAction.Navigation.Add) },
        modifier.focusProperties { canFocus = enabled }.testTag("add-entry"),
        enabled,
    )
}

@Composable
private fun LedgerStatus(load: LedgerLoad, onRetry: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
    ) {
        Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(when (load) {
                LedgerLoad.Loading -> "주유 기록을 불러오는 중입니다."
                LedgerLoad.Failed -> "주유 기록을 불러오지 못했습니다."
                is LedgerLoad.Ready -> "이 기간의 주유 기록이 없습니다."
            }, color = if (load == LedgerLoad.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (load == LedgerLoad.Failed) {
                OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("다시 시도") }
            }
        }
    }
}

@Composable
private fun LedgerRow(entry: FuelEntry, selected: Boolean, enabled: Boolean, modifier: Modifier, open: () -> Unit) {
    val difference = entry.differenceWon()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            modifier.fillMaxWidth().heightIn(min = 64.dp)
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                .focusProperties { canFocus = enabled }.testTag("entry-" + entry.id)
                .selectable(selected, enabled = enabled, role = Role.Button, onClick = open)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(dayLabel(entry.date), fontWeight = FontWeight.Bold)
                Text(liters(entry.volumeMl) + " · " + price(entry.unitPriceHundredths), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(won(entry.actualWon()), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                if (difference != 0L) {
                    Text(differenceLabel(difference), color = MaterialTheme.colorScheme.tertiary, textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
