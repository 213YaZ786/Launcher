package com.yaz.launcher.ui.component

// The suite's button press, ported from Store (YAZ/Store at HEAD, ui/component/Pop.kt), itself Files':
// - the press is RoundAction's (ui/component/RoundAction.kt): the surface sinks to 0.88 under the finger on a spring of damping 0.45
//   and stiffness 700, read from the clickable's interaction source
//   (https://developer.android.com/develop/ui/compose/touch-input/user-interactions/handling-interactions).
// Added to Store's: a long press (combinedClickable, https://developer.android.com/develop/ui/compose/touch-input/pointer-input/tap-and-press).
// The apps' cells use iconClickable below, not the sink; the entrance pop of Store's file is gone (no model has it, point 28).
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.yaz.launcher.feature.home.IconPress

/**
 * A cell's [IconPress] (feature/home/IconPress.kt), fed by the pressed state of its clickable's source as sinkClickable reads it
 * (https://raw.githubusercontent.com/213YaZ786/Store/main/app/src/main/java/com/yaz/store/ui/component/Pop.kt#sinkClickable): the icon
 * alone grows, the cell stays (point 28).
 */
@Composable
fun rememberIconPress(): IconPress {
    val scope = rememberCoroutineScope()
    val press = remember { IconPress(scope) }
    val isPressed by press.source.collectIsPressedAsState()
    LaunchedEffect(isPressed) { press.onStateChange(isPressed) }
    return press
}

/**
 * sinkClickable without the sink and without a click label (BubbleTextView sets none): a cell's tap and long press on [press]'s source, the
 * haptic tick of every tap
 * (https://raw.githubusercontent.com/213YaZ786/Store/main/app/src/main/java/com/yaz/store/ui/component/Pop.kt#sinkClickable).
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.iconClickable(press: IconPress, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val haptics = rememberHaptics()
    press.reading.combinedClickable(
        interactionSource = press.source,
        indication = null,
        role = Role.Button,
        onLongClick = onLongClick,
        onClick = {
            haptics.tick()
            onClick()
        }
    )
}

/**
 * A tap target that sinks a little under the finger (RoundAction's press), with the haptic tick of every tap, and a long press
 * when [onLongClick] is given; [tick] false when the tap's result gives its own haptic (an edge tab's panel opening, requests.md point 25).
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.sinkClickable(
    label: String,
    depth: Float = 0.88f,
    onLongClick: (() -> Unit)? = null,
    tick: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val haptics = rememberHaptics()
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // The press is a scale: the theme's fast spatial spring (Material 3 Expressive's motion scheme) in place of damping 0.45, stiffness 700.
    val sink by animateFloatAsState(if (pressed) depth else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    graphicsLayer {
        scaleX = sink
        scaleY = sink
    }.combinedClickable(
        interactionSource = press,
        indication = null,
        role = Role.Button,
        onClickLabel = label,
        onLongClick = onLongClick,
        onClick = {
            if (tick) haptics.tick()
            onClick()
        }
    )
}
