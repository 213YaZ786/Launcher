package com.yaz.launcher.feature.home

// The marks drawn over an app icon, read from [LocalAppMarks] (fed by HomeScreen from the model). Both are drawn as Launcher3's DotRenderer draws
// its dot (position on the shape's edge, size, kept inside the icon), each on one of the two sides DotRenderer keeps, so both can show on one icon.
// - The notification dot: DotRenderer's right dot, at the top end of the icon. Launcher3 colours it with the theme attribute notificationDotColor
//   (BubbleTextView.applyDotState), not with the icon's colour: here the theme's primary.
// - The update mark: Material 3's Badge without content (BadgeDefaults.containerColor, the scheme's error, as Store marks its updates) on
//   DotRenderer's left dot, at the top start of the icon.
// Difference: a thin ring of the surface colour instead of DotRenderer's soft shadow, so either mark reads on any icon, a red one too. No count.
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BadgeDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.ProfileKind
import com.yaz.launcher.data.notify.DotKey

/** What the icons carry: the apps with a notification dot, and the packages with an update waiting in Store. */
data class AppMarks(val dots: Set<DotKey> = emptySet(), val updates: Set<String> = emptySet()) {
    fun dot(entry: AppEntry): Boolean = DotKey(entry.packageName, entry.user) in dots

    /** Store updates the owner's apps only. */
    fun update(entry: AppEntry): Boolean = entry.profile == ProfileKind.MAIN && entry.packageName in updates
}

val LocalAppMarks = compositionLocalOf { AppMarks() }


/**
 * BubbleTextView.applyDotState and animateDotScale: the dot's scale (mDotParams.scale, the DOT_SCALE_PROPERTY) is 1 with a dot and 0 without.
 * When a dot is first added or removed on an icon that is shown (`animate && (wasDotted ^ isDotted) && isShown()`), `animateDotScale(newDotScale)`
 * runs the scale to the new value with an ObjectAnimator (its default duration, 300 ms, and AccelerateDecelerate); a running one is cancelled first
 * (cancelDotScaleAnim, here the LaunchedEffect's restart). Otherwise (the icon's first composition) the scale is set at once:
 * `mDotParams.scale = newDotScale`. The scale is read in the draw phase.
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#applyDotState,
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#animateDotScale)
 */
@Composable
fun applyDotState(isDotted: Boolean): Animatable<Float, AnimationVector1D> {
    val newDotScale = if (isDotted) 1f else 0f
    val mDotParams = remember { Animatable(newDotScale) }
    // A scale is spatial motion: the theme's fast spatial spring (Material 3 Expressive's motion scheme) in place of ObjectAnimator's 300 ms
    // AccelerateDecelerate curve, so the dot moves as every other piece of the app.
    val dotScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(isDotted) {
        // wasDotted ^ isDotted: the scale is not yet where the dot now puts it (a run cut short by the effect's restart counts as well).
        if (mDotParams.value != newDotScale) mDotParams.animateTo(newDotScale, dotScaleSpec)
    }
    return mDotParams
}

// DotRenderer's SIZE_PERCENTAGE: the dot is 22.8 % of the icon.
// https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/DotRenderer.java
private const val DOT_SIZE = 0.228f

/**
 * The notification dot: DotRenderer's right dot (mRightDotPosition, params.leftAlign false), at the top end of the icon, mirrored to the top left
 * in a right to left layout, in the theme's primary. [dotScale] is BubbleTextView's mDotParams.scale ([applyDotState]).
 */
@Composable
fun NotificationDot(shape: Shape, size: Dp, modifier: Modifier = Modifier, dotScale: () -> Float = { 1f }) {
    val leftAlign = LocalLayoutDirection.current == LayoutDirection.Rtl
    DotMark(shape, size, leftAlign, MaterialTheme.colorScheme.primary, stringResource(R.string.notification_dot), modifier, dotScale)
}

/**
 * The mark of an update waiting in Store: Material 3's Badge with no content, the small badge, its container in BadgeDefaults.containerColor
 * (BadgeTokens.Color, the scheme's error) on BadgeTokens.Shape (a full circle), no glyph and no shadow
 * (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Badge.kt#Badge),
 * drawn as the launcher draws its dot ([DotMark]): DotRenderer's left dot, the side the notification dot leaves free, at the top start of the
 * icon, mirrored to the top right in a right to left layout (Trebuchet's BubbleView takes the same left dot by mDrawParams.leftAlign). Its
 * description is read with the cell's.
 * not ported: Badge's own layout (its Row at BadgeTokens.Size: the mark takes DotRenderer's SIZE_PERCENTAGE and ring so that both marks match;
 * BadgedBox's place is DotRenderer's left dot), its content, contentColor, LargeSize, LargeShape, BadgeWithContentHorizontalPadding and
 * ProvideContentColorTextStyle (the mark carries no number).
 */
@Composable
fun UpdateMark(shape: Shape, size: Dp, modifier: Modifier = Modifier) {
    val leftAlign = LocalLayoutDirection.current != LayoutDirection.Rtl
    DotMark(shape, size, leftAlign, BadgeDefaults.containerColor, stringResource(R.string.update_waiting), modifier)
}

