package kr.oilnote.app.ui.entry

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryDraftTest {
    private val draft = EntryDraft("draft", 123, LocalDate.of(2026, 9, 1))

    @Test fun calculatesAtTheEndAndLeavesAnUnfinishedDecimalUncalculated() {
        val typed = draft.withText(EntryField.VOLUME, DraftText("32.475"))
            .withText(EntryField.PRICE, DraftText("1,820"))
        assertEquals(59_105L, typed.evaluate().calculated)
        val unfinished = typed.withText(EntryField.VOLUME, DraftText("32."))
        assertNull(unfinished.evaluate().calculated)
        assertTrue(EntryField.VOLUME in unfinished.evaluate().errors)
    }

    @Test fun aSpecifiedAmountSurvivesChangesUntilLinkingIsChosen() {
        val typed = draft.withText(EntryField.VOLUME, DraftText("60"))
            .withText(EntryField.PRICE, DraftText("1819"))
        assertEquals(109_140L, typed.evaluate().calculated)
        val specified = typed.specifyPayment("109,100")
            .withText(EntryField.VOLUME, DraftText("59"))
        assertEquals(107_321L, specified.evaluate().calculated)
        assertEquals(109_100L, specified.evaluate().actual)
        assertEquals(107_321L, specified.linkPayment().evaluate().actual)
        assertNull(specified.linkPayment().evaluate().entry?.paidOverrideWon)
    }

    @Test fun zeroAndAnEqualAmountRemainExplicitOverrides() {
        val typed = draft.withText(EntryField.VOLUME, DraftText("60"))
            .withText(EntryField.PRICE, DraftText("1819"))
        assertEquals(0L, typed.specifyPayment("0").evaluate().entry?.paidOverrideWon)
        assertEquals(109_140L, typed.specifyPayment("109,140").evaluate().entry?.paidOverrideWon)
    }

    @Test fun impossibleCalculatedAmountsAreReportedOnThePriceField() {
        val typed = draft.withText(EntryField.VOLUME, DraftText("9223372036854775.807"))
            .withText(EntryField.PRICE, DraftText("92233720368547758.07"))
        assertNull(typed.evaluate().entry)
        assertTrue(EntryField.PRICE in typed.evaluate().errors)
    }

    @Test fun aCursorOnlyChangeDoesNotMarkAnUnchangedDraftDirty() {
        val text = draft.copy(volume = DraftText("32.", 3, 3))
            .withText(EntryField.VOLUME, DraftText("32.", 1, 2))
        assertEquals(DraftText("32.", 1, 2), text.volume)
        assertEquals(false, text.dirty)
    }
}
