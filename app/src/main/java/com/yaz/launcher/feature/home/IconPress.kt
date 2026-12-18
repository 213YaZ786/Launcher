package com.yaz.launcher.feature.home

// An app cell's press as the model's: the icon alone grows, the label stays (requests.md point 28).
// https://raw.githubusercontent.com/LineageOS/android_frameworks_libs_systemui/lineage-23.0/iconloaderlib/src/com/android/launcher3/icons/FastBitmapDrawable.java#onStateChange
// (lineage-23.0 has no setIsPressed: onStateChange holds it). On a change of the pressed state the running scale animation is
// cancelled, then, when the scale is not yet where the state puts it, an ObjectAnimator takes SCALE from where it is to PRESSED_SCALE (pressed) or
// 1 (released) in CLICK_FEEDBACK_DURATION, with ACCEL pressing and DEACCEL releasing. Here mScale is an Animatable, mScaleAnimation the Job
// running it (cancel() cancels it), animateTo the ObjectAnimator from the current value. The cell's clickable and its remember function are in
// ui/component/Pop.kt (rememberIconPress, iconClickable).
// not ported: HOVERED_SCALE, HOVER_FEEDBACK_DURATION, HOVER_EMPHASIZED_DECELERATE_INTERPOLATOR, mIsHovered, sFlagHoverEnabled (no hover on a
// phone's home: the flag is off in the model too), the isVisible() branch of onStateChange (a cell drawn is visible; one off screen is not composed),
// setIsDisabled, setBadge, getAnimatedScale, resetScale, drawInternal, onBoundsChange, getAlpha, setAlpha, getColorFilter, setColorFilter,
// isStateful, setFilterBitmap, getIntrinsicWidth, getIntrinsicHeight, getMinimumWidth, getMinimumHeight
// (the icon's drawing is AppIcon's: HomeParts.kt)
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** FastBitmapDrawable.PRESSED_SCALE. */
internal const val PRESSED_SCALE = 1.1f

/** FastBitmapDrawable.CLICK_FEEDBACK_DURATION, in ms. */
internal const val CLICK_FEEDBACK_DURATION = 200

// FastBitmapDrawable.ACCEL, an AccelerateInterpolator of factor 1: x squared.
private val ACCEL = Easing { it * it }

// FastBitmapDrawable.DEACCEL, a DecelerateInterpolator of factor 1: 1 - (1 - x) squared.
private val DEACCEL = Easing { 1f - (1f - it) * (1f - it) }

/** FastBitmapDrawable.SCALE as the tests read it (the property's get, mScale). */
internal val SCALE = SemanticsPropertyKey<() -> Float>("SCALE")
internal var SemanticsPropertyReceiver.scale by SCALE

/** One cell's icon drawable state: [mIsPressed], [mScale] and [mScaleAnimation] of FastBitmapDrawable. */
@Stable
class IconPress internal constructor(private val scope: CoroutineScope) {
    internal val source = MutableInteractionSource()
    private var mIsPressed = false
    private val mScale = Animatable(1f)
    private var mScaleAnimation: Job? = null

    /** Given to the cell's icon alone: it grows with [mScale], read in the draw phase (SCALE's set). */
    val icon: Modifier = Modifier.graphicsLayer {
        scaleX = mScale.value
        scaleY = mScale.value
    }

    /** On the cell's own node, for the tests (SCALE's get): a node of its own around the icon would move the icon's place in the tree. */
    internal val reading: Modifier = Modifier.semantics { scale = { mScale.value } }

    /** FastBitmapDrawable.onStateChange, the pressed state alone. */
    internal fun onStateChange(isPressed: Boolean) {
        if (mIsPressed != isPressed) {
            mScaleAnimation?.cancel()
            val endScale = if (isPressed) PRESSED_SCALE else 1f
            if (mScale.value != endScale) {
                val interpolator = if (isPressed) ACCEL else DEACCEL
                val duration = CLICK_FEEDBACK_DURATION
                mScaleAnimation = scope.launch { mScale.animateTo(endScale, tween(duration, easing = interpolator)) }
            }
            mIsPressed = isPressed
        }
    }
}
