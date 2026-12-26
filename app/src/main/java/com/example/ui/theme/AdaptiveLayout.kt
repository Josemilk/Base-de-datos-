package com.example.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class CoreWindowClass {
    ULTRA_COMPACT, // < 340.dp (teléfonos muy compactos o split-screen estrecho)
    COMPACT,       // 340..411.dp (teléfonos estándar)
    MEDIUM,        // 412..599.dp (teléfonos grandes / plegables cerrados)
    EXPANDED,      // >= 600.dp (tablets / plegables desplegados)
}

/**
 * Métricas adaptativas calculadas en tiempo real a partir del espacio real de la ventana,
 * densidad de píxeles y escala de fuente del sistema operativo.
 * Permite conservar la proporción visual del emulador en cualquier dispositivo físico.
 */
@Immutable
data class CoreAdaptiveMetrics(
    val widthDp: Dp = 412.dp,
    val heightDp: Dp = 915.dp,
    val density: Float = 2.625f,
    val systemFontScale: Float = 1f,
    val windowClass: CoreWindowClass = CoreWindowClass.MEDIUM,
    val isShortHeight: Boolean = false,
    val isLargeFont: Boolean = false,
    val isExtraLargeFont: Boolean = false,
    val stackHorizontalControls: Boolean = false,
    val useSideRail: Boolean = false,
    val kpiColumns: Int = 2,
    val scaleFactor: Float = 1f,
    val screenPadding: Dp = 16.dp,
    val cardPadding: Dp = 14.dp,
    val itemSpacing: Dp = 10.dp,
    val gridSpacing: Dp = 10.dp,
    val cardRadius: Dp = 14.dp,
    val fabSize: Dp = 58.dp,
    val qrMaxSize: Dp = 216.dp,
    val iconSize: Dp = 20.dp,
    val maxContentWidth: Dp = 960.dp,
    val bottomContentPadding: Dp = 104.dp,
    val sheetHeightFraction: Float = 0.88f,
)

val LocalCoreLayout = compositionLocalOf { CoreAdaptiveMetrics() }

private const val REFERENCE_WIDTH_DP = 412f

fun computeAdaptiveMetrics(
    widthDp: Dp,
    heightDp: Dp,
    density: Float,
    systemFontScale: Float,
): CoreAdaptiveMetrics {
    val w = widthDp.value.coerceAtLeast(260f)
    val h = heightDp.value.coerceAtLeast(320f)

    val windowClass = when {
        w < 340f -> CoreWindowClass.ULTRA_COMPACT
        w < 412f -> CoreWindowClass.COMPACT
        w < 600f -> CoreWindowClass.MEDIUM
        else -> CoreWindowClass.EXPANDED
    }

    val isShortHeight = h < 520f
    val isLargeFont = systemFontScale >= 1.15f
    val isExtraLargeFont = systemFontScale >= 1.35f

    // Escala proporcional suave tomando 412dp como referencia visual del emulador
    val rawWidthScale = (w / REFERENCE_WIDTH_DP).coerceIn(0.84f, 1.14f)
    val heightClamp = if (isShortHeight) 0.92f else 1f
    val scaleFactor = (rawWidthScale * heightClamp).coerceIn(0.82f, 1.14f)

    // Si el ancho es estrecho o el usuario tiene fuente muy grande, apilar botones en columna
    val stackHorizontalControls = w < 360f || systemFontScale >= 1.25f

    // Rail lateral automático en tablets/plegables o modo horizontal compacto
    val useSideRail = w >= 600f || (isShortHeight && w >= 520f)

    // Columnas óptimas para la cuadrícula de métricas (evita recortes en pantallas angostas y aprovecha tablets)
    val kpiColumns = when {
        w < 290f || (w < 340f && isExtraLargeFont) -> 1
        w >= 640f -> 4
        else -> 2
    }

    val screenPadding = when (windowClass) {
        CoreWindowClass.ULTRA_COMPACT -> 10.dp
        CoreWindowClass.COMPACT -> 14.dp
        CoreWindowClass.MEDIUM -> 16.dp
        CoreWindowClass.EXPANDED -> 22.dp
    }

    val cardPadding = when (windowClass) {
        CoreWindowClass.ULTRA_COMPACT -> 10.dp
        CoreWindowClass.COMPACT -> 12.dp
        CoreWindowClass.MEDIUM -> 14.dp
        CoreWindowClass.EXPANDED -> 16.dp
    }

    val itemSpacing = if (isShortHeight || windowClass == CoreWindowClass.ULTRA_COMPACT) 8.dp else 10.dp
    val gridSpacing = if (windowClass == CoreWindowClass.ULTRA_COMPACT) 8.dp else 10.dp
    val cardRadius = (14f * scaleFactor).coerceIn(11f, 16f).dp
    val fabSize = (58f * scaleFactor).coerceIn(52f, 64f).dp
    val qrByWidth = w - (screenPadding.value * 2f) - 72f
    val qrByHeight = h * 0.34f
    val qrMaxSize = minOf(qrByWidth, qrByHeight, 230f).coerceAtLeast(136f).dp
    val iconSize = (20f * scaleFactor).coerceIn(17f, 22f).dp
    val bottomContentPadding = if (useSideRail) 36.dp else 104.dp
    val sheetHeightFraction = if (isShortHeight) 0.94f else 0.88f

    return CoreAdaptiveMetrics(
        widthDp = widthDp,
        heightDp = heightDp,
        density = density,
        systemFontScale = systemFontScale,
        windowClass = windowClass,
        isShortHeight = isShortHeight,
        isLargeFont = isLargeFont,
        isExtraLargeFont = isExtraLargeFont,
        stackHorizontalControls = stackHorizontalControls,
        useSideRail = useSideRail,
        kpiColumns = kpiColumns,
        scaleFactor = scaleFactor,
        screenPadding = screenPadding,
        cardPadding = cardPadding,
        itemSpacing = itemSpacing,
        gridSpacing = gridSpacing,
        cardRadius = cardRadius,
        fabSize = fabSize,
        qrMaxSize = qrMaxSize,
        iconSize = iconSize,
        maxContentWidth = 980.dp,
        bottomContentPadding = bottomContentPadding,
        sheetHeightFraction = sheetHeightFraction,
    )
}

