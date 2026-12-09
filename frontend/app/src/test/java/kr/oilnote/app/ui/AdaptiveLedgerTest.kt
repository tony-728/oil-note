package kr.oilnote.app.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLedgerTest {
    @Test fun twoPanesRequireEnoughUsableRoomForBothSidesAndTheirContent() {
        assertFalse(useTwoPanes(679.dp, 320.dp, 320.dp, true))
        assertTrue(useTwoPanes(680.dp, 320.dp, 320.dp, true))
        assertFalse(useTwoPanes(720.dp, 319.dp, 360.dp, true))
        assertFalse(useTwoPanes(720.dp, 360.dp, 319.dp, true))
        assertFalse(useTwoPanes(820.dp, 380.dp, 380.dp, false))
    }
}
