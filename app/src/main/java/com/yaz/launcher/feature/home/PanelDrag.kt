package com.yaz.launcher.feature.home

// The drag state of the panels. AnchoredDraggableState and Modifier.anchoredDraggable are Compose's official recipe
// (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling, "Anchored draggable"): one state
// with anchors, set when the layout is measured, the offset read to place what follows the finger.
// The nested scroll connection that hands a list's leftover drag to the state is Material 3's sheet way
// (androidx material3 SheetDefaults.kt, ConsumeSwipeWithinBottomSheetBoundsNestedScrollConnection:
// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt),
// written for either axis and either way out: a drag the list cannot use moves the panel (onPostScroll), a drag back first
// returns the panel to its open place (onPreScroll), and the fling settles the state (onPreFling, onPostFling).
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.yaz.launcher.data.settings.PanelKind

/** The horizontal places of the two side panels: one in from the left, one in from the right. */
enum class Side { LEFT, CLOSED, RIGHT }

/** The vertical places of the bottom panel. */
enum class Sheet { CLOSED, OPEN }

/** An edge of the screen a panel comes in from; [NONE] is none (the screenshot tests start with one open). */
enum class Panel { NONE, LEFT, RIGHT, BOTTOM }

/** Which panel each edge holds: what a swipe right, a swipe left and a swipe up open. */
data class PanelLayout(
    val left: PanelKind = PanelKind.NONE,
    val right: PanelKind = PanelKind.APPS,
    val bottom: PanelKind = PanelKind.RECENTS
) {
    /** What the panel on [edge] holds. */
    fun at(edge: Panel): PanelKind = when (edge) {
        Panel.LEFT -> left
        Panel.RIGHT -> right
        Panel.BOTTOM -> bottom
        Panel.NONE -> PanelKind.NONE
    }
}

/** The offset, 0 until the anchors are set. */
internal fun AnchoredDraggableState<*>.offsetOrZero(): Float = offset.let { if (it.isNaN()) 0f else it }

// The release thresholds of Trebuchet's touch controllers.
/** LauncherAnimUtils.SUCCESS_TRANSITION_PROGRESS, the share of the travel that commits any other transition (lineage-22.2, src/com/android/launcher3/LauncherAnimUtils.java). */
private const val SUCCESS_TRANSITION_PROGRESS = 0.5f

/** LauncherAnimUtils.TABLET_BOTTOM_SHEET_SUCCESS_TRANSITION_PROGRESS, the share that commits the Apps sheet on a tablet. */
private const val TABLET_BOTTOM_SHEET_SUCCESS_TRANSITION_PROGRESS = 0.3f

/** AllAppsSwipeController.ALL_APPS_STATE_TRANSITION_MANUAL: opening Apps on a phone needs more than 0.4 of the travel, closing it more than 1 - 0.4. */
private const val ALL_APPS_STATE_TRANSITION_MANUAL = 0.4f

/**
 * The share of the travel a release must pass to commit, as AbstractStateChangeTouchController.onDragEnd chooses `successTransitionProgress`
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java):
 * on a tablet 0.3 whenever Apps is one end; on a phone 0.4 from home to Apps and 1 - 0.4 from Apps to home; 0.5 for the rest (Recents,
 * Trebuchet's Overview). [fromApps] and [toApps] say that the end the drag comes from, or goes to, is the Apps panel; the other end is
 * always home (closed) or Recents here, as the panels are neighbours of the closed place.
 */
internal fun successProgress(tablet: Boolean, fromApps: Boolean, toApps: Boolean): Float = when {
    tablet && (toApps || fromApps) -> TABLET_BOTTOM_SHEET_SUCCESS_TRANSITION_PROGRESS
    !tablet && toApps -> ALL_APPS_STATE_TRANSITION_MANUAL
    !tablet && fromApps -> 1 - ALL_APPS_STATE_TRANSITION_MANUAL
    else -> SUCCESS_TRANSITION_PROGRESS
}

/**
 * Trebuchet's fling speed: BaseSwipeDetector.isFling is `abs(velocity) > mReleaseVelocity`, mReleaseVelocity being the pixel size of
 * R.dimen.base_swift_detector_fling_release_velocity (1dp, res/values/dimens.xml), compared with a velocity in pixels per millisecond
 * (computeCurrentVelocity(1000) / 1000): 1 dp per ms. Here the velocities are in pixels per second: [pxPerDp] times 1000.
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/BaseSwipeDetector.java)
 */
internal fun flingVelocityPx(pxPerDp: Float): Float = pxPerDp * 1000f

