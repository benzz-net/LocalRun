package com.localrun.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Palet warna Dark Matte Editorial (Default).
 * Tanpa efek neon, glow, maupun gradien biru-ungu.
 */
object LocalRunDarkPalette {
    val Background = Color(0xFF111210)
    val Surface = Color(0xFF1B1C19)
    val SurfaceElevated = Color(0xFF232420)
    val SurfaceMuted = Color(0xFF161714)

    val Border = Color(0xFF2A2B27)
    val BorderStrong = Color(0xFF3A3C36)

    val TextPrimary = Color(0xFFF2F2EF)
    val TextSecondary = Color(0xFF9A9B95)
    val TextTertiary = Color(0xFF6E706A)
    val TextOnAccent = Color(0xFF111210)

    // Status kalem (matte)
    val Running = Color(0xFF6B9975)
    val RunningSurface = Color(0xFF19221B)
    val RunningBorder = Color(0xFF2E4032)

    val Error = Color(0xFFC26A63)
    val ErrorSurface = Color(0xFF261A19)
    val ErrorBorder = Color(0xFF472C2A)

    val Warning = Color(0xFFC29E63)
    val WarningSurface = Color(0xFF241F16)
    val WarningBorder = Color(0xFF423725)

    val ConsoleBackground = Color(0xFF0D0E0C)
    val ConsoleStdout = Color(0xFFDADAD3)
    val ConsoleStderr = Color(0xFFD0837C)
    val ConsoleSystem = Color(0xFF8C9286)

    val NavIndicator = Color(0xFF2C2E28)
    val SnackbarBg = Color(0xFF262823)
    val SnackbarFg = Color(0xFFF2F2EF)
}

/**
 * Palet warna Light Matte Editorial.
 * Kertas hangat matte dengan kontras tajam dan aksen monokrom.
 */
object LocalRunLightPalette {
    val Background = Color(0xFFF4F4F0)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceElevated = Color(0xFFEBEBE5)
    val SurfaceMuted = Color(0xFFF8F8F4)

    val Border = Color(0xFFE2E2DC)
    val BorderStrong = Color(0xFFCDCDC5)

    val TextPrimary = Color(0xFF141512)
    val TextSecondary = Color(0xFF62635E)
    val TextTertiary = Color(0xFF82837D)
    val TextOnAccent = Color(0xFFF4F4F0)

    // Status kalem (matte, kontras di background terang)
    val Running = Color(0xFF2F6E3E)
    val RunningSurface = Color(0xFFEAF3EC)
    val RunningBorder = Color(0xFFBFD7C4)

    val Error = Color(0xFFA83B33)
    val ErrorSurface = Color(0xFFF9ECEB)
    val ErrorBorder = Color(0xFFE5C1BE)

    val Warning = Color(0xFF8A651E)
    val WarningSurface = Color(0xFFF7F0E0)
    val WarningBorder = Color(0xFFE0CEA5)

    val ConsoleBackground = Color(0xFFEAEAE3)
    val ConsoleStdout = Color(0xFF1C1D1A)
    val ConsoleStderr = Color(0xFF9E322B)
    val ConsoleSystem = Color(0xFF5C6158)

    val NavIndicator = Color(0xFFE2E2DA)
    val SnackbarBg = Color(0xFF1B1C19)
    val SnackbarFg = Color(0xFFF2F2EF)
}

@Immutable
data class LocalRunExtendedColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val border: Color,
    val borderStrong: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textOnAccent: Color,
    val running: Color,
    val runningSurface: Color,
    val runningBorder: Color,
    val error: Color,
    val errorSurface: Color,
    val errorBorder: Color,
    val warning: Color,
    val warningSurface: Color,
    val warningBorder: Color,
    val consoleBackground: Color,
    val consoleStdout: Color,
    val consoleStderr: Color,
    val consoleSystem: Color,
    val navIndicator: Color,
    val snackbarBg: Color,
    val snackbarFg: Color
)

