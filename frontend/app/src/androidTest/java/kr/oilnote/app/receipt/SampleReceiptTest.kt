package kr.oilnote.app.receipt

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import kr.oilnote.app.ui.UiAction
import kr.oilnote.app.ui.await
import kr.oilnote.app.ui.entry.PaymentMode
import kr.oilnote.app.ui.receipt.ReceiptStage
import kr.oilnote.app.ui.runOnMain
import kr.oilnote.app.ui.withUiViewModels
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class SampleReceiptTest {
    // Keep private photos out of both APKs. Stage 영수증[2..6] in the debug app's
    // files/sample1.jpg through files/sample6.jpg with adb run-as, in filename order.
    @Test
    fun readsLocalFuelReceiptsIntoReviewFields() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = KoreanReceiptReader(context)
        val samples = (1..6).map { File(context.filesDir, "sample$it.jpg") }
        assumeTrue("Local receipt photos are optional", samples.any { it.exists() })
        val expected = listOf(
            listOf("33.58", "1489", "50000"),
            listOf("33.37", "1768", "59000"),
            listOf("23.166", "1295", "30000"),
            listOf("63.126", "1299", "82000"),
            listOf("45.272", "1988", "90000"),
            listOf("13.601", "1669", "22700"),
        )
        samples.forEachIndexed { index, file ->
            withUiViewModels {
                camera.candidates = runBlocking { reader.read(Uri.fromFile(file)) }
                val model = open()
                runOnMain { model.onAction(UiAction.Navigation.Add) }
                finishCapture(model)
                val draft = await(model) { it.form?.receipt?.stage == ReceiptStage.REVIEW }.form!!.draft
                assertEquals(file.name, expected[index], listOf(draft.volume.text, draft.price.text, draft.paid.text))
                assertEquals(PaymentMode.SPECIFIED, draft.paymentMode)
                assertEquals(0, ledger.createCalls)
            }
        }
    }
}