/** BaseSwipeDetector.ANIMATION_DURATION, in ms. */
private const val ANIMATION_DURATION = 1200f

/**
 * BaseSwipeDetector.calculateDuration: the settle's length, shorter for a faster release (`velocity` in px per ms) and for less travel left
 * (`progressNeeded`, the share of the segment between two anchors); never under 100 ms. The original has no other clamp.
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/BaseSwipeDetector.java#calculateDuration)
 */
internal fun calculateDuration(velocity: Float, progressNeeded: Float): Long {
    // TODO: make these values constants after tuning.
    val velocityDivisor = max(2f, abs(0.5f * velocity))
    val travelDistance = max(0.2f, progressNeeded)
    return max(100f, ANIMATION_DURATION / velocityDivisor * travelDistance).toLong()
}

/** Interpolators.FAST_FLING_PX_MS, the speed in px per ms over which a settle uses the quintic curve. */
private const val FAST_FLING_PX_MS = 10f

/** Interpolators.SCROLL. */
private val SCROLL = Easing { t ->
    val u = t - 1.0f
    u * u * u * u * u + 1
}

/** Interpolators.SCROLL_CUBIC. */
private val SCROLL_CUBIC = Easing { t ->
    val u = t - 1.0f
    u * u * u + 1
}

/**
 * Interpolators.scrollInterpolatorForVelocity: the curve of the settle, `velocity` in px per ms.
 * (https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/animationlib/src/com/android/app/animation/Interpolators.java#scrollInterpolatorForVelocity)
 */
internal fun scrollInterpolatorForVelocity(velocity: Float): Easing = if (abs(velocity) > FAST_FLING_PX_MS) SCROLL else SCROLL_CUBIC

/**
 * The animation after a release, as AbstractStateChangeTouchController.onDragEnd sets it: `duration = calculateDuration(velocity,
 * endProgress - progress)` (the share of the segment left to [target]; none when it is already there) with `scrollInterpolatorForVelocity`
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#onDragEnd).
 * [velocityPxPerSecond] is Compose's (px per second); the detector's is px per ms (computeCurrentVelocity(1000) / 1000). The segment is the one
 * between the anchors around the offset; on an anchor, the way to [target].
 */
internal fun <T> AnchoredDraggableState<T>.settleSpec(target: T, velocityPxPerSecond: Float): AnimationSpec<Float> {
    val velocity = velocityPxPerSecond / 1000f
    val offset = offsetOrZero()
    val lowAt = anchors.anchorInWay(offset, false)?.let { anchors.positionOf(it) } ?: offset
    val highAt = anchors.anchorInWay(offset, true)?.let { anchors.positionOf(it) } ?: offset
    val left = abs(anchors.positionOf(target) - offset)
    val segment = if (lowAt == highAt) left else abs(highAt - lowAt)
    val progressNeeded = if (segment == 0f || left.isNaN()) 0f else left / segment
    val duration = if (progressNeeded <= 0f) 0L else calculateDuration(velocity, progressNeeded)
    // Kept off the theme's motion scheme on purpose: this settle continues a drag that followed the finger, so its length and curve come from
    // the release's speed (Trebuchet's physics), as a spring of fixed stiffness could not.
    return tween(duration.toInt(), easing = scrollInterpolatorForVelocity(velocity))
}

/**
 * The anchor nearest [position] in the way [searchUpwards] names (greater positions when true), searched by position: null when none lies
 * that way. [inclusive] counts an anchor at [position] itself, [closestAnchor]'s `delta < 0` cut; the library's keeps the last anchor
 * when every distance is infinite (`distance <= minDistance`), so a way with no anchor answered the last one declared.
 * (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/AnchoredDraggable.kt#closestAnchor)
 * not ported: closestAnchor(position) without a way (nothing here asks for the nearest in both ways)
 */
internal fun <T> DraggableAnchors<T>.anchorInWay(position: Float, searchUpwards: Boolean, inclusive: Boolean = true): T? {
    var minAnchorIndex = -1
    var minDistance = Float.POSITIVE_INFINITY
    for (index in 0 until size) {
        val anchorPosition = positionAt(index)
        val delta = if (searchUpwards) anchorPosition - position else position - anchorPosition
        if (delta.isNaN() || delta < 0f || (delta == 0f && !inclusive)) continue
        if (delta < minDistance) {
            minAnchorIndex = index
            minDistance = delta
        }
    }
    if (minAnchorIndex == -1) return null
    return anchorAt(minAnchorIndex)
}

internal const val DIRECTION_POSITIVE = 1 shl 0
internal const val DIRECTION_NEGATIVE = 1 shl 1
internal const val DIRECTION_BOTH = DIRECTION_NEGATIVE or DIRECTION_POSITIVE

