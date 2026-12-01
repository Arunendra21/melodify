package app.melodify.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Brand colors. Iris is the main accent, Coral the warm counterpart used in gradients and highlights. */
object Brand {
    val Iris = Color(0xFF7C5CFF)
    val IrisLight = Color(0xFFA996FF)
    val IrisDeep = Color(0xFF4B32C8)
    val Coral = Color(0xFFFF7A59)
    val Mint = Color(0xFF3DD6A5)
    val Amber = Color(0xFFFFB547)
    val Danger = Color(0xFFFF5470)

    val Ink = Color(0xFF0D0D12)
    val InkRaised = Color(0xFF16161E)
    val InkHigh = Color(0xFF1F1F2A)
    val InkLine = Color(0xFF2A2A37)
    val Paper = Color(0xFFF8F6F2)
    val PaperRaised = Color(0xFFFFFFFF)
    val PaperHigh = Color(0xFFEFECE6)
    val PaperLine = Color(0xFFE2DED6)
}

private val DarkScheme = darkColorScheme(
    primary = Brand.IrisLight,
    onPrimary = Color(0xFF14082F),
    primaryContainer = Brand.IrisDeep,
    onPrimaryContainer = Color(0xFFE8E2FF),
    secondary = Brand.Coral,
    onSecondary = Color(0xFF2E0B00),
    secondaryContainer = Color(0xFF5A2414),
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = Brand.Mint,
    background = Brand.Ink,
    onBackground = Color(0xFFECEBF2),
    surface = Brand.Ink,
    onSurface = Color(0xFFECEBF2),
    surfaceVariant = Brand.InkHigh,
    onSurfaceVariant = Color(0xFFA6A4B5),
    surfaceContainerLowest = Color(0xFF09090D),
    surfaceContainerLow = Brand.InkRaised,
    surfaceContainer = Brand.InkRaised,
    surfaceContainerHigh = Brand.InkHigh,
    surfaceContainerHighest = Color(0xFF272734),
    outline = Color(0xFF4A4858),
    outlineVariant = Brand.InkLine,
    error = Brand.Danger,
)

private val LightScheme = lightColorScheme(
    primary = Brand.IrisDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E0FF),
    onPrimaryContainer = Color(0xFF1C0B66),
    secondary = Color(0xFFC94A2A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDD2),
    onSecondaryContainer = Color(0xFF3B0D00),
    tertiary = Color(0xFF0E8F6B),
    background = Brand.Paper,
    onBackground = Color(0xFF1A1820),
    surface = Brand.Paper,
    onSurface = Color(0xFF1A1820),
    surfaceVariant = Brand.PaperHigh,
    onSurfaceVariant = Color(0xFF5E5A68),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Brand.PaperRaised,
    surfaceContainer = Brand.PaperRaised,
    surfaceContainerHigh = Brand.PaperHigh,
    surfaceContainerHighest = Color(0xFFE6E2DA),
    outline = Color(0xFF8F8A98),
    outlineVariant = Brand.PaperLine,
    error = Color(0xFFC9234A),
)

private val Sans = FontFamily.SansSerif

val MelodifyType = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Black, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.8.sp),
)

val MelodifyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Spacing scale used everywhere, so screens line up. */
@Immutable
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val gutter = 16.dp
}

@Immutable
data class Extra(val isDark: Boolean, val success: Color, val warning: Color, val danger: Color)

val LocalExtra = staticCompositionLocalOf { Extra(true, Brand.Mint, Brand.Amber, Brand.Danger) }

@Composable
fun MelodifyTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    pureBlack: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val ctx = LocalContext.current
    var scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    if (dark && pureBlack) {
        scheme = scheme.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black)
    }
    val extra = if (dark) Extra(true, Brand.Mint, Brand.Amber, Brand.Danger)
    else Extra(false, Color(0xFF0E8F6B), Color(0xFFB86E00), Color(0xFFC9234A))
    androidx.compose.runtime.CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = scheme, typography = MelodifyType, shapes = MelodifyShapes, content = content)
    }
}
