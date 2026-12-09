package kr.oilnote.app.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.BigInteger
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Ink = Color(0xff182e28)
internal val Muted = Color(0xff50685f)
internal val Green = Color(0xff125443)
internal val DarkGreen = Color(0xff113f35)
internal val Tint = Color(0xffe3f0e8)
internal val Line = Color(0xffced9d2)
internal val Backdrop = Color(0xfff3f5ef)
internal val Warning = Color(0xff863b13)
internal val WarmTint = Color(0xfffff5e7)
internal val WarmLine = Color(0xffdec29d)

private val colors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Tint,
    onPrimaryContainer = DarkGreen,
    secondary = Muted,
    secondaryContainer = Tint,
    onSecondaryContainer = Ink,
    background = Backdrop,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Muted,
    outline = Color(0xff81958a),
    outlineVariant = Line,
    error = Warning,
)

@Composable
internal fun OilNoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
internal fun PrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

private val longDate = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN)
private val shortDate = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

internal fun dayLabel(date: LocalDate, year: Boolean = false): String =
    date.format(if (year) longDate else shortDate)

internal fun won(value: Number): String = integer(value) + "원"
internal fun integer(value: Number): String = NumberFormat.getIntegerInstance(Locale.KOREAN).format(value)

internal fun liters(value: Long): String = liters(BigInteger.valueOf(value))
internal fun liters(value: BigInteger): String = decimal(BigDecimal(value, 3), 3) + "L"
internal fun price(value: Long): String = decimal(BigDecimal.valueOf(value, 2), 2) + "원/L"

private fun decimal(value: BigDecimal, places: Int): String =
    NumberFormat.getNumberInstance(Locale.KOREAN).apply { maximumFractionDigits = places }.format(value)

internal fun differenceLabel(difference: Long): String = when {
    difference < 0 -> won(-difference) + " 적게 결제"
    difference > 0 -> won(difference) + " 더 결제"
    else -> "계산 금액과 일치"
}