/** SingleAxisSwipeDetector.Direction, VERTICAL and HORIZONTAL (positive is up and right). */
internal enum class Direction {
    VERTICAL, HORIZONTAL;

    fun isPositive(displacement: Float): Boolean = if (this == VERTICAL) displacement < 0 else displacement > 0

    fun isNegative(displacement: Float): Boolean = if (this == VERTICAL) displacement > 0 else displacement < 0

    /** Returns the part of the given point that is relevant to this direction. */
    fun extractDirection(direction: Offset): Float = if (this == VERTICAL) direction.y else direction.x

    fun extractOrthogonalDirection(direction: Offset): Float = if (this == VERTICAL) direction.x else direction.y
}

/**
 * SingleAxisSwipeDetector.shouldScrollStart: a drag along [mDir] starts only once its displacement along the axis passes the touch slop
 * (times [mTouchSlopMultiplier]) and the displacement across it, and the way is one the client wants ([mScrollDirections]); a diagonal swipe
 * starts nothing along an axis it does not follow.
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/SingleAxisSwipeDetector.java#shouldScrollStart)
 */
internal fun shouldScrollStart(
    mDir: Direction,
    displacement: Offset,
    mTouchSlop: Float,
    mScrollDirections: Int = DIRECTION_BOTH,
    mTouchSlopMultiplier: Float = 1f
): Boolean {
    // Reject cases where the angle or slop condition is not met.
    val minDisplacement = max(mTouchSlop * mTouchSlopMultiplier, abs(mDir.extractOrthogonalDirection(displacement)))
    if (abs(mDir.extractDirection(displacement)) < minDisplacement) {
        return false
    }

    // Check if the client is interested in scroll in current direction.
    val displacementComponent = mDir.extractDirection(displacement)
    return canScrollNegative(mScrollDirections, mDir, displacementComponent) || canScrollPositive(mScrollDirections, mDir, displacementComponent)
}

private fun canScrollNegative(mScrollDirections: Int, mDir: Direction, displacement: Float): Boolean =
    (mScrollDirections and DIRECTION_NEGATIVE) > 0 && mDir.isNegative(displacement)

private fun canScrollPositive(mScrollDirections: Int, mDir: Direction, displacement: Float): Boolean =
    (mScrollDirections and DIRECTION_POSITIVE) > 0 && mDir.isPositive(displacement)

/** Draggable.kt's HorizontalAngleUpperBounds: foundation's nested draggables give a drag to the horizontal one up to 30 degrees from the x axis, else to the vertical one. */
private const val HORIZONTAL_ANGLE_UPPER_BOUNDS = 30

/**
 * Keeps a swipe to its axis while nothing is open. Foundation's nested draggables (the side panels' horizontal one, the bottom panel's vertical
 * one) split a drag at 30 degrees from the x axis; Trebuchet's detectors ask [shouldScrollStart], which needs the along displacement to reach
 * the across one (45 degrees). In between, a drag the vertical draggable would take but [shouldScrollStart] refuses is consumed on the Initial
 * pass, so no draggable has it: it starts when the finger comes out of that band, as BaseSwipeDetector.onTouchEvent tests shouldScrollStart on
 * every ACTION_MOVE until the drag starts (and keeps the drag once started: the gate then lets everything through). The events are otherwise
 * left alone. [active] is read when the finger goes down.
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/BaseSwipeDetector.java#onTouchEvent)
 */
internal fun Modifier.singleAxisSwipeGate(active: () -> Boolean): Modifier = pointerInput(Unit) {
    val mTouchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val detector = BaseSwipeDetector(down)
        var idle = active()
        // BaseSwipeDetector.mState: DRAGGING once the drag may start.
        var dragging = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!detector.onTouchEvent(event)) break
            if (idle && !dragging && detector.isMove) {
                val mDisplacement = detector.mDisplacement
                val angle = atan2(abs(mDisplacement.y), abs(mDisplacement.x)) * (180f / PI.toFloat())
                val mDir = if (angle <= HORIZONTAL_ANGLE_UPPER_BOUNDS) Direction.HORIZONTAL else Direction.VERTICAL
                if (abs(mDir.extractDirection(mDisplacement)) > mTouchSlop) {
                    if (shouldScrollStart(mDir, mDisplacement, mTouchSlop)) dragging = true else detector.activeChange(event)?.consume()
                }
            }
        }
    }
}

