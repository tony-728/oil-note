package kr.oilnote.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.DarkMode
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.LayoutDirection
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kr.oilnote.app.domain.FuelEntry
import kr.oilnote.app.domain.PeriodUnit
import kr.oilnote.app.domain.period
import kr.oilnote.app.domain.summarize
import kr.oilnote.app.ui.entry.EntryDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdaptiveLedgerScreenTest {
    @get:Rule val compose = createComposeRule()

    private val actions = mutableListOf<UiAction>()
    private val fuelDate = LocalDate.of(2026, 12, 10)
    private val coverWidth = 360.dp
    private val wideWidth = 800.dp
    private val list get() = compose.onNodeWithTag("ledger-list")
    private val add get() = compose.onNodeWithTag("add-entry")

    @Test fun themeUsesDarkSurfacesInSystemDarkMode() {
        var background = Color.Unspecified
        var surface = Color.Unspecified
        var contentColor = Color.Unspecified
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.DarkMode(true)) {
                OilNoteTheme {
                    val scheme = MaterialTheme.colorScheme
                    val textColor = LocalContentColor.current
                    SideEffect {
                        background = scheme.background
                        surface = scheme.surface
                        contentColor = textColor
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(Color(0xff111c18), background)
            assertEquals(Color(0xff172520), surface)
            assertEquals(Color(0xffe7f1eb), contentColor)
        }
    }

    @Test fun coverLedgerKeepsPeriodControlsAndDropsTheDuplicateTitleAtMaxFont() {
        val range = period(LocalDate.of(2026, 12, 3), PeriodUnit.WEEK)
        val rows = ledgerRows(1)
        compose.setContent {
            TestViewport(320.dp, fontScale = 2f) {
                OilNoteScreen(ledgerState(rows).copy(range = range, unit = PeriodUnit.WEEK), actions::add)
            }
        }
        compose.onNodeWithText("주유 기록").assertDoesNotExist()
        compose.onNodeWithText("2026년 11월 30일 ~ 12월 6일").assertIsDisplayed()
        compose.onNodeWithContentDescription("이전 기간").assertMinimumTouchTarget()
        compose.onNodeWithContentDescription("다음 기간").assertMinimumTouchTarget()
        add.assertMinimumTouchTarget()
        list.performScrollToKey(rows.single().id)
        row(rows.single().id).assertIsDisplayed()
    }

    @Test fun coverAddStaysBelowZeroElevenOrThreeHundredTwentyRows() {
        val state = mutableStateOf(ledgerState(emptyList()))
        showLedger(state, coverWidth)
        val emptyButton = add.assertIsDisplayed().getUnclippedBoundsInRoot()

        for (count in listOf(0, 11, 320)) {
            val rows = ledgerRows(count)
            compose.runOnIdle { state.value = ledgerState(rows) }
            assertEquals("$count rows before scrolling", emptyButton, add.getUnclippedBoundsInRoot())
            if (rows.isEmpty()) {
                compose.onNodeWithText("이 기간의 주유 기록이 없습니다.").assertIsDisplayed()
            } else {
                val last = rows.last()
                list.performScrollToKey(last.id)
                val lastRow = row(last.id).assertIsDisplayed()
                val viewport = list.getBoundsInRoot()
                val rowBounds = lastRow.getUnclippedBoundsInRoot()
                assertTrue(
                    "The entire last row must fit in the list above Add for $count rows",
                    rowBounds.top >= viewport.top && rowBounds.bottom <= viewport.bottom,
                )
                lastRow.tapAndExpect(UiAction.Navigation.Select(last.id))
            }
            assertEquals("$count rows after scrolling", emptyButton, add.getUnclippedBoundsInRoot())
            assertTrue("Add must have space below the list", list.getBoundsInRoot().bottom <= emptyButton.top)
            add.tapAndExpect(UiAction.Navigation.Add)
        }
    }

    @Test fun wideAddStaysInTheListHeaderAlongsideTheWorkspace() {
        val rows = ledgerRows(40)
        val state = mutableStateOf(
            ledgerState(rows).copy(destination = Destination.DETAIL, selectedId = rows.first().id),
        )
        showLedger(state, wideWidth)
        assertRightOfList(compose.onNodeWithText("실제 결제액"))

        list.performScrollToKey(rows[rows.size / 2].id)
        row(rows.first().id).assertIsNotDisplayed()
        val middleButton = pinnedAddBounds()
        add.tapAndExpect(UiAction.Navigation.Add)

        list.performScrollToKey(rows.last().id)
        row(rows.last().id).assertIsDisplayed()
        assertEquals("The header Add button should stay fixed while scrolling", middleButton, pinnedAddBounds())
        add.tapAndExpect(UiAction.Navigation.Add)

        compose.runOnIdle {
            val form = EntryFormState(EntryDraft(id = "new-entry", createdAt = 0L, date = fuelDate))
            state.value = state.value.copy(destination = Destination.FORM, form = form)
        }
        assertRightOfList(compose.onNodeWithTag("entry-form"))
    }

    @Test fun ledgerExposesNamedTouchTargetsSelectionAndBothDifferenceDirections() {
        val below = ledgerRows(1).single().copy(id = "below", paidOverrideWon = 109_100L)
        val above = below.copy(id = "above", paidOverrideWon = 109_180L)
        val state = mutableStateOf(ledgerState(listOf(below, above)).copy(selectedId = below.id))
        showLedger(state, coverWidth)

        val previous = compose.onNodeWithContentDescription("이전 기간").assertMinimumTouchTarget()
        val next = compose.onNodeWithContentDescription("다음 기간").assertMinimumTouchTarget()
        previous.tapAndExpect(UiAction.Navigation.ShiftPeriod(-1))
        next.tapAndExpect(UiAction.Navigation.ShiftPeriod(1))
        add.assertMinimumTouchTarget()

        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        compose.onNode(tab and hasText("월")).assertIsSelected().assertMinimumTouchTarget()
        compose.onNode(tab and hasText("주")).assertIsNotSelected()
        val rowRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        list.performScrollToKey(below.id)
        row(below.id).assertIsSelected().assert(rowRole).assert(hasText("40원 적게 결제"))
            .assertMinimumTouchTarget()
        list.performScrollToKey(above.id)
        row(above.id).assertIsNotSelected().assert(hasText("40원 더 결제")).assertIsDisplayed()
    }

    @Test fun detailBackRestoresTheRowAndWideningKeepsItsDetail() = withUiViewModels {
        ledger.entries.value = augustExample()
        val model = open()
        runOnMain { repeat(4) { model.onAction(UiAction.Navigation.ShiftPeriod(-1)) } }
        await(model) { it.rows.size == 11 }
        val width = mutableStateOf(coverWidth)
        val fontScale = mutableStateOf(1f)
        compose.setContent {
            TestViewport(width.value, fontScale = fontScale.value) { OilNoteApp(model) }
        }

        val id = "08-10"
        val detail = compose.onNodeWithText("2026년 8월 10일 주유")
        list.performScrollToKey(id)
        val selected = row(id).assertIsDisplayed()
        val position = selected.getUnclippedBoundsInRoot()
        selected.performTouchInput { click() }
        detail.assertIsDisplayed()
        list.assertDoesNotExist()

        compose.onNodeWithText("목록으로").performClick()
        selected.assertIsDisplayed().assertIsSelected().assertIsFocused()
        assertEquals(position, selected.getUnclippedBoundsInRoot())

        selected.performTouchInput { click() }
        compose.runOnIdle { width.value = wideWidth }
        assertRightOfList(detail)

        compose.runOnIdle { fontScale.value = 1.7f }
        detail.assertIsDisplayed()
        list.assertDoesNotExist()
    }

    @Test fun shortFormKeepsFieldsAndActionsReachableWithNamedErrorsAndFocusOrder() = withUiViewModels {
        val model = open()
        runOnMain { model.onAction(UiAction.Navigation.Add) }
        compose.setContent {
            TestViewport(coverWidth, height = 440.dp) { OilNoteApp(model) }
        }

        val volume = compose.onNodeWithContentDescription("주유량, L")
        val price = compose.onNodeWithContentDescription("리터당 단가, 원/L")
        val paid = compose.onNodeWithContentDescription("실제 결제액, 원")
        val save = compose.onNodeWithTag("save-entry")
        save.performScrollTo().assertMinimumTouchTarget()
        compose.onNodeWithText("취소").assertMinimumTouchTarget()
        save.performClick()
        val liveError = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        compose.onNodeWithText("주유량을 입력하세요.", useUnmergedTree = true).assert(liveError)

        volume.assertIsFocused().performImeAction()
        price.assertIsFocused().performImeAction()
        save.assertIsFocused()

        compose.onNodeWithText("결제액 수정").performScrollTo().performClick()
        paid.assertIsFocused()
        price.performScrollTo().performImeAction()
        paid.assertIsFocused().performImeAction()
        save.assertIsFocused()
    }

    private fun showLedger(state: State<OilNoteUiState>, width: Dp) {
        compose.setContent {
            TestViewport(width) {
                key(state.value.rows.size) {
                    OilNoteScreen(state.value, onAction = { actions.add(it) })
                }
            }
        }
    }

    private fun pinnedAddBounds(): DpRect {
        val heading = compose.onNode(isHeading() and hasText("주유 내역"))
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val button = add.assertMinimumTouchTarget().getUnclippedBoundsInRoot()
        val viewport = list.getBoundsInRoot()
        assertTrue(
            "Add should be beside the list heading",
            button.left >= heading.right && button.top < heading.bottom && heading.top < button.bottom,
        )
        assertTrue(
            "Add should be inside the list viewport",
            button.top >= viewport.top && button.bottom <= viewport.bottom,
        )
        return button
    }

    private fun assertRightOfList(node: SemanticsNodeInteraction) {
        val workspace = node.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "The workspace should be right of the visible list",
            list.assertIsDisplayed().getBoundsInRoot().right < workspace.left,
        )
    }

    private fun row(id: String) = compose.onNodeWithTag("entry-" + id)

    private fun ledgerRows(count: Int): List<FuelEntry> = List(count) { index ->
        FuelEntry("record-$index", fuelDate, 60_000L, 181_900L, null, (count - index).toLong())
    }

    private fun ledgerState(rows: List<FuelEntry>) =
        OilNoteUiState(range = period(fuelDate, PeriodUnit.MONTH), load = LedgerLoad.Ready(rows, summarize(rows)))

    private fun SemanticsNodeInteraction.tapAndExpect(expected: UiAction) {
        compose.runOnIdle { actions.clear() }
        performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(expected), actions) }
    }

    private fun SemanticsNodeInteraction.assertMinimumTouchTarget(): SemanticsNodeInteraction {
        val node = assertIsDisplayed().assertHasClickAction().fetchSemanticsNode()
        val minPixels = with(node.layoutInfo.density) { 48.dp.roundToPx() }
        val bounds = node.touchBoundsInRoot
        assertTrue(
            "Expected a touch target of at least 48 × 48 dp, got $bounds",
            bounds.width >= minPixels && bounds.height >= minPixels,
        )
        return this
    }
}

@Composable
private fun TestViewport(
    width: Dp,
    height: Dp = 640.dp,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    DeviceConfigurationOverride(
        DeviceConfigurationOverride.ForcedSize(DpSize(width, height)) then
            DeviceConfigurationOverride.FontScale(fontScale) then
            DeviceConfigurationOverride.LayoutDirection(Ltr),
    ) {
        // Keep the logical width independent of the host's navigation bar or cutout.
        Box(Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            content()
        }
    }
}
