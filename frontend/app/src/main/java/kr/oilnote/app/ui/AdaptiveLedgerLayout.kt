package kr.oilnote.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun useTwoPanes(availableWidth: Dp, leftUsable: Dp, rightUsable: Dp, contentFits: Boolean) =
    availableWidth >= 680.dp && leftUsable >= 320.dp && rightUsable >= 320.dp && contentFits

@Composable
internal fun AdaptiveLedgerLayout(
    showWorkspace: Boolean,
    modifier: Modifier = Modifier,
    leftPane: @Composable (wide: Boolean) -> Unit,
    rightPane: @Composable (wide: Boolean) -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 1100.dp).fillMaxSize()) {
            val pane = (maxWidth - 36.dp) / 2
            val fontScale = LocalDensity.current.fontScale
            val wide = useTwoPanes(maxWidth, pane, pane, pane >= 320.dp * (fontScale / 1.15f))
            Row(
                Modifier.fillMaxSize().padding(horizontal = if (wide) 12.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (wide || !showWorkspace) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { leftPane(wide) }
                }
                if (wide || showWorkspace) {
                    Box(Modifier.weight(1f).fillMaxHeight().fillMaxWidth()) { rightPane(wide) }
                }
            }
        }
    }
}
