package kr.oilnote.app.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KoreanReceiptReaderTest {
    @Test
    fun readsGeneratedKoreanReceiptWithTheBundledModelInAirplaneMode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = context.contentResolver
        assertEquals(
            "Enable airplane mode on the test device before running bundled OCR.",
            1,
            Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0),
        )
        val wifiState = Settings.Global.getInt(resolver, Settings.Global.WIFI_ON, -1)
        // Android persists state 3 when airplane mode turns Wi-Fi off.
        assertTrue(
            "Turn Wi-Fi off on the test device before running bundled OCR.",
            wifiState == 0 || wifiState == 3,
        )

        val files = ReceiptFiles(context)
        val uri = files.create()
        try {
            val bitmap = drawReceipt()
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output))
                }
            } finally {
                bitmap.recycle()
            }

            val candidates = withTimeout(60_000) { KoreanReceiptReader(context).read(uri) }

            assertEquals(
                ReceiptCandidates(LocalDate.of(2026, 9, 1), 60_000L, 181_900L, 109_100L),
                candidates,
            )
        } finally {
            files.discard(uri)
        }
    }

    private fun drawReceipt(): Bitmap {
        val bitmap = Bitmap.createBitmap(1_080, 660, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textLocale = Locale.KOREAN
            textSize = 60f
        }
        canvas.drawText("주유 영수증", 70f, 95f, paint)
        val rows = listOf(
            "거래일자" to "2026-09-01",
            "주유량" to "60.000 L",
            "단가" to "1,819 원/L",
            "승인금액" to "109,100 원",
        )
        rows.forEachIndexed { index, (label, value) ->
            val y = 218f + index * 115f
            canvas.drawText(label, 70f, y, paint)
            canvas.drawText(value, 475f, y, paint)
        }
        return bitmap
    }
}