/**
 * BaseSwipeDetector.onTouchEvent's bookkeeping of the pointer that drags: ACTION_DOWN starts it ([mActivePointerId], [mDownPos], [mLastPos]),
 * ACTION_MOVE sets [mDisplacement] from the active pointer, and ACTION_POINTER_UP of the active pointer hands the drag to the remaining one, whose
 * position becomes the new down so the displacement carries on from where it was ("mDownPos.set(ev.getX(newPointerIdx) - (mLastPos.x -
 * mDownPos.x), ...)"). Compose's events list every pointer, the lifted one marked as up: [onTouchEvent] says whether the gesture goes on.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/BaseSwipeDetector.java#onTouchEvent
 * not ported: the velocity tracker, the scroll state machine with its listener (the draggables of Compose settle and report), mIsRtl (the home's
 * frame is left to right), the trackpad flag (no trackpad gesture is read here), mIgnoreSlopWhenSettling (the draggable's own)
 */
internal class BaseSwipeDetector(down: PointerInputChange) {
    private val INVALID_POINTER_ID = -1

    // ACTION_DOWN: mActivePointerId = ev.getPointerId(0); mDownPos.set(ev.getX(), ev.getY()); mLastPos.set(mDownPos); mDisplacement.set(0, 0)
    var mActivePointerId = down.id
        private set
    var mDownPos: Offset = down.position
        private set
    var mLastPos: Offset = down.position
        private set
    var mDisplacement: Offset = Offset.Zero
        private set

    /** True when the last event was an ACTION_MOVE of the active pointer, the one the displacement is judged on. */
    var isMove = false
        private set

    /** The active pointer's change in [ev]. */
    fun activeChange(ev: PointerEvent): PointerInputChange? = ev.changes.firstOrNull { it.id == mActivePointerId }

    /** Reads [ev]; false once the last pointer is up (ACTION_UP or ACTION_CANCEL), the gesture over. */
    fun onTouchEvent(ev: PointerEvent): Boolean {
        isMove = false
        // The action a Compose event stands for: a pointer that went up with another one still down is ACTION_POINTER_UP, the last one ACTION_UP.
        val ptrIdx = ev.changes.indexOfFirst { it.changedToUpIgnoreConsumed() }
        if (ptrIdx >= 0) {
            // case MotionEvent.ACTION_POINTER_UP:
            val ptrId = ev.changes[ptrIdx].id
            val newPointerIdx = ev.changes.indexOfFirst { it.id != ptrId && it.pressed }
            // case MotionEvent.ACTION_CANCEL, ACTION_UP: the gesture is over.
            if (newPointerIdx < 0) return false
            if (ptrId == mActivePointerId) {
                mDownPos = ev.changes[newPointerIdx].position - (mLastPos - mDownPos)
                mLastPos = ev.changes[newPointerIdx].position
                mActivePointerId = ev.changes[newPointerIdx].id
            }
            return true
        }
        // case MotionEvent.ACTION_MOVE:
        val pointerIndex = ev.changes.indexOfFirst { it.id == mActivePointerId }
        if (pointerIndex == INVALID_POINTER_ID) return false
        mDisplacement = ev.changes[pointerIndex].position - mDownPos
        isMove = true
        mLastPos = ev.changes[pointerIndex].position
        return true
    }
}

/**
 * Decides once per gesture, at its down, which axes the panels' drags may take, as Trebuchet's AbstractStateChangeTouchController does:
 * at ACTION_DOWN `mNoIntercept = !canInterceptTouch(ev)`, then `getSwipeDirection()` gives the directions the detector will detect, and the
 * detector is never switched on or off in the middle of a gesture. Here the draggables keep their `enabled` to the panels' state, so no
 * recomposition has to catch up with a down already dispatched; along an axis [canInterceptTouch] refuses, the moves are consumed on the Initial
 * pass once they pass the touch slop (the way [singleAxisSwipeGate] consumes), so no draggable has them. [canInterceptTouch] gets the place of
 * the down, the size of the box and the axis. AllAppsSwipeController.canInterceptTouch is its model.
 * [leavesState] is getTargetState(fromState, towardPositive) != fromState: getSwipeDirection detects only the directions that lead to another
 * state, the other ways being consumed once past the slop
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#getSwipeDirection,
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState).
 * The pointer events are read as
 * Compose's drag detector does (awaitTouchSlopOrCancellation).
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#onControllerInterceptTouchEvent,
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AllAppsSwipeController.java#canInterceptTouch,
 * https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/DragGestureDetector.kt#awaitTouchSlopOrCancellation)
 */