fun buildAdaptiveTypography(base: Typography, metrics: CoreAdaptiveMetrics): Typography {
    // Escala suavemente según pantalla manteniendo legibilidad y evitando que fuentes extremas rompan tarjetas
    val textScale = metrics.scaleFactor.coerceIn(0.86f, 1.12f)
    fun TextUnit.scaled(): TextUnit = (this.value * textScale).sp

    return base.copy(
        headlineLarge = base.headlineLarge.copy(
            fontSize = base.headlineLarge.fontSize.scaled(),
            lineHeight = base.headlineLarge.lineHeight.scaled(),
        ),
        headlineMedium = base.headlineMedium.copy(
            fontSize = base.headlineMedium.fontSize.scaled(),
            lineHeight = base.headlineMedium.lineHeight.scaled(),
        ),
        titleLarge = base.titleLarge.copy(
            fontSize = base.titleLarge.fontSize.scaled(),
            lineHeight = base.titleLarge.lineHeight.scaled(),
        ),
        titleMedium = base.titleMedium.copy(
            fontSize = base.titleMedium.fontSize.scaled(),
            lineHeight = base.titleMedium.lineHeight.scaled(),
        ),
        bodyLarge = base.bodyLarge.copy(
            fontSize = base.bodyLarge.fontSize.scaled(),
            lineHeight = base.bodyLarge.lineHeight.scaled(),
        ),
        bodyMedium = base.bodyMedium.copy(
            fontSize = base.bodyMedium.fontSize.scaled(),
            lineHeight = base.bodyMedium.lineHeight.scaled(),
        ),
        labelLarge = base.labelLarge.copy(
            fontSize = base.labelLarge.fontSize.scaled(),
            lineHeight = base.labelLarge.lineHeight.scaled(),
        ),
        labelMedium = base.labelMedium.copy(
            fontSize = base.labelMedium.fontSize.scaled(),
            lineHeight = base.labelMedium.lineHeight.scaled(),
        ),
        labelSmall = base.labelSmall.copy(
            fontSize = base.labelSmall.fontSize.scaled(),
            lineHeight = base.labelSmall.lineHeight.scaled(),
        ),
    )
}

fun buildAdaptiveShapes(metrics: CoreAdaptiveMetrics): Shapes {
    val s = metrics.scaleFactor.coerceIn(0.86f, 1.12f)
    return Shapes(
        small = RoundedCornerShape((10f * s).dp),
        medium = RoundedCornerShape((14f * s).dp),
        large = RoundedCornerShape((18f * s).dp),
        extraLarge = RoundedCornerShape((24f * s).dp),
    )
}

/**
 * Envuelve toda la aplicación para detectar automáticamente ancho, alto, densidad y escala
 * de fuente real del dispositivo físico, exponiendo tokens proporcionales y protegiendo
 * la estructura frente a escalas de fuente extremas.
 */
@Composable
fun ProvideCoreAdaptiveLayout(
    baseTypography: Typography,
    content: @Composable (Typography, Shapes) -> Unit,
) {
    val currentDensity = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val metrics = remember(maxWidth, maxHeight, currentDensity.density, currentDensity.fontScale) {
            computeAdaptiveMetrics(
                widthDp = maxWidth,
                heightDp = maxHeight,
                density = currentDensity.density,
                systemFontScale = currentDensity.fontScale,
            )
        }
        // Limita suavemente factores extremos de fuente del sistema para evitar desbordamientos graves
        // sin anular la preferencia de accesibilidad del usuario (0.85x .. 1.22x).
        val stabilizedDensity = remember(currentDensity.density, currentDensity.fontScale) {
            Density(
                density = currentDensity.density,
                fontScale = currentDensity.fontScale.coerceIn(0.85f, 1.22f),
            )
        }
        val typography = remember(baseTypography, metrics.scaleFactor) {
            buildAdaptiveTypography(baseTypography, metrics)
        }
        val shapes = remember(metrics.scaleFactor) {
            buildAdaptiveShapes(metrics)
        }

        CompositionLocalProvider(
            LocalCoreLayout provides metrics,
            LocalDensity provides stabilizedDensity,
        ) {
            content(typography, shapes)
        }
    }
}
