package com.example.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ViewportClass {
    COMPACT_NARROW,
    COMPACT,
    MEDIUM,
    EXPANDED
}

@Immutable
data class OrientationCalibration(
    val widthPx: Int,
    val heightPx: Int,
    val widthDp: Float,
    val heightDp: Float,
    val vectorScale: Float
)

@Immutable
data class ViewportMetrics(
    val widthPx: Int = 1080,
    val heightPx: Int = 2400,
    val widthDp: Dp = 392.dp,
    val heightDp: Dp = 840.dp,
    val isLandscape: Boolean = false,
    val sizeClass: ViewportClass = ViewportClass.COMPACT,
    val vectorScale: Float = 1f,
    val screenPadding: Dp = 16.dp,
    val itemSpacing: Dp = 12.dp,
    val heroBannerHeight: Dp = 132.dp,
    val gridColumns: Int = 1,
    val useNavigationRail: Boolean = false,
    val useTwoPane: Boolean = false,
    val portraitCalibration: OrientationCalibration? = null,
    val landscapeCalibration: OrientationCalibration? = null
) {
    fun scaledDp(baseDp: Float): Dp = (baseDp * vectorScale).dp
    fun scaledSp(baseSp: Float): TextUnit = (baseSp * vectorScale).sp
    fun safeTouchDp(baseDp: Float): Dp = (baseDp * vectorScale).coerceAtLeast(48f).dp
}

private object ViewportCalibrationCache {
    var portrait: OrientationCalibration? = null
    var landscape: OrientationCalibration? = null

    fun calibrateOnce(
        widthPx: Int,
        heightPx: Int,
        widthDp: Float,
        heightDp: Float
    ): Pair<OrientationCalibration?, OrientationCalibration?> {
        val shortEdgeDp = minOf(widthDp, heightDp)
        val scale = (shortEdgeDp / 392f).coerceIn(0.84f, 1.24f)
        val isLand = widthPx > heightPx

        if (isLand) {
            if (landscape == null || landscape?.widthPx != widthPx || landscape?.heightPx != heightPx) {
                landscape = OrientationCalibration(widthPx, heightPx, widthDp, heightDp, scale)
            }
            if (portrait == null) {
                portrait = OrientationCalibration(heightPx, widthPx, heightDp, widthDp, scale)
            }
        } else {
            if (portrait == null || portrait?.widthPx != widthPx || portrait?.heightPx != heightPx) {
                portrait = OrientationCalibration(widthPx, heightPx, widthDp, heightDp, scale)
            }
            if (landscape == null) {
                landscape = OrientationCalibration(heightPx, widthPx, heightDp, widthDp, scale)
            }
        }
        return portrait to landscape
    }
}

val LocalViewportMetrics = staticCompositionLocalOf { ViewportMetrics() }

/**
 * Measures the exact visible pixel viewport at startup (for both portrait and landscape)
 * and provides vector-scaled layout tokens so every UI screen fits cleanly without clipping.
 */
@Composable
fun AdaptiveViewportHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1)
        val heightPx = constraints.maxHeight.coerceAtLeast(1)
        val widthDpVal = with(density) { widthPx.toDp().value }
        val heightDpVal = with(density) { heightPx.toDp().value }

        val metrics = remember(widthPx, heightPx, density.density) {
            val (portraitCal, landscapeCal) = ViewportCalibrationCache.calibrateOnce(
                widthPx = widthPx,
                heightPx = heightPx,
                widthDp = widthDpVal,
                heightDp = heightDpVal
            )
            val isLandscape = widthDpVal > heightDpVal
            val activeCal = if (isLandscape) landscapeCal else portraitCal
            val scale = activeCal?.vectorScale ?: (minOf(widthDpVal, heightDpVal) / 392f).coerceIn(0.84f, 1.24f)

            val sizeClass = when {
                widthDpVal < 360f -> ViewportClass.COMPACT_NARROW
                widthDpVal < 600f -> ViewportClass.COMPACT
                widthDpVal < 840f -> ViewportClass.MEDIUM
                else -> ViewportClass.EXPANDED
            }

            val paddingDp = when (sizeClass) {
                ViewportClass.COMPACT_NARROW -> 10.dp
                ViewportClass.COMPACT -> (14f * scale).coerceIn(12f, 18f).dp
                ViewportClass.MEDIUM -> 20.dp
                ViewportClass.EXPANDED -> 24.dp
            }

            val spacingDp = when (sizeClass) {
                ViewportClass.COMPACT_NARROW -> 8.dp
                ViewportClass.COMPACT -> (10f * scale).coerceIn(8f, 14f).dp
                else -> 14.dp
            }

            // Proportional hero height so content never overflows vertically on short/landscape screens
            val heroHeight = if (isLandscape) {
                (heightDpVal * 0.22f).coerceIn(76f, 112f).dp
            } else {
                (heightDpVal * 0.16f).coerceIn(104f, 152.dp.value).dp
            }

            val columns = when {
                widthDpVal >= 900f -> 3
                widthDpVal >= 560f -> 2
                else -> 1
            }

            ViewportMetrics(
                widthPx = widthPx,
                heightPx = heightPx,
                widthDp = widthDpVal.dp,
                heightDp = heightDpVal.dp,
                isLandscape = isLandscape,
                sizeClass = sizeClass,
                vectorScale = scale,
                screenPadding = paddingDp,
                itemSpacing = spacingDp,
                heroBannerHeight = heroHeight,
                gridColumns = columns,
                useNavigationRail = isLandscape || widthDpVal >= 600f,
                useTwoPane = widthDpVal >= 700f,
                portraitCalibration = portraitCal,
                landscapeCalibration = landscapeCal
            )
        }

        CompositionLocalProvider(LocalViewportMetrics provides metrics) {
            content()
        }
    }
}