@Composable
internal fun Modifier.onControllerInterceptTouchEvent(
    leavesState: (ev: Offset, size: IntSize, mDir: Direction, isDragTowardPositive: Boolean) -> Boolean
): Modifier {
    val latest by rememberUpdatedState(leavesState)
    return pointerInput(Unit) {
        val mTouchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val ev = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val mDownPos = ev.position
            val detector = BaseSwipeDetector(ev)
            // getSwipeDirection: only the directions that lead to another state (getTargetState(fromState, towardPositive) != fromState), none
            // when the axis is refused.
            fun getSwipeDirection(mDir: Direction): Int {
                var swipeDirection = 0
                if (latest(mDownPos, size, mDir, true)) swipeDirection = swipeDirection or DIRECTION_POSITIVE
                if (latest(mDownPos, size, mDir, false)) swipeDirection = swipeDirection or DIRECTION_NEGATIVE
                return swipeDirection
            }
            var isDraggingOrSettling = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!detector.onTouchEvent(event)) break
                if (!isDraggingOrSettling && detector.isMove) {
                    // The displacement is the active pointer's: another finger takes the drag over when the first one lifts.
                    val mDisplacement = detector.mDisplacement
                    val angle = atan2(abs(mDisplacement.y), abs(mDisplacement.x)) * (180f / PI.toFloat())
                    val mDir = if (angle <= HORIZONTAL_ANGLE_UPPER_BOUNDS) Direction.HORIZONTAL else Direction.VERTICAL
                    val directionsToDetectScroll = getSwipeDirection(mDir)
                    val along = mDir.extractDirection(mDisplacement)
                    // The way the finger goes, when the detector will not detect it: the draggables must not have it (Trebuchet's detector
                    // never reports it, so no controller moves; here the draggables are always listening).
                    val unwanted = (mDir.isPositive(along) && (directionsToDetectScroll and DIRECTION_POSITIVE) == 0) ||
                        (mDir.isNegative(along) && (directionsToDetectScroll and DIRECTION_NEGATIVE) == 0)
                    if (unwanted) {
                        if (abs(along) > mTouchSlop) detector.activeChange(event)?.consume()
                    } else if (shouldScrollStart(mDir, mDisplacement, mTouchSlop, directionsToDetectScroll)) {
                        isDraggingOrSettling = true
                    }
                }
            }
        }
    }
}

/**
 * Where a release ends, after AbstractStateChangeTouchController.onDragEnd (the same file as [successProgress]): the transition runs between
 * two neighbouring anchors, `from` (the state the drag started in) and `to`. A fling (faster than [flingVelocity], px/s) goes to `to` if it
 * points that way, else back to `from`; without a fling the drag commits to `to` when its progress passes [success]
 * (`interpolatedProgress > successTransitionProgress`, linear here as AllAppsSwipeController's ALL_APPS_VERTICAL_PROGRESS_MANUAL), else it
 * returns to `from`. Difference: Trebuchet keeps `mFromState` in the controller; here it is the state's [AnchoredDraggableState.settledValue],
 * or the end of the segment nearer to it when the drag has crossed an anchor (reinitCurrentAnimation takes the reached state as the new from).
 * Its FlingBlockCheck (a fling blocked at the start of a drag from home) is not ported.
 * The next anchor in a fling's way is searched by position ([anchorInWay]); none that way and the panel stays.
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#onDragEnd)
 */
internal fun <T> AnchoredDraggableState<T>.releaseTarget(velocity: Float, flingVelocity: Float, success: (from: T, to: T) -> Float): T {
    val offset = offsetOrZero()
    val low = anchors.anchorInWay(offset, false) ?: return settledValue
    val high = anchors.anchorInWay(offset, true) ?: return settledValue
    val fling = abs(velocity) > flingVelocity
    val lowAt = anchors.positionOf(low)
    val highAt = anchors.positionOf(high)
    if (lowAt == highAt) {
        // On an anchor: a fling leaves it towards the next one strictly beyond it (progress <= 0 in onDragEnd), anything else stays; no
        // anchor that way, the panel stays where it is (getTargetState answers fromState).
        val next = if (fling) anchors.anchorInWay(offset, velocity > 0f, inclusive = false) else null
        return next ?: low
    }
    val settledAt = anchors.positionOf(settledValue)
    val from = when {
        settledValue == low -> low
        settledValue == high -> high
        settledAt.isNaN() -> low
        abs(settledAt - lowAt) <= abs(settledAt - highAt) -> low
        else -> high
    }
    val to = if (from == low) high else low
    val fromAt = if (from == low) lowAt else highAt
    val toAt = if (from == low) highAt else lowAt
    val progress = abs(offset - fromAt) / abs(toAt - fromAt)
    return if (fling) {
        if ((velocity > 0f) == (toAt > fromAt)) to else from
    } else {
        if (progress > success(from, to)) to else from
    }
}

