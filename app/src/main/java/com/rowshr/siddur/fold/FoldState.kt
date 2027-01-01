package com.rowshr.siddur.fold

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/**
 * The fold as the app sees it. Jetpack WindowManager reports a [FoldingFeature] only while
 * the app's window spans a hinge, which on a Galaxy Z Fold or Pixel Fold means the inner
 * display is in use; on the cover display, and on every ordinary phone, there is none.
 */
data class FoldInfo(
    val feature: FoldingFeature? = null,
    /** The hardware has a hinge-angle sensor, i.e. it is a foldable at all. */
    val hasHinge: Boolean = false,
    /** Width of the window in dp. */
    val windowWidthDp: Int = 0,
) {
    /**
     * The device is opened: the window spans the hinge of the inner display. Some devices
     * (and the emulator) only report the hinge after it first moves, so a wide window on
     * hinge hardware counts as open too; the cover display of every foldable is narrower.
     */
    val isOpen: Boolean get() = feature != null || (hasHinge && windowWidthDp >= 600)
}

val LocalFoldInfo = compositionLocalOf { FoldInfo() }

/** Observes the window's folding features for the lifetime of the activity. */
@Composable
fun rememberFoldInfo(activity: Activity): FoldInfo {
    val hasHinge = remember(activity) {
        val pm = activity.packageManager
        val sensors = activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        Build.VERSION.SDK_INT >= 30 && (
            pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) ||
                sensors?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) != null
            )
    }
    val density = LocalDensity.current.density
    val widthDp = (LocalWindowInfo.current.containerSize.width / density).toInt()
    val feature by produceState<FoldingFeature?>(initialValue = null, activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect {
            Log.i("Siddur.Fold", "window layout: ${it.displayFeatures}")
            val features = it.displayFeatures.filterIsInstance<FoldingFeature>()
            value = features.firstOrNull { f -> f.occlusionType == FoldingFeature.OcclusionType.FULL }
                ?: features.firstOrNull { f -> f.isSeparating } ?: features.firstOrNull()
        }
    }
    return FoldInfo(feature, hasHinge, widthDp)
}

/** Two facing pages with the crease between them. Widths are content widths: outer page margins and the margins either side of the fold are taken out. */
data class SpreadPages(val left: Dp, val gutter: Dp, val right: Dp)

/** How a screen lays itself out around the fold. */
internal sealed interface ReadingArrangement {
    /** One column: every flat phone, and a foldable's cover display. */
    data object Page : ReadingArrangement

    /** The device open like a book, the fold vertical: two pages, the crease as the gutter. */
    data class Spread(val pages: SpreadPages) : ReadingArrangement

    /** The device half open on a table, the fold horizontal: reading surface above, controls below. */
    data class Tabletop(val top: Dp, val gap: Dp) : ReadingArrangement

    /** A fold divides this window, but there's only room to use one of the panes. */
    data class Single(val pane: Pane) : ReadingArrangement

    companion object {
        /**
         * @param widthDp,heightDp size of the composable that will be laid out.
         * @param originX,originY that composable's position in the window, in dp: the fold
         *   bounds are window coordinates, and a navigation rail may sit to the left of the content.
         */
        fun resolve(fold: FoldInfo, widthDp: Float, heightDp: Float, density: Float, inset: Dp, originX: Float = 0f, originY: Float = 0f): ReadingArrangement {
            val bounds = fold.feature?.let { feature ->
                val b = feature.bounds
                FoldBounds(
                    b.left / density - originX, b.top / density - originY,
                    b.right / density - originX, b.bottom / density - originY,
                    vertical = feature.orientation == FoldingFeature.Orientation.VERTICAL,
                    halfOpened = feature.state == FoldingFeature.State.HALF_OPENED,
                    separates = feature.isSeparating,
                    occludes = feature.occlusionType == FoldingFeature.OcclusionType.FULL,
                )
            }
            return when (val panes = resolveFold(widthDp, heightDp, bounds)) {
                FoldPanes.Page -> Page
                is FoldPanes.Single -> Single(panes.pane)
                is FoldPanes.Stacked -> Tabletop(panes.top.height.dp, (panes.bottom.top - panes.top.height).dp)
                is FoldPanes.Book -> Spread(SpreadPages(
                    left = (panes.left.width.dp - inset * 2).coerceAtLeast(0.dp),
                    gutter = (panes.right.left - panes.left.width).dp + inset * 2,
                    right = (panes.right.width.dp - inset * 2).coerceAtLeast(0.dp),
                ))
            }
        }
    }
}

/** A safe viewport for screens that don't have their own split layout. */
internal fun ReadingArrangement.singleViewport(width: Float, height: Float, inset: Dp): Pane? =
    when (this) {
        ReadingArrangement.Page -> null
        is ReadingArrangement.Single -> pane
        is ReadingArrangement.Spread -> {
            val left = (pages.left + inset * 2).value
            val right = (pages.right + inset * 2).value
            if (left >= right) Pane(0f, 0f, left, height) else Pane(width - right, 0f, right, height)
        }
        is ReadingArrangement.Tabletop -> {
            val bottom = (top + gap).value
            if (top.value >= height - bottom) Pane(0f, 0f, width, top.value)
            else Pane(0f, bottom, width, height - bottom)
        }
    }

/** Keeps one composition alive when its physical viewport moves or resizes. */
@Composable
internal fun PaneViewport(pane: Pane?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(
        modifier = modifier.fillMaxSize(),
        content = { Box(Modifier.clipToBounds()) { content() } },
    ) { measurables, constraints ->
        val left = (pane?.left?.dp?.roundToPx() ?: 0).coerceIn(0, constraints.maxWidth)
        val top = (pane?.top?.dp?.roundToPx() ?: 0).coerceIn(0, constraints.maxHeight)
        val right = (pane?.let { (it.left + it.width).dp.roundToPx() } ?: constraints.maxWidth)
            .coerceIn(left, constraints.maxWidth)
        val bottom = (pane?.let { (it.top + it.height).dp.roundToPx() } ?: constraints.maxHeight)
            .coerceIn(top, constraints.maxHeight)
        val placeable = measurables.single().measure(Constraints.fixed(right - left, bottom - top))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left, top) }
    }
}

@Composable
internal fun HingeSafeContent(content: @Composable () -> Unit) {
    val inset = 18.dp
    FoldAwareBox(inset) { arrangement ->
        PaneViewport(arrangement.singleViewport(maxWidth.value, maxHeight.value, inset), content = content)
    }
}

/** A box that knows how the fold crosses it: [BoxWithConstraints] plus the arrangement to use. */
@Composable
internal fun FoldAwareBox(
    inset: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.(ReadingArrangement) -> Unit,
) {
    val fold = LocalFoldInfo.current
    val density = LocalDensity.current.density
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val arrangement = remember(fold, maxWidth, maxHeight, origin, inset, density) {
            ReadingArrangement.resolve(fold, maxWidth.value, maxHeight.value, density, inset, origin.x / density, origin.y / density)
        }
        content(arrangement)
    }
}
