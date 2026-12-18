package com.yaz.launcher.feature.home

// A swipe down on the home screen opens the notification shade, as the Pixel Launcher does.
// - The shade: Olauncher's expandNotificationDrawer, the "statusbar" service's StatusBarManager.expandNotificationsPanel called by reflection, under the
//   normal permission EXPAND_STATUS_BAR
//   (https://github.com/tanujnotes/Olauncher/blob/master/app/src/main/java/app/olauncher/helper/Utils.kt).
// - The detection reads the gesture on Compose's Initial pass, before the children, the way the panes kit's PillMenu tracker reads a press (Compose's
//   pointer event passes, https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures#pointer-event-passes), and
//   consumes nothing until the swipe starts (StatusBarTouchController, below).
import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/** Olauncher's expandNotificationDrawer: false when Android refuses or the service is missing. */
fun expandNotificationShade(context: Context): Boolean = runCatching {
    val service = context.getSystemService("statusbar")
    Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
}.isSuccess

/**
 * Tells where a gesture starts, before anything else sees it: [onDown] gets the first finger's place and the size of the box, on the Initial
 * pass, and the events are left unconsumed, so the system and the other gestures go on as they were. It lets a gesture be judged at its start (a
 * panel's drag is kept out of the system's gesture band, the grid's place is read once), the way PillMenu's tracker reads a press
 * (Compose's pointer event passes, https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures#pointer-event-passes).
 */
@Composable
fun Modifier.onGestureDown(onDown: (position: androidx.compose.ui.geometry.Offset, size: androidx.compose.ui.unit.IntSize) -> Unit): Modifier {
    val latest by rememberUpdatedState(onDown)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            latest(down.position, size)
            // Waits for the end of the gesture so the next first down is a new gesture.
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        }
    }
}

// The MotionEvent actions the controller tells apart.
private const val ACTION_DOWN = 0
private const val ACTION_UP = 1
private const val ACTION_MOVE = 2
private const val ACTION_POINTER_DOWN = 5

/** The part of a MotionEvent the controller reads, over the pointers of one Compose event and its [action]. */
private class MotionEvent(private val changes: List<PointerInputChange>, private val action: Int) {
    fun getActionMasked(): Int = action

    // ACTION_MOVE's index is the first pointer's; a pointer going down is the one that changed.
    fun getActionIndex(): Int = if (action == ACTION_POINTER_DOWN) changes.indexOfFirst { it.changedToDownIgnoreConsumed() } else 0

    fun getPointerId(idx: Int): PointerId = changes[idx].id
    fun getX(idx: Int = 0): Float = changes[idx].position.x
    fun getY(idx: Int = 0): Float = changes[idx].position.y
    fun getPointerCount(): Int = changes.size
}

/**
 * StatusBarTouchController: the swipe down from the home that pulls the notifications down. It watches the touch ([onControllerInterceptTouchEvent]),
 * and at the moment the finger is far enough it dispatches ([dispatchTouchEvent]: here the shade is expanded at once). [mLauncherIsInNormal] reads
 * whether the home is in its NORMAL state (no panel or menu open), [dragLayerHeight] and [insetsBottom] the window's height and its bottom inset.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/StatusBarTouchController.java#onControllerInterceptTouchEvent
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/StatusBarTouchController.java#canInterceptTouch
 * not ported: the live forward of the gesture to the shade (dispatchTouchEvent hands every event to mSystemUiProxy, onControllerTouchEvent and
 * setWindowSlippery follow it: platform, SystemUiProxy binds only the system's recents app, LauncherProxyService.java:1291), dump, the stats log,
 * isTrackpadScroll (no trackpad gesture is told apart here), getTopOpenViewWithType(TYPE_STATUS_BAR_SWIPE_DOWN_DISALLOW) (the only floating view here,
 * the wallpaper's menu, is part of the NORMAL state's test), SystemUiProxy.isActive (the setting stands for it)
 */
