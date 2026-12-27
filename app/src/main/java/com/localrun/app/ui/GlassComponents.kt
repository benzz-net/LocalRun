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
                // Dark Mode: murni charcoal & olive-neutral monochrome (#111210, #1B1C19, #2A2C27, #3A3D36)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF141512),
                            Color(0xFF111210),
                            Color(0xFF131411)
                        )
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF3A3D36).copy(alpha = 0.72f),
                            Color(0xFF2A2C27).copy(alpha = 0.36f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.14f, h * 0.11f),
                        radius = maxDim * 0.56f
                    ),
                    center = Offset(w * 0.14f, h * 0.11f),
                    radius = maxDim * 0.56f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF474A42).copy(alpha = 0.52f),
                            Color(0xFF2A2C27).copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.88f, h * 0.30f),
                        radius = maxDim * 0.50f
                    ),
                    center = Offset(w * 0.88f, h * 0.30f),
                    radius = maxDim * 0.50f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF3A3D36).copy(alpha = 0.64f),
                            Color(0xFF1B1C19).copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.18f, h * 0.62f),
                        radius = maxDim * 0.52f
                    ),
                    center = Offset(w * 0.18f, h * 0.62f),
                    radius = maxDim * 0.52f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF41443C).copy(alpha = 0.50f),
                            Color(0xFF2A2C27).copy(alpha = 0.20f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.84f, h * 0.84f),
                        radius = maxDim * 0.48f
                    ),
                    center = Offset(w * 0.84f, h * 0.84f),
                    radius = maxDim * 0.48f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF2A2C27).copy(alpha = 0.62f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.52f, h * 0.44f),
                        radius = maxDim * 0.38f
                    ),
                    center = Offset(w * 0.52f, h * 0.44f),
                    radius = maxDim * 0.38f
                )
            } else {
                // Light Mode: warm white (#F1F0E8) dengan blob abu-abu hangat netral
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFF5F4EC),
                            Color(0xFFF1F0E8),
                            Color(0xFFEBEAE1)
                        )
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.92f),
                            Color(0xFFFFFFFF).copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.12f, h * 0.09f),
                        radius = maxDim * 0.54f
                    ),
                    center = Offset(w * 0.12f, h * 0.09f),
                    radius = maxDim * 0.54f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFCFCEC3).copy(alpha = 0.66f),
                            Color(0xFFE0DFD5).copy(alpha = 0.26f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.90f, h * 0.27f),
                        radius = maxDim * 0.52f
                    ),
                    center = Offset(w * 0.90f, h * 0.27f),
                    radius = maxDim * 0.52f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFC5C4B9).copy(alpha = 0.58f),
                            Color(0xFFDAD9CE).copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.16f, h * 0.64f),
                        radius = maxDim * 0.50f
                    ),
                    center = Offset(w * 0.16f, h * 0.64f),
                    radius = maxDim * 0.50f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFD4D3C8).copy(alpha = 0.62f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.82f, h * 0.86f),
                        radius = maxDim * 0.48f
                    ),
                    center = Offset(w * 0.82f, h * 0.86f),
                    radius = maxDim * 0.48f
                )
            }
        }
    }
}

/**
 * Border kilau gradasi diagonal (specular highlight) dari kiri atas ke kanan bawah:
 * Dark Mode: kiri atas 0.35f -> tengah 0.08f -> kanan bawah 0.18f.
 * Light Mode: kiri atas terang 0.92f -> tengah tipis gelap 0.10f -> kanan bawah 0.60f.
 */
@Composable
fun glassBorderBrush(
    isDark: Boolean,
    accentColor: Color? = null,
    strong: Boolean = false
): Brush {
    val topLeftBase = if (isDark) {
        Color.White.copy(alpha = if (strong) 0.48f else 0.35f)
    } else {
        Color.White.copy(alpha = if (strong) 0.98f else 0.92f)
    }
    val midBase = if (isDark) {
        Color.White.copy(alpha = if (strong) 0.12f else 0.08f)
    } else {
        Color(0xFF111210).copy(alpha = if (strong) 0.12f else 0.09f)
    }
    val bottomRightBase = if (isDark) {
        Color.White.copy(alpha = if (strong) 0.26f else 0.18f)
    } else {
        Color.White.copy(alpha = if (strong) 0.72f else 0.60f)
    }

    val topLeft = if (accentColor != null) {
        lerp(topLeftBase, accentColor.copy(alpha = if (isDark) 0.64f else 0.56f), 0.48f)
    } else {
        topLeftBase
    }
    val mid = if (accentColor != null) {
        lerp(midBase, accentColor.copy(alpha = 0.18f), 0.55f)
    } else {
        midBase
    }
    val bottomRight = if (accentColor != null) {
        lerp(bottomRightBase, accentColor.copy(alpha = if (isDark) 0.40f else 0.34f), 0.45f)
    } else {
        bottomRightBase
    }

    return remember(topLeft, mid, bottomRight) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to topLeft,
                0.50f to mid,
                1.0f to bottomRight
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }
}

