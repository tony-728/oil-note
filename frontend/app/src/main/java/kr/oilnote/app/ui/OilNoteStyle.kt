package kr.oilnote.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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

private val lightColors = lightColorScheme(
    primary = Color(0xff125443),
    onPrimary = Color.White,
    primaryContainer = Color(0xffe3f0e8),
    onPrimaryContainer = Color(0xff113f35),
    secondary = Color(0xff50685f),
    secondaryContainer = Color(0xffe3f0e8),
    onSecondaryContainer = Color(0xff182e28),
    tertiary = Color(0xff863b13),
    tertiaryContainer = Color(0xfffff5e7),
    onTertiaryContainer = Color(0xff57280e),
    background = Color(0xfff3f5ef),
    onBackground = Color(0xff182e28),
    surface = Color.White,
    onSurface = Color(0xff182e28),
    surfaceVariant = Color(0xffe0e8df),
    onSurfaceVariant = Color(0xff50685f),
    surfaceContainerLow = Color(0xfff3f5ef),
    surfaceContainer = Color(0xffe7eee8),
    surfaceContainerHigh = Color(0xffe0e8df),
    inverseSurface = Color(0xff113f35),
    inverseOnSurface = Color(0xfff7fff9),
    outline = Color(0xff81958a),
    outlineVariant = Color(0xffced9d2),
    error = Color(0xff863b13),
    errorContainer = Color(0xffffe0d4),
    onErrorContainer = Color(0xff591e0b),
)

private val darkColors = darkColorScheme(
    primary = Color(0xff9ed5c1),
    onPrimary = Color(0xff0b382d),
    primaryContainer = Color(0xff184e3f),
    onPrimaryContainer = Color(0xffd0f0e2),
    secondary = Color(0xffbfcec7),
    secondaryContainer = Color(0xff273a32),
    onSecondaryContainer = Color(0xffd0f0e2),
    tertiary = Color(0xfff8c28e),
    tertiaryContainer = Color(0xff412c1c),
    onTertiaryContainer = Color(0xfffbddc0),
    background = Color(0xff111c18),
    onBackground = Color(0xffe7f1eb),
    surface = Color(0xff172520),
    onSurface = Color(0xffe7f1eb),
    surfaceVariant = Color(0xff273a32),
    onSurfaceVariant = Color(0xffbfcec7),
    surfaceContainerLow = Color(0xff182821),
    surfaceContainer = Color(0xff1e3028),
    surfaceContainerHigh = Color(0xff273a32),
    inverseSurface = Color(0xff204436),
    inverseOnSurface = Color(0xffedf7f1),
    outline = Color(0xff8da59a),
    outlineVariant = Color(0xff52675d),
    error = Color(0xffffb4a4),
    onError = Color(0xff5d1c11),
    errorContainer = Color(0xff6d2915),
    onErrorContainer = Color(0xffffe0d4),
)

internal fun oilNoteColorScheme(darkTheme: Boolean): ColorScheme = if (darkTheme) darkColors else lightColors

@Composable
internal fun OilNoteTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = oilNoteColorScheme(darkTheme)
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
    }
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
