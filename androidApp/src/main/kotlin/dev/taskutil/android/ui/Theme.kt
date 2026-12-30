package dev.taskutil.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.android.R

/**
 * Gray 100 dark-theme tokens.
 */
object UiTokens {
    // Surfaces & Layers
    val Background = Color(0xFF161616)
    val BackgroundHover = Color(0xFF262626)
    val Layer01 = Color(0xFF262626)
    val Layer02 = Color(0xFF393939)
    val Layer03 = Color(0xFF525252)
    val LayerHover = Color(0xFF353535)
    val LayerActive = Color(0xFF4C4C4C)

    // Fields
    val Field = Color(0xFF262626)
    val FieldHover = Color(0xFF353535)

    // Borders
    val BorderSubtle = Color(0xFF393939)
    val BorderStrong = Color(0xFF8D8D8D)
    val BorderInverse = Color(0xFFFFFFFF)

    // Text
    val TextPrimary = Color(0xFFF4F4F4)
    val TextSecondary = Color(0xFFC6C6C6)
    val TextPlaceholder = Color(0xFF6F6F6F)
    val TextHelper = Color(0xFF6F6F6F)
    val TextOnColor = Color(0xFFFFFFFF)

    // Interactive
    val Interactive = Color(0xFF0F62FE)
    val InteractiveHover = Color(0xFF0353E9)
    val InteractiveActive = Color(0xFF002D9C)
    val InteractiveOnDark = Color(0xFF4589FF)
    val Focus = Color(0xFF0F62FE)

    // Support & Semantic Surfaces
    val SupportError = Color(0xFFDA1E28)
    val ErrorSurface = Color(0xFF3B1114)
    val ErrorText = Color(0xFFFF8389)

    val SupportSuccess = Color(0xFF24A148)
    val SuccessSurface = Color(0xFF0E2E1A)
    val SuccessText = Color(0xFF42BE65)

    val SupportWarning = Color(0xFFF1C21B)
    val WarningSurface = Color(0xFF332908)
    val WarningText = Color(0xFFF1C21B)

    val SupportInfo = Color(0xFF0043CE)
    val InfoSurface = Color(0xFF0D1F45)
    val InfoText = Color(0xFF78A9FF)

    // Spacing (Ui 2x grid)
    val Spacing01 = 2.dp
    val Spacing02 = 4.dp
    val Spacing03 = 8.dp
    val Spacing04 = 12.dp
    val Spacing05 = 16.dp
    val Spacing06 = 24.dp
    val Spacing07 = 32.dp
    val Spacing08 = 40.dp
    val Spacing09 = 48.dp

    // Stroke & Accent widths
    val BorderWidth = 1.dp
    val AccentBarWidth = 3.dp
    val BannerAccentBarWidth = 4.dp
}

val iAWriterQuattroFontFamily = FontFamily(
    Font(R.font.ia_writer_quattro_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.ia_writer_quattro_regular, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.ia_writer_quattro_regular, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.ia_writer_quattro_regular, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.ia_writer_quattro_italic, FontWeight.Normal, FontStyle.Italic)
)

val BlexMonoNerdFontFamily = FontFamily(
    Font(R.font.blex_mono_nerd_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.blex_mono_nerd_regular, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.blex_mono_nerd_regular, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.blex_mono_nerd_regular, FontWeight.Bold, FontStyle.Normal)
)

val UiMonoStyle = TextStyle(
    fontFamily = BlexMonoNerdFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 15.sp,
    letterSpacing = 0.2.sp,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

val UiNerdIconStyle = TextStyle(
    fontFamily = BlexMonoNerdFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 16.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

val UiTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    bodySmall = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.32.sp
    ),
    labelSmall = TextStyle(
        fontFamily = iAWriterQuattroFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    )
)

val UiShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

private val UiDarkColors = darkColorScheme(
    primary = UiTokens.Interactive,
    onPrimary = UiTokens.TextOnColor,
    primaryContainer = UiTokens.InfoSurface,
    onPrimaryContainer = UiTokens.InteractiveOnDark,
    secondary = UiTokens.InteractiveOnDark,
    onSecondary = UiTokens.TextOnColor,
    secondaryContainer = UiTokens.Layer02,
    onSecondaryContainer = UiTokens.TextPrimary,
    tertiary = UiTokens.WarningText,
    onTertiary = UiTokens.Background,
    tertiaryContainer = UiTokens.WarningSurface,
    onTertiaryContainer = UiTokens.WarningText,
    background = UiTokens.Background,
    onBackground = UiTokens.TextPrimary,
    surface = UiTokens.Layer01,
    onSurface = UiTokens.TextPrimary,
    surfaceVariant = UiTokens.Layer02,
    onSurfaceVariant = UiTokens.TextSecondary,
    surfaceContainerLowest = UiTokens.Background,
    surfaceContainerLow = UiTokens.Layer01,
    surfaceContainer = UiTokens.Layer02,
    surfaceContainerHigh = UiTokens.Layer03,
    surfaceContainerHighest = UiTokens.Layer03,
    outline = UiTokens.BorderStrong,
    outlineVariant = UiTokens.BorderSubtle,
    error = UiTokens.SupportError,
    onError = UiTokens.TextOnColor,
    errorContainer = UiTokens.ErrorSurface,
    onErrorContainer = UiTokens.ErrorText
)

private val UiLightColors = lightColorScheme(
    primary = UiTokens.Interactive,
    onPrimary = UiTokens.TextOnColor,
    primaryContainer = Color(0xFFD0E2FF),
    onPrimaryContainer = Color(0xFF001D6C),
    secondary = Color(0xFF393939),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E0E0),
    onSecondaryContainer = Color(0xFF161616),
    tertiary = Color(0xFF0043CE),
    onTertiary = Color.White,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF161616),
    surface = Color(0xFFF4F4F4),
    onSurface = Color(0xFF161616),
    surfaceVariant = Color(0xFFE0E0E0),
    onSurfaceVariant = Color(0xFF525252),
    outline = Color(0xFF8D8D8D),
    outlineVariant = Color(0xFFE0E0E0),
    error = UiTokens.SupportError,
    onError = Color.White,
    errorContainer = Color(0xFFFFD7D9),
    onErrorContainer = Color(0xFF750E13)
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun TaskUtilTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Gray 100 Dark-first: never override with Material You dynamic colors.
    MaterialTheme(
        colorScheme = UiDarkColors,
        typography = UiTypography,
        shapes = UiShapes,
        content = content
    )
}

fun parseHexColor(hex: String?, fallback: Color = UiTokens.Interactive): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        val cleaned = hex.trim().removePrefix("#")
        val value = cleaned.toLong(16)
        when (cleaned.length) {
            6 -> Color((0xFF000000L or value).toInt())
            8 -> Color(value.toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}