/**
 * The fling of the two panel states: [releaseTarget]'s end reached on [settleSpec] (Trebuchet's onDragEnd animates the progress from where
 * it is to the end, for a duration the velocity and the travel left give). A FlingBehavior is Compose's hook of Modifier.anchoredDraggable
 * (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling); its body follows foundation's
 * snapFlingBehavior, which also runs `animate` and moves the offset by `scrollBy`
 * (https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/snapping/SnapFlingBehavior.kt).
 * The built-in anchoredDraggableFlingBehavior has no velocity threshold to set (a fixed 125 dp/s), hence this one.
 */
internal fun <T> releaseFlingBehavior(
    state: AnchoredDraggableState<T>,
    flingVelocity: Float,
    success: (from: T, to: T) -> Float
): FlingBehavior = object : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val start = state.requireOffset()
        val target = state.releaseTarget(initialVelocity, flingVelocity, success)
        val end = state.anchors.positionOf(target)
        var last = start
        animate(start, end, initialVelocity, state.settleSpec(target, initialVelocity)) { value, _ ->
            scrollBy(value - last)
            last = value
        }
        return 0f
    }
}

/**
 * Closes the Apps panel open on [open] (left or right) with the drag the grid leaves over: at the grid's edge on the closing side, it
 * cannot go further and the panel follows the finger out; elsewhere the grid takes the swipe.
 */
internal fun AnchoredDraggableState<Side>.closeWithScroll(
    open: Side,
    flingVelocity: Float,
    success: (from: Side, to: Side) -> Float,
    gridAtEdge: () -> Boolean
): NestedScrollConnection =
    // The panel closes towards its edge: to the right for the right panel (+1), to the left for the left one (-1).
    closeConnection(open, if (open == Side.RIGHT) 1f else -1f, vertical = false, flingVelocity = flingVelocity, success = success, gridAtEdge = gridAtEdge)

/**
 * Closes the Apps panel open at the bottom with the drag the vertical grid leaves over: the grid at its top cannot go further down, so the
 * panel follows the finger down; a drag up inside the grid scrolls it. The panel closes downwards (+1), as Trebuchet's drawer closes by a
 * downward drag only once its list is at the top (AllAppsSwipeController.canInterceptTouch asks shouldContainerScroll,
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AllAppsSwipeController.java).
 */
internal fun AnchoredDraggableState<Sheet>.closeWithScrollDown(
    flingVelocity: Float,
    success: (from: Sheet, to: Sheet) -> Float,
    gridAtEdge: () -> Boolean
): NestedScrollConnection = closeConnection(Sheet.OPEN, 1f, vertical = true, flingVelocity = flingVelocity, success = success, gridAtEdge = gridAtEdge)

// The connection of Material 3's ConsumeSwipeWithinBottomSheetBoundsNestedScrollConnection (SheetDefaults.kt, vertical and closing downwards there): [vertical] picks the
// axis, [out] the sign of the way out (+1 down or right, -1 left), [open] and [closed] the two places of the state.
// Whether the panel may close is decided at the gesture's start, as Trebuchet's AllAppsSwipeController does (canInterceptTouch asks
// getAppsView().shouldContainerScroll(ev) when the touch goes down, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AllAppsSwipeController.java):
// [gridAtEdge] is read at the first scroll of a gesture (the grid has taken nothing of it yet) and kept until the fling ends. A gesture that began with
// the grid away from its edge never moves the panel: the grid stops at its edge and the leftover drag and fling are left unconsumed, and the panel
// closes only with a new gesture that begins at the edge.
private fun <T> AnchoredDraggableState<T>.closeConnection(
    open: T,
    out: Float,
    vertical: Boolean,
    flingVelocity: Float,
    success: (from: T, to: T) -> Float,
    gridAtEdge: () -> Boolean
): NestedScrollConnection = object : NestedScrollConnection {

    private val openAt: Float get() = anchors.positionOf(open)

    // Set at the first user scroll of a gesture, cleared when its fling ends.
    private var begun = false
    private var mayClose = false

    // The component on the state's axis, as Material 3's Offset.toFloat() and Velocity.toFloat() in
    // ConsumeSwipeWithinBottomSheetBoundsNestedScrollConnection (https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt);
    // the velocity one is a plain function, as the two extensions share one JVM signature.
    private fun Offset.along(): Float = if (vertical) y else x
    private fun alongVelocity(v: Velocity): Float = if (vertical) v.y else v.x
    private fun offsetOf(value: Float): Offset = if (vertical) Offset(0f, value) else Offset(value, 0f)
    private fun velocityOf(value: Float): Velocity = if (vertical) Velocity(0f, value) else Velocity(value, 0f)

    // settleWith, after Material 3's SheetState.settle (https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt)
    // for the animation, and Trebuchet's AbstractStateChangeTouchController.onDragEnd for the end: Trebuchet's fling speed (1 dp per ms) goes the
    // way it points, any other release commits by the share of the travel passed ([releaseTarget], [successProgress]), where it used the
    // platform's minimum fling and the nearest anchor. The state is built without specs (its snapAnimationSpec is never set and throws):
    // the spec is [settleSpec], the duration Trebuchet's BaseSwipeDetector.calculateDuration gives for the velocity and the travel left.
    private suspend fun settleWith(velocity: Float) {
        val target = releaseTarget(velocity, flingVelocity, success)
        animateTo(target, settleSpec(target, velocity))
    }

    private fun partlyClosed(): Boolean = (offsetOrZero() - openAt) * out > 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && !begun) {
            begun = true
            mayClose = gridAtEdge()
        }
        val delta = available.along()
        return if (delta * out < 0f && source == NestedScrollSource.UserInput && partlyClosed()) offsetOf(dispatchRawDelta(delta)) else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val delta = available.along()
        return if (delta * out > 0f && source == NestedScrollSource.UserInput && mayClose) offsetOf(dispatchRawDelta(delta)) else Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val velocity = alongVelocity(available)
        return if (velocity * out < 0f && partlyClosed()) {
            settleWith(velocity)
            velocityOf(velocity)
        } else {
            Velocity.Zero
        }
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val allowed = mayClose || partlyClosed()
        // The gesture is over: the next one is judged again at its start.
        begun = false
        mayClose = false
        if (!allowed) return Velocity.Zero
        settleWith(alongVelocity(available))
        return velocityOf(alongVelocity(available))
    }
}

