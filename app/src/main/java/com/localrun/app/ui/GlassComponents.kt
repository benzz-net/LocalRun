package com.localrun.app.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/**
 * State Haze untuk lapisan latar belakang ambient (sumber blur bagi `GlassCard`).
 */
val LocalBackgroundHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * State Haze untuk lapisan konten yang bisa di-scroll (sumber blur bagi `GlassBar`
 * mengambang seperti header dan floating bottom navigation bar).
 */
val LocalContentHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Hardware backdrop blur (`RenderEffect`) hanya didukung secara mulus pada Android 12+ (API 31).
 * Pada perangkat lebih lama (< API 31), komponen kaca memakai fallback semi-transparan ringan
 * tanpa blur berat agar tetap lancar dan aman dari crash.
 */
val isHardwareBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Latar belakang utama matte/monochrome dengan gradasi radial lembut (tanpa warna neon/norak)
 * agar efek frosted glass dan pantulan tepi kaca pada kartu terlihat jelas di Dark maupun Light Mode.
 */
@Composable
fun GlassAmbientBackground(
    modifier: Modifier = Modifier
) {
    val extended = LocalRunThemeTokens.colors
    val isDark = extended.isDark

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(extended.background)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val maxDim = maxOf(w, h)

            if (isDark) {
                // Dark Mode: gradasi obsidian/charcoal dengan blob slate & warm-stone halus
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF131517),
                            Color(0xFF0D0E0D),
                            Color(0xFF111210)
                        )
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF333942).copy(alpha = 0.58f),
                            Color(0xFF1E2228).copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.14f, h * 0.10f),
                        radius = maxDim * 0.56f
                    ),
                    center = Offset(w * 0.14f, h * 0.10f),
                    radius = maxDim * 0.56f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF3B3630).copy(alpha = 0.50f),
                            Color(0xFF23201C).copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.90f, h * 0.36f),
                        radius = maxDim * 0.52f
                    ),
                    center = Offset(w * 0.90f, h * 0.36f),
                    radius = maxDim * 0.52f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF24302A).copy(alpha = 0.48f),
                            Color(0xFF161D1A).copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.18f, h * 0.72f),
                        radius = maxDim * 0.50f
                    ),
                    center = Offset(w * 0.18f, h * 0.72f),
                    radius = maxDim * 0.50f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF2C3035).copy(alpha = 0.42f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.84f, h * 0.90f),
                        radius = maxDim * 0.48f
                    ),
                    center = Offset(w * 0.84f, h * 0.90f),
                    radius = maxDim * 0.48f
                )
            } else {
                // Light Mode: putih/alabaster bersih dengan blob abu-abu mist & stone lembut
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFF5F5F7),
                            Color(0xFFECEEF1),
                            Color(0xFFF1F1EE)
                        )
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.95f),
                            Color(0xFFFFFFFF).copy(alpha = 0.30f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.12f, h * 0.08f),
                        radius = maxDim * 0.56f
                    ),
                    center = Offset(w * 0.12f, h * 0.08f),
                    radius = maxDim * 0.56f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFC9D0DA).copy(alpha = 0.65f),
                            Color(0xFFDCE1E8).copy(alpha = 0.25f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.92f, h * 0.26f),
                        radius = maxDim * 0.52f
                    ),
                    center = Offset(w * 0.92f, h * 0.26f),
                    radius = maxDim * 0.52f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFDDD8CF).copy(alpha = 0.58f),
                            Color(0xFFE9E6E0).copy(alpha = 0.20f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.14f, h * 0.68f),
                        radius = maxDim * 0.50f
                    ),
                    center = Offset(w * 0.14f, h * 0.68f),
                    radius = maxDim * 0.50f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFC9D8CE).copy(alpha = 0.52f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.82f, h * 0.90f),
                        radius = maxDim * 0.48f
                    ),
                    center = Offset(w * 0.82f, h * 0.90f),
                    radius = maxDim * 0.48f
                )
            }
        }
    }
}

/**
 * Border kilau gradasi halus (specular rim) dari sudut kiri atas ke kanan bawah
 * menyerupai pantulan tepi kaca pada Liquid Glass.
 */
@Composable
fun glassBorderBrush(
    isDark: Boolean,
    accentColor: Color? = null
): Brush {
    val extended = LocalRunThemeTokens.colors
    val topLeft = if (accentColor != null) {
        lerp(extended.glassBorderTop, accentColor.copy(alpha = if (isDark) 0.58f else 0.52f), 0.55f)
    } else {
        extended.glassBorderTop
    }
    val mid = if (accentColor != null) {
        accentColor.copy(alpha = if (isDark) 0.18f else 0.16f)
    } else {
        if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.40f)
    }
    val lowerMid = if (isDark) {
        Color.White.copy(alpha = 0.03f)
    } else {
        Color(0xFF141517).copy(alpha = 0.06f)
    }
    val bottomRight = if (accentColor != null) {
        lerp(extended.glassBorderBottom, accentColor.copy(alpha = if (isDark) 0.34f else 0.28f), 0.45f)
    } else {
        extended.glassBorderBottom
    }

    return remember(topLeft, mid, lowerMid, bottomRight) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to topLeft,
                0.35f to mid,
                0.68f to lowerMid,
                1.0f to bottomRight
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }
}