private val DarkExtendedColors = LocalRunExtendedColors(
    isDark = true,
    background = LocalRunDarkPalette.Background,
    surface = LocalRunDarkPalette.Surface,
    border = LocalRunDarkPalette.Border,
    borderStrong = LocalRunDarkPalette.BorderStrong,
    surfaceElevated = LocalRunDarkPalette.SurfaceElevated,
    surfaceMuted = LocalRunDarkPalette.SurfaceMuted,
    textPrimary = LocalRunDarkPalette.TextPrimary,
    textSecondary = LocalRunDarkPalette.TextSecondary,
    textTertiary = LocalRunDarkPalette.TextTertiary,
    textOnAccent = LocalRunDarkPalette.TextOnAccent,
    running = LocalRunDarkPalette.Running,
    runningSurface = LocalRunDarkPalette.RunningSurface,
    runningBorder = LocalRunDarkPalette.RunningBorder,
    error = LocalRunDarkPalette.Error,
    errorSurface = LocalRunDarkPalette.ErrorSurface,
    errorBorder = LocalRunDarkPalette.ErrorBorder,
    warning = LocalRunDarkPalette.Warning,
    warningSurface = LocalRunDarkPalette.WarningSurface,
    warningBorder = LocalRunDarkPalette.WarningBorder,
    consoleBackground = LocalRunDarkPalette.ConsoleBackground,
    consoleStdout = LocalRunDarkPalette.ConsoleStdout,
    consoleStderr = LocalRunDarkPalette.ConsoleStderr,
    consoleSystem = LocalRunDarkPalette.ConsoleSystem,
    navIndicator = LocalRunDarkPalette.NavIndicator,
    snackbarBg = LocalRunDarkPalette.SnackbarBg,
    snackbarFg = LocalRunDarkPalette.SnackbarFg
)

private val LightExtendedColors = LocalRunExtendedColors(
    isDark = false,
    background = LocalRunLightPalette.Background,
    surface = LocalRunLightPalette.Surface,
    border = LocalRunLightPalette.Border,
    borderStrong = LocalRunLightPalette.BorderStrong,
    surfaceElevated = LocalRunLightPalette.SurfaceElevated,
    surfaceMuted = LocalRunLightPalette.SurfaceMuted,
    textPrimary = LocalRunLightPalette.TextPrimary,
    textSecondary = LocalRunLightPalette.TextSecondary,
    textTertiary = LocalRunLightPalette.TextTertiary,
    textOnAccent = LocalRunLightPalette.TextOnAccent,
    running = LocalRunLightPalette.Running,
    runningSurface = LocalRunLightPalette.RunningSurface,
    runningBorder = LocalRunLightPalette.RunningBorder,
    error = LocalRunLightPalette.Error,
    errorSurface = LocalRunLightPalette.ErrorSurface,
    errorBorder = LocalRunLightPalette.ErrorBorder,
    warning = LocalRunLightPalette.Warning,
    warningSurface = LocalRunLightPalette.WarningSurface,
    warningBorder = LocalRunLightPalette.WarningBorder,
    consoleBackground = LocalRunLightPalette.ConsoleBackground,
    consoleStdout = LocalRunLightPalette.ConsoleStdout,
    consoleStderr = LocalRunLightPalette.ConsoleStderr,
    consoleSystem = LocalRunLightPalette.ConsoleSystem,
    navIndicator = LocalRunLightPalette.NavIndicator,
    snackbarBg = LocalRunLightPalette.SnackbarBg,
    snackbarFg = LocalRunLightPalette.SnackbarFg
)

val LocalExtendedColors = staticCompositionLocalOf { DarkExtendedColors }

/**
 * Tipografi LocalRun.
 *
 * Menggunakan keluarga font sistem sebagai fallback aman agar proyek langsung
 * dapat dikompilasi sebelum file `.ttf` (Space Grotesk, Inter, JetBrains Mono)
 * ditambahkan ke `app/src/main/res/font/`.
 *
 * Saat file font lokal sudah tersedia di `res/font/`, ganti tiga properti berikut
 * menjadi `FontFamily(Font(R.font.space_grotesk_...), ...)` dll.
 */
object LocalRunFonts {
    val Heading: FontFamily = FontFamily.SansSerif
    val Ui: FontFamily = FontFamily.SansSerif
    val Mono: FontFamily = FontFamily.Monospace
}

val LocalRunTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = LocalRunFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = LocalRunFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = LocalRunFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = LocalRunFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.25.sp
    ),
    labelSmall = TextStyle(
        fontFamily = LocalRunFonts.Mono,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp
    )
)