/** ActivityAllAppsContainerView.PULL_MULTIPLIER: the share of the overshoot that the container's edge effect takes as a pull. */
private const val PULL_MULTIPLIER = .02f

// EdgeEffect's stretch constants (its spring: NATURAL_FREQUENCY and DAMPING_RATIO; its stretch's intensities).
private const val NATURAL_FREQUENCY = 24.657f
private const val DAMPING_RATIO = 0.98f
private const val LINEAR_STRETCH_INTENSITY = 0.016f
private const val EXP_STRETCH_INTENSITY = 0.016f
private const val SCROLL_DIST_AFFECTED_BY_EXP_STRETCH = 0.33f

/**
 * The edge effect the Apps container pulls (SpringRelativeLayout's mEdgeGlowBottom, its stretch type): [onPull] adds a distance, [onRelease] lets it
 * go back on EdgeEffect's stretch spring, and [stretch] is the intensity the panel is stretched by along its way in (dampStretchVector).
 * Differences: EdgeEffect hands its distance to RenderNode.stretch, hidden from apps, so the panel is scaled about its edge (graphicsLayer,
 * [allAppsStretch]); its glow and alpha (the older glow type) and the displacement argument (where the finger is across the edge) are not used by
 * the stretch.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/EdgeEffect.java#onPull
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/EdgeEffect.java#onRelease
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/EdgeEffect.java#dampStretchVector
 * not ported: onAbsorb (the fling's absorb of addSpringFromFlingUpdateListener: the panels settle on the release's own curve), onPullDistance and
 * getDistance (no nested scroll feeds this effect), draw and update (the stretch is drawn by [allAppsStretch], the glow type has no counterpart),
 * calculateDistanceFromGlowValues (no glow), the linear take-over of updateSpring (the spring alone settles within a frame of it)
 */
class AllAppsPull {
    private var mPullDistance = 0f
    private var pulling = false
    private var recede: Job? = null

    /** The distance, 0 to 1 of the panel's length. */
    var mDistance by mutableFloatStateOf(0f)
        private set

    /** EdgeEffect.onPull(deltaDistance), the stretch type: "Don't allow stretch beyond 1". */
    fun onPull(deltaDistance: Float) {
        recede?.cancel()
        if (!pulling) {
            // Restore the mPullDistance to the fraction it is currently showing -- we want to "catch" the current stretch value.
            mPullDistance = mDistance
            pulling = true
        }
        mPullDistance += deltaDistance
        mPullDistance = min(1f, mPullDistance)
        mDistance = max(0f, mPullDistance)
    }