/**
 * Membuat `HazeStyle` seimbang untuk kartu maupun floating bar, lengkap dengan
 * `fallbackTint` ringan bagi perangkat di bawah Android 12.
 */
private fun buildGlassHazeStyle(
    backgroundColor: Color,
    tintColor: Color,
    fallbackColor: Color,
    blurRadius: Dp,
    noiseFactor: Float
): HazeStyle {
    return HazeStyle(
        backgroundColor = backgroundColor,
        tint = HazeTint(tintColor),
        blurRadius = blurRadius,
        noiseFactor = noiseFactor,
        fallbackTint = HazeTint(fallbackColor)
    )
}

/**
 * Modifier internal untuk efek frosted glass dengan fallback otomatis pada Android < 12.
 */
@Composable
private fun Modifier.liquidGlassSurface(
    shape: Shape,
    hazeState: HazeState?,
    tintColor: Color,
    fallbackColor: Color,
    borderAccent: Color?,
    borderWidth: Dp,
    blurRadius: Dp,
    sheenTopColor: Color
): Modifier {
    val extended = LocalRunThemeTokens.colors
    val isDark = extended.isDark
    val borderBrush = glassBorderBrush(isDark = isDark, accentColor = borderAccent)
    val useBlur = isHardwareBlurSupported && hazeState != null
    val hazeStyle = remember(extended.background, tintColor, fallbackColor, blurRadius, isDark) {
        buildGlassHazeStyle(
            backgroundColor = extended.background,
            tintColor = tintColor,
            fallbackColor = fallbackColor,
            blurRadius = blurRadius,
            noiseFactor = if (isDark) 0.04f else 0.02f
        )
    }

    val base = this.clip(shape)
    val backdrop = if (useBlur && hazeState != null) {
        base.hazeChild(state = hazeState, style = hazeStyle) {
            blurEnabled = true
        }
    } else {
        base.background(fallbackColor)
    }

    return backdrop
        .drawWithCache {
            val sheenBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to sheenTopColor,
                    0.42f to sheenTopColor.copy(alpha = sheenTopColor.alpha * 0.16f),
                    1.0f to Color.Transparent
                ),
                startY = 0f,
                endY = size.height
            )
            onDrawBehind {
                drawRect(brush = sheenBrush)
            }
        }
        .border(width = borderWidth, brush = borderBrush, shape = shape)
}

/**
 * Komponen kartu Glassmorphism / Liquid Glass reusable untuk seluruh tab LocalRun.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tintColor: Color? = null,
    borderAccent: Color? = null,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = 18.dp,
    shadowElevation: Dp = 0.dp,
    useContentBlur: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val hazeState = if (useContentBlur) {
        LocalContentHazeState.current ?: LocalBackgroundHazeState.current
    } else {
        LocalBackgroundHazeState.current
    }
    val resolvedTint = tintColor ?: extended.glassSurface
    val fallbackTint = if (tintColor != null) {
        tintColor.copy(alpha = maxOf(tintColor.alpha, if (extended.isDark) 0.80f else 0.86f))
    } else {
        extended.glassSurfaceFallback
    }
    val shadowColor = if (extended.isDark) {
        Color.Black.copy(alpha = 0.34f)
    } else {
        Color(0xFF1F2329).copy(alpha = 0.09f)
    }

    val containerModifier = modifier
        .then(
            if (shadowElevation > 0.dp) {
                Modifier.shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                    clip = false
                )
            } else {
                Modifier
            }
        )
        .liquidGlassSurface(
            shape = shape,
            hazeState = hazeState,
            tintColor = resolvedTint,
            fallbackColor = fallbackTint,
            borderAccent = borderAccent,
            borderWidth = borderWidth,
            blurRadius = blurRadius,
            sheenTopColor = extended.glassSheenTop
        )
        .let { mod ->
            if (onClick != null) mod.clickable(onClick = onClick) else mod
        }
        .padding(contentPadding)

    Box(modifier = containerModifier, content = content)
}

/**
 * Komponen bar Glassmorphism / Liquid Glass untuk floating Bottom Navigation Bar dan header kaca.
 */
@Composable
fun GlassBar(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tintColor: Color? = null,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = 26.dp,
    shadowElevation: Dp = 16.dp,
    useContentBlur: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val hazeState = if (useContentBlur) {
        LocalContentHazeState.current ?: LocalBackgroundHazeState.current
    } else {
        LocalBackgroundHazeState.current
    }
    val resolvedTint = tintColor ?: extended.glassBarTint
    val fallbackTint = extended.glassBarFallback
    val shadowColor = if (extended.isDark) {
        Color.Black.copy(alpha = 0.52f)
    } else {
        Color(0xFF14171D).copy(alpha = 0.14f)
    }

    Box(
        modifier = modifier
            .then(
                if (shadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = shadowElevation,
                        shape = shape,
                        ambientColor = shadowColor,
                        spotColor = shadowColor,
                        clip = false
                    )
                } else {
                    Modifier
                }
            )
            .liquidGlassSurface(
                shape = shape,
                hazeState = hazeState,
                tintColor = resolvedTint,
                fallbackColor = fallbackTint,
                borderAccent = null,
                borderWidth = borderWidth,
                blurRadius = blurRadius,
                sheenTopColor = extended.glassSheenTop.copy(
                    alpha = if (extended.isDark) 0.13f else 0.55f
                )
            )
            .padding(contentPadding),
        content = content
    )
}
