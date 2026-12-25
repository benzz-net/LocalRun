package com.localrun.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
 * Palet warna dark matte editorial untuk LocalRun.
 * Tanpa efek neon, glow, maupun gradien ungu-biru.
 */
object LocalRunPalette {
    val Background = Color(0xFF111210)
    val Surface = Color(0xFF1B1C19)
    val SurfaceElevated = Color(0xFF232520)
    val SurfaceMuted = Color(0xFF161714)

    val Border = Color(0xFF2A2C27)
    val BorderStrong = Color(0xFF3A3D36)

    val TextPrimary = Color(0xFFECECE8)
    val TextSecondary = Color(0xFFA0A198)
    val TextTertiary = Color(0xFF6F7169)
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
}

@Immutable
data class LocalRunExtendedColors(
    val border: Color = LocalRunPalette.Border,
    val borderStrong: Color = LocalRunPalette.BorderStrong,
    val surfaceElevated: Color = LocalRunPalette.SurfaceElevated,
    val surfaceMuted: Color = LocalRunPalette.SurfaceMuted,
    val textSecondary: Color = LocalRunPalette.TextSecondary,
    val textTertiary: Color = LocalRunPalette.TextTertiary,
    val running: Color = LocalRunPalette.Running,
    val runningSurface: Color = LocalRunPalette.RunningSurface,
    val runningBorder: Color = LocalRunPalette.RunningBorder,
    val warning: Color = LocalRunPalette.Warning,
    val warningSurface: Color = LocalRunPalette.WarningSurface,
    val warningBorder: Color = LocalRunPalette.WarningBorder,
    val errorSurface: Color = LocalRunPalette.ErrorSurface,
    val errorBorder: Color = LocalRunPalette.ErrorBorder,
    val consoleBackground: Color = LocalRunPalette.ConsoleBackground,
    val consoleStdout: Color = LocalRunPalette.ConsoleStdout,
    val consoleStderr: Color = LocalRunPalette.ConsoleStderr,
    val consoleSystem: Color = LocalRunPalette.ConsoleSystem
)

val LocalExtendedColors = staticCompositionLocalOf { LocalRunExtendedColors() }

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
        letterSpacing = (-0.5).sp,
        color = LocalRunPalette.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = LocalRunFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = LocalRunPalette.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = LocalRunFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
        color = LocalRunPalette.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
        color = LocalRunPalette.TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
        color = LocalRunPalette.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = LocalRunPalette.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        color = LocalRunPalette.TextSecondary
    ),
    bodySmall = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = LocalRunPalette.TextTertiary
    ),
    labelLarge = TextStyle(
        fontFamily = LocalRunFonts.Ui,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
        color = LocalRunPalette.TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = LocalRunFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
        color = LocalRunPalette.TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = LocalRunFonts.Mono,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        color = LocalRunPalette.TextTertiary
    )
)

private val LocalRunColorScheme: ColorScheme = darkColorScheme(
    primary = LocalRunPalette.TextPrimary,
    onPrimary = LocalRunPalette.TextOnAccent,
    primaryContainer = LocalRunPalette.SurfaceElevated,
    onPrimaryContainer = LocalRunPalette.TextPrimary,
    secondary = LocalRunPalette.Running,
    onSecondary = LocalRunPalette.TextOnAccent,
    secondaryContainer = LocalRunPalette.RunningSurface,
    onSecondaryContainer = LocalRunPalette.Running,
    tertiary = LocalRunPalette.Warning,
    onTertiary = LocalRunPalette.TextOnAccent,
    tertiaryContainer = LocalRunPalette.WarningSurface,
    onTertiaryContainer = LocalRunPalette.Warning,
    background = LocalRunPalette.Background,
    onBackground = LocalRunPalette.TextPrimary,
    surface = LocalRunPalette.Surface,
    onSurface = LocalRunPalette.TextPrimary,
    surfaceVariant = LocalRunPalette.SurfaceElevated,
    onSurfaceVariant = LocalRunPalette.TextSecondary,
    surfaceContainerLowest = LocalRunPalette.ConsoleBackground,
    surfaceContainerLow = LocalRunPalette.Background,
    surfaceContainer = LocalRunPalette.Surface,
    surfaceContainerHigh = LocalRunPalette.SurfaceElevated,
    surfaceContainerHighest = LocalRunPalette.Border,
    outline = LocalRunPalette.BorderStrong,
    outlineVariant = LocalRunPalette.Border,
    error = LocalRunPalette.Error,
    onError = LocalRunPalette.TextOnAccent,
    errorContainer = LocalRunPalette.ErrorSurface,
    onErrorContainer = LocalRunPalette.Error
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
fun LocalRunTheme(content: @Composable () -> Unit) {
    val extendedColors = LocalRunExtendedColors()
    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = LocalRunColorScheme,
            typography = LocalRunTypography,
            shapes = LocalRunShapes,
            content = content
        )
    }
}
