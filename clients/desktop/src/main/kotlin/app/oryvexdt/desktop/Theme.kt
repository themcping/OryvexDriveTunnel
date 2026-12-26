package app.oryvexdt.desktop

import androidx.compose.material3.MaterialTheme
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

// Flat solid Oryvex DriveTunnel palette (zero gradients)
val OryvexDarkColors = darkColorScheme(
    primary = Color(0xFF0EA5E9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0C263B),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF0C2B25),
    onSecondaryContainer = Color(0xFFD1FAE5),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF2E1218),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF090E16),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0D1420),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF121B29),
    onSurfaceVariant = Color(0xFF8496AE),
    surfaceContainerLow = Color(0xFF0D1420),
    surfaceContainer = Color(0xFF121B29),
    surfaceContainerHigh = Color(0xFF182334),
    outline = Color(0xFF324663),
    outlineVariant = Color(0xFF233248),
)

val OryvexLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF059669),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF065F46),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F5F9),
    outline = Color(0xFFBCC9DA),
    outlineVariant = Color(0xFFD8E1EC),
)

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
    headlineMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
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