/**
 * Membuat `HazeStyle` dengan tekstur noise kaca halus serta `fallbackTint` aman
 * untuk perangkat Android di bawah 12 (API < 31).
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
 * Modifier internal untuk permukaan Liquid Glass:
 * - Real Haze blur + noise texture pada Android 12+ (API 31+)
 * - Fallback semi-transparan ringan pada Android < 12
 * - Vertical fill gradient (top -> bottom)
 * - Inner top highlight tipis (pantulan cahaya permukaan atas kaca tebal)
 * - Diagonal specular border `1.dp`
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
    sheenTopColor: Color,
    topHighlight: Boolean,
    strongBorder: Boolean
): Modifier {
    val extended = LocalRunThemeTokens.colors
    val isDark = extended.isDark
    val borderBrush = glassBorderBrush(
        isDark = isDark,
        accentColor = borderAccent,
        strong = strongBorder
    )
    val useBlur = isHardwareBlurSupported && hazeState != null
    val hazeStyle = remember(extended.background, tintColor, fallbackColor, blurRadius, isDark) {
        buildGlassHazeStyle(
            backgroundColor = extended.background,
            tintColor = tintColor,
            fallbackColor = fallbackColor,
            blurRadius = blurRadius,
            noiseFactor = if (isDark) 0.07f else 0.045f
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
                    0.48f to sheenTopColor.copy(alpha = sheenTopColor.alpha * 0.25f),
                    1.0f to Color.Transparent
                ),
                startY = 0f,
                endY = size.height
            )
            val highlightStrokePx = 1.2.dp.toPx()
            val highlightY = 1.5.dp.toPx()
            val sideInset = minOf(22.dp.toPx(), size.width * 0.14f)
            val topLinePeak = if (isDark) {
                Color.White.copy(alpha = 0.30f)
            } else {
                Color.White.copy(alpha = 0.88f)
            }
            val topLineBrush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.20f to topLinePeak.copy(alpha = topLinePeak.alpha * 0.65f),
                    0.50f to topLinePeak,
                    0.80f to topLinePeak.copy(alpha = topLinePeak.alpha * 0.55f),
                    1.0f to Color.Transparent
                ),
                startX = sideInset,
                endX = (size.width - sideInset).coerceAtLeast(sideInset + 1f)
            )
            onDrawBehind {
                drawRect(brush = sheenBrush)
                if (topHighlight && size.width > sideInset * 2.2f) {
                    drawLine(
                        brush = topLineBrush,
                        start = Offset(sideInset, highlightY),
                        end = Offset(size.width - sideInset, highlightY),
                        strokeWidth = highlightStrokePx
                    )
                }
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
    blurRadius: Dp = 24.dp,
    shadowElevation: Dp = 0.dp,
    useContentBlur: Boolean = false,
    topHighlight: Boolean = true,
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
        tintColor.copy(alpha = maxOf(tintColor.alpha, if (extended.isDark) 0.78f else 0.86f))
    } else {
        extended.glassSurfaceFallback
    }
    val shadowColor = if (extended.isDark) {
        Color.Black.copy(alpha = 0.36f)
    } else {
        Color(0xFF111210).copy(alpha = 0.08f)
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
            sheenTopColor = extended.glassSheenTop,
            topHighlight = topHighlight,
            strongBorder = false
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
    shape: Shape = RoundedCornerShape(50),
    tintColor: Color? = null,
    borderWidth: Dp = 1.dp,
    blurRadius: Dp = 30.dp,
    shadowElevation: Dp = 18.dp,
    useContentBlur: Boolean = true,
    topHighlight: Boolean = true,
    strongBorder: Boolean = true,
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
        Color.Black.copy(alpha = 0.56f)
    } else {
        Color(0xFF111210).copy(alpha = 0.14f)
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
                sheenTopColor = if (extended.isDark) {
                    Color.White.copy(alpha = 0.11f)
                } else {
                    Color.White.copy(alpha = 0.42f)
                },
                topHighlight = topHighlight,
                strongBorder = strongBorder
            )
            .padding(contentPadding),
        content = content
    )
}