private class StatusBarTouchController(
    private val mTouchSlop: Float,
    private val mLauncherIsInNormal: () -> Boolean,
    private val dragLayerHeight: Float,
    private val insetsBottom: () -> Float,
    private val onSwipeDown: () -> Unit
) {
    private var mLastAction = 0
    private val mDownEvents = HashMap<PointerId, Offset>()

    /* If false, this controller should not handle the input MotionEvent. */
    private var mCanIntercept = false

    private fun dispatchTouchEvent(ev: MotionEvent) {
        mLastAction = ev.getActionMasked()
        onSwipeDown()
    }

    fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.getActionMasked()
        val idx = ev.getActionIndex()
        val pid = ev.getPointerId(idx)
        if (action == ACTION_DOWN) {
            mCanIntercept = canInterceptTouch(ev)
            if (!mCanIntercept) {
                return false
            }
            mDownEvents.clear()
            mDownEvents[pid] = Offset(ev.getX(), ev.getY())
        } else if (action == ACTION_POINTER_DOWN) {
            // Check!! should only set it only when threshold is not entered.
            mDownEvents[pid] = Offset(ev.getX(idx), ev.getY(idx))
        }
        if (!mCanIntercept) {
            return false
        }
        if (action == ACTION_MOVE && mDownEvents.contains(pid)) {
            val dy = ev.getY(idx) - mDownEvents.getValue(pid).y
            val dx = ev.getX(idx) - mDownEvents.getValue(pid).x
            // Currently input dispatcher will not do touch transfer if there are more than one touch pointer. Hence, even if slope passed,
            // only set the slippery flag when there is single touch event.
            if (dy > mTouchSlop && dy > abs(dx) && ev.getPointerCount() == 1) {
                dispatchTouchEvent(ev)
                return true
            }
            if (abs(dx) > mTouchSlop) {
                mCanIntercept = false
            }
        }
        return false
    }

    private fun canInterceptTouch(ev: MotionEvent): Boolean {
        if (!mLauncherIsInNormal()) {
            return false
        } else {
            // For NORMAL state, only listen if the event originated above the navbar height
            if (ev.getY() > (dragLayerHeight - insetsBottom())) {
                return false
            }
        }
        return true
    }
}

/**
 * Calls [onSwipeDown] at once when the finger is more than twice the touch slop down with its way down longer than its way across, as the only
 * finger, not on the lift ([StatusBarTouchController]; its mTouchSlop is "2 * ViewConfiguration.get(l).getScaledTouchSlop()" to guard against
 * taps). A gesture that moves across more than that slop, or that went down in the bottom inset ([bottomInset]) or with something open ([idle]
 * false), is not one. Once it fires the rest of the gesture is consumed, as the controller takes the touch over. The events are read on the Initial
 * pass. Off when [enabled] is false.
 */
@Composable
fun Modifier.onSwipeDown(enabled: Boolean, idle: () -> Boolean, bottomInset: () -> Float = { 0f }, onSwipeDown: () -> Unit): Modifier {
    val isIdle by rememberUpdatedState(idle)
    val insetsBottom by rememberUpdatedState(bottomInset)
    val dispatch by rememberUpdatedState(onSwipeDown)
    if (!enabled) return this
    return pointerInput(Unit) {
        val l = StatusBarTouchController(2 * viewConfiguration.touchSlop, { isIdle() }, size.height.toFloat(), { insetsBottom() }, { dispatch() })
        awaitEachGesture {
            val ev = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var intercepted = l.onControllerInterceptTouchEvent(MotionEvent(listOf(ev), ACTION_DOWN))
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (intercepted) {
                    // The controller has the touch: nobody else reads the rest of it.
                    event.changes.forEach { it.consume() }
                } else {
                    val action = when {
                        event.changes.any { it.changedToDownIgnoreConsumed() } -> ACTION_POINTER_DOWN
                        event.changes.any { it.changedToUpIgnoreConsumed() } -> ACTION_UP
                        else -> ACTION_MOVE
                    }
                    intercepted = l.onControllerInterceptTouchEvent(MotionEvent(event.changes, action))
                    if (intercepted) event.changes.forEach { it.consume() }
                }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
}