/**
 * DotRenderer.draw: the dot centred on the point of the shape nearest the top corner of its side (params.leftAlign ? mLeftDotPosition :
 * mRightDotPosition, [leftDotPosition] and [rightDotPosition]), moved inward when it would leave the icon's bounds (the offsetX and offsetY clamps
 * against the canvas bounds, the box of the icon here), scaled by params.scale about its centre, then the circle in params.dotColor. The icon is
 * the whole canvas, so iconBounds.left + iconBounds.width() * dotPosition[0] is the point itself, in pixels.
 * (https://raw.githubusercontent.com/LineageOS/android_frameworks_libs_systemui/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/DotRenderer.java#draw)
 * not ported: draw's shadow bitmap (mBackgroundWithShadow, ShadowGenerator's pill: a ring of the surface colour under the dot instead, its
 * 1.5 dp taking the shadow's place in mBitmapOffset) and DrawParams' appColor (no predicted apps).
 */
@Composable
private fun DotMark(
    shape: Shape,
    size: Dp,
    leftAlign: Boolean,
    dotColor: Color,
    description: String,
    modifier: Modifier,
    dotScale: () -> Float = { 1f }
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val pathSize = with(density) { size.toPx() }
    // DotRenderer's constructor finds both points once on the icon's shape; here when the shape, the size or the side changes.
    val dotPosition = remember(shape, pathSize, layoutDirection, leftAlign) {
        val iconShapePath = shapePath(shape, pathSize, layoutDirection, density)
        if (leftAlign) leftDotPosition(iconShapePath, pathSize) else rightDotPosition(iconShapePath, pathSize)
    }
    val ringColor = MaterialTheme.colorScheme.surface
    Canvas(modifier.size(size).semantics { contentDescription = description }) {
        // mCircleRadius: SIZE_PERCENTAGE of the icon, one pixel at least (MIN_DOT_SIZE).
        val circleRadius = (DOT_SIZE * this.size.width / 2f).coerceAtLeast(1f)
        // mBitmapOffset: minus half of what is drawn under the dot, the ring here.
        val bitmapOffset = -(circleRadius + 1.5.dp.toPx())
        val dotCenterX = dotPosition.x
        val dotCenterY = dotPosition.y
        // Ensure dot fits entirely in canvas clip bounds.
        val canvasBounds = Rect(Offset.Zero, this.size)
        val offsetX = if (leftAlign) {
            max(0f, canvasBounds.left - (dotCenterX + bitmapOffset))
        } else {
            min(0f, canvasBounds.right - (dotCenterX - bitmapOffset))
        }
        val offsetY = max(0f, canvasBounds.top - (dotCenterY + bitmapOffset))
        // We draw the dot relative to its center.
        val center = Offset(dotCenterX + offsetX, dotCenterY + offsetY)
        scale(dotScale(), center) {
            drawCircle(ringColor, -bitmapOffset, center)
            drawCircle(dotColor, circleRadius, center)
        }
    }
}

// The path of the shape at the size shown (all the app's icon shapes are generic paths); a circle otherwise.
private fun shapePath(shape: Shape, px: Float, direction: LayoutDirection, density: Density): Path =
    (shape.createOutline(Size(px, px), direction, density) as? Outline.Generic)?.path ?: Path().apply { addOval(Rect(0f, 0f, px, px)) }

/**
 * getPathPoint, DotRenderer: the point where the shape's edge meets a thin triangle from the icon's centre towards the top corner on the
 * [direction] side (1 right, -1 left): the triangle is cut with the path (Path.Op.INTERSECT) and the first point of what is left taken
 * with a PathMeasure. Here in pixels, not as a part of the size. A shape that gives nothing falls back to the circle's point at 45 degrees.
 */
internal fun dotPosition(path: Path, size: Float, direction: Float): Offset {
    val half = size / 2
    // A small delta so that the triangle is never flat.
    val delta = 1f
    val x = half + direction * half
    val triangle = Path().apply {
        moveTo(half, half)
        lineTo(x + delta * direction, 0f)
        lineTo(x, -delta)
        close()
    }
    val cut = Path.combine(PathOperation.Intersect, triangle, path)
    if (cut.isEmpty) return Offset(half + direction * half * 0.7071f, half - half * 0.7071f)
    return PathMeasure().apply { setPath(cut, false) }.getPosition(0f)
}

/**
 * DotRenderer's constructor keeps "the points on the path that are closest to the top left and right corners", mLeftDotPosition =
 * getPathPoint(iconShapePath, pathSize, -1) and mRightDotPosition = getPathPoint(iconShapePath, pathSize, 1), given back by getLeftDotPosition
 * and getRightDotPosition. Here in pixels of the icon drawn ([dotPosition]), not as parts of its size.
 * (https://raw.githubusercontent.com/LineageOS/android_frameworks_libs_systemui/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/DotRenderer.java#getLeftDotPosition,
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_libs_systemui/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/DotRenderer.java#getRightDotPosition)
 */
internal fun leftDotPosition(path: Path, pathSize: Float): Offset = dotPosition(path, pathSize, -1f)

internal fun rightDotPosition(path: Path, pathSize: Float): Offset = dotPosition(path, pathSize, 1f)
