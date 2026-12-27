package app.oryvexdt.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp

// Unified flat solid Oryvex DriveTunnel VPN palette (matches Android & iOS, zero gradients)
val OryvexDarkColors = darkColorScheme(
    primary = Color(0xFF0EA5E9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0C3654),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF0F3A2B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Color(0xFFCBD5E1),
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = Color(0xFF1E293B),
    onTertiaryContainer = Color(0xFFF1F5F9),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF2E1218),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF090E16),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0D1420),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF182334),
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainerLow = Color(0xFF0D1420),
    surfaceContainer = Color(0xFF121B29),
    surfaceContainerHigh = Color(0xFF182334),
    surfaceContainerHighest = Color(0xFF1E2C41),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF233248),
)

val OryvexLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF059669),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCFCE7),
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = Color(0xFF334155),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2E8F0),
    onTertiaryContainer = Color(0xFF0F172A),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF1E293B),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF2F7),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFFCBD5E1),
)

val WarningAmber = Color(0xFFF59E0B)
val WarningAmberContainerDark = Color(0xFF33250A)
val WarningAmberContainerLight = Color(0xFFFEF3C7)
val WarningAmberTextDark = Color(0xFFFEF3C7)
val WarningAmberTextLight = Color(0xFF78350F)

val InterFontFamily: FontFamily = FontFamily(
    Font(resource = "fonts/Inter.ttf", weight = FontWeight.Normal),
    Font(resource = "fonts/Inter.ttf", weight = FontWeight.Medium),
    Font(resource = "fonts/Inter.ttf", weight = FontWeight.SemiBold),
    Font(resource = "fonts/Inter.ttf", weight = FontWeight.Bold),
)

val MonoFontFamily: FontFamily = FontFamily(
    Font(resource = "fonts/JetBrainsMono.ttf", weight = FontWeight.Normal),
    Font(resource = "fonts/JetBrainsMono.ttf", weight = FontWeight.SemiBold),
)

val OryvexTypography = Typography(
    headlineLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun OryvexDesktopTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) OryvexDarkColors else OryvexLightColors,
        typography = OryvexTypography,
        content = content,
    )
}

@Composable
fun oryvexTextFieldColors(): TextFieldColors {
    val c = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.onSurface,
        unfocusedTextColor = c.onSurface,
        disabledTextColor = c.onSurfaceVariant,
        cursorColor = c.primary,
        focusedBorderColor = c.primary,
        unfocusedBorderColor = c.outline,
        focusedLabelColor = c.primary,
        unfocusedLabelColor = c.onSurfaceVariant,
        focusedPlaceholderColor = c.onSurfaceVariant,
        unfocusedPlaceholderColor = c.onSurfaceVariant,
        focusedContainerColor = c.surfaceContainerLow,
        unfocusedContainerColor = c.surfaceContainerLow,
    )
}