    /** EdgeEffect.onRelease(): the distance goes back to 0 on the stretch spring, started in [scope]. */
    fun onRelease(scope: CoroutineScope) {
        mPullDistance = 0f
        if (!pulling) return
        pulling = false
        recede = scope.launch {
            animate(mDistance, 0f, 0f, spring(DAMPING_RATIO, NATURAL_FREQUENCY * NATURAL_FREQUENCY)) { value, _ -> mDistance = max(0f, value) }
        }
    }

    /** The intensity of the stretch now: EdgeEffect.dampStretchVector of the distance. */
    val stretch: Float get() = dampStretchVector(mDistance)

    private fun dampStretchVector(normalizedVec: Float): Float {
        val sign = if (normalizedVec > 0) 1f else -1f
        val overscroll = abs(normalizedVec)
        val linearIntensity = LINEAR_STRETCH_INTENSITY * overscroll
        val scalar = Math.E / SCROLL_DIST_AFFECTED_BY_EXP_STRETCH
        val expIntensity = EXP_STRETCH_INTENSITY * (1 - exp(-overscroll * scalar))
        return sign * (linearIntensity + expIntensity).toFloat()
    }
}

/** The pulls of the three edges that can hold the Apps panel. */
class AllAppsPulls {
    val left = AllAppsPull()
    val right = AllAppsPull()
    val bottom = AllAppsPull()
}

/** Stretches the Apps panel by its [pull] about [origin], its edge of entry (the stand-in for RenderNode.stretch, see [AllAppsPull]). */
internal fun Modifier.allAppsStretch(pull: AllAppsPull, vertical: Boolean, origin: TransformOrigin): Modifier = graphicsLayer {
    val vec = pull.stretch
    transformOrigin = origin
    if (vertical) scaleY = 1f + vec else scaleX = 1f + vec
}

/**
 * The drag past the open end of the Apps panel: AbstractStateChangeTouchController's onDrag overshoot branch ("mAllAppsOvershootStarted = true;
 * mLauncher.getAppsView().onPull(progress - 1f, progress - 1f)" once the progress reaches 1 and, dragging on from Apps, -progress once it falls to
 * 0) and onDragEnd's "mAppsView.onRelease()" when the finger lifts. ActivityAllAppsContainerView.onPull scales its arguments by PULL_MULTIPLIER.
 * The progress is the share of the way to [open] the unclamped drag has covered (the state's offset at the down, plus the active pointer's
 * displacement less the touch slop, over the travel), so one expression gives both branches of the original. The events are read on the Initial pass
 * and left alone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#onDrag
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#onDragEnd
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java#onPull
 * Differences: it releases at every end of a drag (the original only when the release settles on Apps, and leaves the stretch otherwise).
 * not ported: mDisplacementShift and reinitCurrentAnimation (one state with anchors, no animation to rebuild), mFlingBlockCheck (point 25's note on
 * FlingBlockCheck), mCurrentAnimation's play fraction (the draggable moves the panel), the speed of the release (onDragEnd's duration is
 * [settleSpec]'s), addSpringFromFlingUpdateListener (the fling's absorb, see [AllAppsPull])
 */
internal fun <T> Modifier.allAppsOvershoot(state: AnchoredDraggableState<T>, open: T, vertical: Boolean, pull: AllAppsPull, enabled: Boolean): Modifier =
    if (!enabled) this else pointerInput(state, open, pull) {
        val mTouchSlop = viewConfiguration.touchSlop
        coroutineScope {
            val scope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val detector = BaseSwipeDetector(down)
                val travel = state.anchors.positionOf(open)
                // mProgressMultiplier: the way in is the way of the open anchor, whose offset is the whole progress.
                val mProgressMultiplier = 1f / travel
                val mStartProgress = state.offsetOrZero() * mProgressMultiplier
                var mAllAppsOvershootStarted = false

                fun onDrag(displacement: Float) {
                    val deltaProgress = mProgressMultiplier * displacement
                    val progress = deltaProgress + mStartProgress
                    if (progress >= 1) {
                        mAllAppsOvershootStarted = true
                        // 1f, value when all apps container hit the top
                        pull.onPull(PULL_MULTIPLIER * (progress - 1f))
                    }
                }

                fun onDragEnd() {
                    if (mAllAppsOvershootStarted) {
                        pull.onRelease(scope)
                        mAllAppsOvershootStarted = false
                    }
                }

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!detector.onTouchEvent(event)) break
                    if (!detector.isMove || travel.isNaN() || travel == 0f) continue
                    val along = if (vertical) detector.mDisplacement.y else detector.mDisplacement.x
                    // The drag starts once the displacement passes the slop, and counts from there.
                    if (abs(along) > mTouchSlop) onDrag(along - sign(along) * mTouchSlop)
                }
                onDragEnd()
            }
        }
    }