private val LocalRunDarkColorScheme: ColorScheme = darkColorScheme(
    primary = LocalRunDarkPalette.TextPrimary,
    onPrimary = LocalRunDarkPalette.TextOnAccent,
    primaryContainer = LocalRunDarkPalette.SurfaceElevated,
    onPrimaryContainer = LocalRunDarkPalette.TextPrimary,
    secondary = LocalRunDarkPalette.Running,
    onSecondary = LocalRunDarkPalette.TextOnAccent,
    secondaryContainer = LocalRunDarkPalette.RunningSurface,
    onSecondaryContainer = LocalRunDarkPalette.Running,
    tertiary = LocalRunDarkPalette.Warning,
    onTertiary = LocalRunDarkPalette.TextOnAccent,
    tertiaryContainer = LocalRunDarkPalette.WarningSurface,
    onTertiaryContainer = LocalRunDarkPalette.Warning,
    background = LocalRunDarkPalette.Background,
    onBackground = LocalRunDarkPalette.TextPrimary,
    surface = LocalRunDarkPalette.Surface,
    onSurface = LocalRunDarkPalette.TextPrimary,
    surfaceVariant = LocalRunDarkPalette.SurfaceElevated,
    onSurfaceVariant = LocalRunDarkPalette.TextSecondary,
    surfaceContainerLowest = LocalRunDarkPalette.ConsoleBackground,
    surfaceContainerLow = LocalRunDarkPalette.Background,
    surfaceContainer = LocalRunDarkPalette.Surface,
    surfaceContainerHigh = LocalRunDarkPalette.SurfaceElevated,
    surfaceContainerHighest = LocalRunDarkPalette.Border,
    outline = LocalRunDarkPalette.BorderStrong,
    outlineVariant = LocalRunDarkPalette.Border,
    error = LocalRunDarkPalette.Error,
    onError = LocalRunDarkPalette.TextOnAccent,
    errorContainer = LocalRunDarkPalette.ErrorSurface,
    onErrorContainer = LocalRunDarkPalette.Error
)

private val LocalRunLightColorScheme: ColorScheme = lightColorScheme(
    primary = LocalRunLightPalette.TextPrimary,
    onPrimary = LocalRunLightPalette.TextOnAccent,
    primaryContainer = LocalRunLightPalette.SurfaceElevated,
    onPrimaryContainer = LocalRunLightPalette.TextPrimary,
    secondary = LocalRunLightPalette.Running,
    onSecondary = LocalRunLightPalette.TextOnAccent,
    secondaryContainer = LocalRunLightPalette.RunningSurface,
    onSecondaryContainer = LocalRunLightPalette.Running,
    tertiary = LocalRunLightPalette.Warning,
    onTertiary = LocalRunLightPalette.TextOnAccent,
    tertiaryContainer = LocalRunLightPalette.WarningSurface,
    onTertiaryContainer = LocalRunLightPalette.Warning,
    background = LocalRunLightPalette.Background,
    onBackground = LocalRunLightPalette.TextPrimary,
    surface = LocalRunLightPalette.Surface,
    onSurface = LocalRunLightPalette.TextPrimary,
    surfaceVariant = LocalRunLightPalette.SurfaceElevated,
    onSurfaceVariant = LocalRunLightPalette.TextSecondary,
    surfaceContainerLowest = LocalRunLightPalette.ConsoleBackground,
    surfaceContainerLow = LocalRunLightPalette.Background,
    surfaceContainer = LocalRunLightPalette.Surface,
    surfaceContainerHigh = LocalRunLightPalette.SurfaceElevated,
    surfaceContainerHighest = LocalRunLightPalette.Border,
    outline = LocalRunLightPalette.BorderStrong,
    outlineVariant = LocalRunLightPalette.Border,
    error = LocalRunLightPalette.Error,
    onError = LocalRunLightPalette.TextOnAccent,
    errorContainer = LocalRunLightPalette.ErrorSurface,
    onErrorContainer = LocalRunLightPalette.Error
)

private val LocalRunShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp)
)

object LocalRunThemeTokens {
    val colors: LocalRunExtendedColors
        @Composable get() = LocalExtendedColors.current
}

@Composable
fun LocalRunTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val colorScheme = if (darkTheme) LocalRunDarkColorScheme else LocalRunLightColorScheme
    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LocalRunTypography,
            shapes = LocalRunShapes,
            content = content
        )
    }
}
