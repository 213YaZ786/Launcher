package com.yaz.launcher.feature.home

// The touches of the home as Launcher3 reads them (requests.md points 24 to 27), on the real HomeContent with injected touches, with the setup of
// HomeTouchTest in this folder (Compose's testing API, createAndroidComposeRule, performTouchInput,
// https://developer.android.com/develop/ui/compose/testing). The model: WorkspaceTouchListener.onTouch with GestureDetector.onTouchEvent (the long
// press), BaseSwipeDetector.onTouchEvent (the pointer that drags), AllAppsTransitionController's haptic, StatusBarTouchController (the pull down),
// AbstractStateChangeTouchController.onDrag (the pull past the end) under android/widget/EdgeEffect.
import android.app.Application
import android.app.WallpaperManager
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.SwipeDown
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.component.Haptics
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf

/** A view that counts the haptics it is asked for, the seam of the app's Haptics (Haptics(view) calls view.performHapticFeedback). */
private class CountingView(context: Context) : View(context) {
    var count = 0

    override fun performHapticFeedback(feedbackConstant: Int): Boolean {
        count++
        return true
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class HomeGestureTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val commands = mutableListOf<String>()
    private var notified = 0
    private val pulls = AllAppsPulls()

    // The home with Apps on the swipe up alone: no side panel, so no horizontal drag takes a finger that moves across.
    private fun show(
        initial: Panel = Panel.NONE,
        layout: PanelLayout = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.APPS),
        swipeDown: SwipeDown = SwipeDown.NOTHING,
        counting: CountingView? = null
    ) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val actions = HomeActions(openNotifications = { notified++ })
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                Fixtures.full, ThemeMode.SYSTEM, actions, initial = initial, layout = layout, swipeDown = swipeDown,
                                haptics = if (counting != null) Haptics(counting) else rememberHaptics(),
                                pulls = pulls,
                                sendWallpaperCommand = { command, _, _ -> commands += command }
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun home() = compose.onAllNodes(isRoot())[0]

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun menuIsShown() = compose.onAllNodes(hasText("Wallpaper")).fetchSemanticsNodes().isNotEmpty()

    // GestureDetector: the long press goes at the touch slop, the listener's own check at twice the slop never comes first.
    @Test
    fun aFingerPastTheSlopOpensNoMenu() {
        show()
        home().performTouchInput {
            down(Offset(centerX, height * 0.4f))
            moveBy(Offset(1.5f * viewConfiguration.touchSlop, 0f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 500)
            up()
        }
        settle()
        assertTrue(!menuIsShown())
    }

    @Test
    fun aFingerWithinTheSlopOpensTheMenu() {
        show()
        home().performTouchInput {
            down(Offset(centerX, height * 0.4f))
            moveBy(Offset(0.5f * viewConfiguration.touchSlop, 0f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 500)
        }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        home().performTouchInput { up() }
    }

    // GestureDetector.ACTION_POINTER_DOWN: cancelTaps.
    @Test
    fun aSecondFingerOpensNoMenu() {
        show()
        home().performTouchInput {
            down(0, Offset(centerX, height * 0.4f))
            down(1, Offset(centerX + 150f, height * 0.4f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 500)
            up(1)
            up(0)
        }
        settle()
        assertTrue(!menuIsShown())
    }

    private fun mouseOrStylus(toolType: Int, source: Int, buttons: Int, action: Int): Boolean {
        val decor = compose.activity.window.decorView
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = decor.width / 2f; y = decor.height * 0.4f; pressure = 1f })
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, 1, props, coords, 0, buttons, 1f, 1f, 0, 0, source, 0)
        var handled = false
        compose.runOnUiThread { handled = decor.dispatchTouchEvent(event) }
        compose.waitForIdle()
        return handled
    }

    // TouchUtil.isMouseRightClickDownOrMove: a mouse's right button shows the menu at once.
    @Test
    fun aMouseRightClickOpensTheMenuAtOnce() {
        show()
        mouseOrStylus(MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_SECONDARY, MotionEvent.ACTION_DOWN)
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
    }

    // WorkspaceTouchListener of 23.0 asks for the mouse only: a stylus button opens nothing.
    @Test
    fun aStylusButtonOpensNoMenu() {
        show()
        // The clock stands still: the touch is still down, and a held finger opens the menu by the timeout, as any long press does.
        compose.mainClock.autoAdvance = false
        mouseOrStylus(MotionEvent.TOOL_TYPE_STYLUS, InputDevice.SOURCE_STYLUS, MotionEvent.BUTTON_STYLUS_PRIMARY, MotionEvent.ACTION_DOWN)
        compose.mainClock.advanceTimeByFrame()
        assertTrue(!menuIsShown())
        mouseOrStylus(MotionEvent.TOOL_TYPE_STYLUS, InputDevice.SOURCE_STYLUS, 0, MotionEvent.ACTION_UP)
        compose.mainClock.autoAdvance = true
    }

    // WorkspaceTouchListener.onTouch: "if (!mWorkspace.isHandlingTouch()) mWorkspace.onWallpaperTap(ev)" on the up, whether the menu opened or not.
    @Test
    fun theWallpaperGetsItsTapOnTheUpAlsoAfterTheMenuOpened() {
        show()
        home().performTouchInput { longClick(Offset(centerX, height * 0.4f)) }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        assertEquals(listOf(WallpaperManager.COMMAND_TAP), commands)
    }

    @Test
    fun aPlainTapSendsTheWallpaperTap() {
        show()
        home().performTouchInput {
            down(Offset(centerX, height * 0.4f))
            advanceEventTime(50)
            up()
        }
        settle()
        assertEquals(listOf(WallpaperManager.COMMAND_TAP), commands)
    }

    // BaseSwipeDetector.ACTION_POINTER_UP: the remaining pointer becomes the active one and its position the new down, so the displacement goes on
    // from where the first finger left it.
    @Test
    fun theSecondFingerTakesTheDragOverWhenTheFirstLifts() {
        val displacements = mutableListOf<Offset>()
        compose.activity.setContent {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val detector = BaseSwipeDetector(down)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (!detector.onTouchEvent(event)) break
                            if (detector.isMove) displacements += detector.mDisplacement
                        }
                    }
                }
            )
        }
        compose.waitForIdle()
        home().performTouchInput {
            down(0, Offset(100f, 100f))
            down(1, Offset(300f, 300f))
            moveTo(0, Offset(100f, 150f))
            up(0)
            moveTo(1, Offset(300f, 320f))
            up(1)
        }
        compose.waitForIdle()
        // The first finger moved 50 down, then lifted: the second one's 20 further goes on from there.
        assertEquals(Offset(0f, 70f), displacements.last())
    }

    // AllAppsTransitionController: one haptic when a transition from the NORMAL state starts, none when it settles.
    @Test
    fun aDragThatOpensAPanelBuzzesOnceAtItsStart() {
        val counting = CountingView(compose.activity)
        show(counting = counting)
        home().performTouchInput { swipe(Offset(centerX, height * 0.6f), Offset(centerX, height * 0.15f), 300) }
        settle()
        assertEquals(1, counting.count)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(1, counting.count)
    }

    @Test
    fun aTabThatOpensAPanelBuzzesOnceAndTheTapGivesNoTickOfItsOwn() {
        val counting = CountingView(compose.activity)
        show(layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.NONE), counting = counting)
        compose.onAllNodesWithContentDescription("Apps")[0].performClick()
        settle()
        assertEquals(1, counting.count)
        val composeView = (compose.activity.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0)
        assertEquals(-1, shadowOf(composeView).lastHapticFeedbackPerformed())
    }

    // A panel open at the start was no transition from the NORMAL state: no haptic.
    @Test
    fun aPanelOpenAtTheStartBuzzesNever() {
        val counting = CountingView(compose.activity)
        show(Panel.BOTTOM, counting = counting)
        settle()
        assertEquals(0, counting.count)
    }

    // StatusBarTouchController.onControllerInterceptTouchEvent: the pull down acts during the move, at twice the touch slop, as the only finger.
    @Test
    fun theShadeExpandsDuringTheMoveAtTwiceTheSlop() {
        show(swipeDown = SwipeDown.NOTIFICATIONS)
        home().performTouchInput {
            down(Offset(centerX, height * 0.3f))
            moveBy(Offset(0f, 2.5f * viewConfiguration.touchSlop))
        }
        compose.waitForIdle()
        assertEquals(1, notified)
        home().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, notified)
    }

    @Test
    fun aPullShorterThanTwiceTheSlopDoesNothingEvenOnTheLift() {
        show(swipeDown = SwipeDown.NOTIFICATIONS)
        home().performTouchInput {
            down(Offset(centerX, height * 0.3f))
            moveBy(Offset(0f, 1.5f * viewConfiguration.touchSlop))
            up()
        }
        compose.waitForIdle()
        assertEquals(0, notified)
    }

    @Test
    fun aDiagonalPullDoesNothing() {
        show(swipeDown = SwipeDown.NOTIFICATIONS)
        home().performTouchInput {
            down(Offset(centerX, height * 0.3f))
            moveBy(Offset(3f * viewConfiguration.touchSlop, 2.5f * viewConfiguration.touchSlop))
            up()
        }
        compose.waitForIdle()
        assertEquals(0, notified)
    }

    @Test
    fun aPullWithTwoFingersDoesNothing() {
        show(swipeDown = SwipeDown.NOTIFICATIONS)
        home().performTouchInput {
            down(0, Offset(centerX, height * 0.3f))
            down(1, Offset(centerX + 100f, height * 0.3f))
            moveBy(0, Offset(0f, 3f * viewConfiguration.touchSlop))
            moveBy(1, Offset(0f, 3f * viewConfiguration.touchSlop))
            up(0)
            up(1)
        }
        compose.waitForIdle()
        assertEquals(0, notified)
    }

    // StatusBarTouchController.canInterceptTouch: not from the navigation bar's height, not with the home out of its NORMAL state.
    @Test
    fun aPullFromTheNavigationBarDoesNothing() {
        var idle = true
        compose.activity.setContent {
            Box(Modifier.fillMaxSize().onSwipeDown(enabled = true, idle = { idle }, bottomInset = { 200f }, onSwipeDown = { notified++ }))
        }
        compose.waitForIdle()
        home().performTouchInput {
            down(Offset(centerX, height - 100f))
            moveBy(Offset(0f, 3f * viewConfiguration.touchSlop))
            up()
        }
        compose.waitForIdle()
        assertEquals(0, notified)
        home().performTouchInput {
            down(Offset(centerX, height - 300f))
            moveBy(Offset(0f, 3f * viewConfiguration.touchSlop))
            up()
        }
        compose.waitForIdle()
        assertEquals(1, notified)
        idle = false
        home().performTouchInput {
            down(Offset(centerX, 100f))
            moveBy(Offset(0f, 3f * viewConfiguration.touchSlop))
            up()
        }
        compose.waitForIdle()
        assertEquals(1, notified)
    }

    // AbstractStateChangeTouchController.onDrag: past the open end the Apps container is pulled (PULL_MULTIPLIER), and the release lets it back.
    @Test
    fun aDragPastTheOpenEndStretchesThePanelAndItSettlesBack() {
        show(Panel.BOTTOM)
        settle()
        assertEquals(0f, pulls.bottom.stretch, 0f)
        home().performTouchInput {
            down(Offset(centerX, height * 0.5f))
            moveBy(Offset(0f, -1.5f * viewConfiguration.touchSlop))
            moveBy(Offset(0f, -200f))
            moveBy(Offset(0f, -200f))
        }
        compose.waitForIdle()
        assertTrue("pulled past the end: ${pulls.bottom.mDistance}", pulls.bottom.mDistance > 0f)
        assertTrue(pulls.bottom.stretch > 0f)
        home().performTouchInput { up() }
        settle()
        assertEquals(0f, pulls.bottom.mDistance, 0f)
        assertEquals(0f, pulls.bottom.stretch, 0f)
    }

    @Test
    fun aDragThatDoesNotReachTheEndStretchesNothing() {
        show()
        home().performTouchInput {
            down(Offset(centerX, height * 0.6f))
            moveBy(Offset(0f, -1.5f * viewConfiguration.touchSlop))
            moveBy(Offset(0f, -100f))
        }
        compose.waitForIdle()
        assertEquals(0f, pulls.bottom.mDistance, 0f)
        home().performTouchInput { up() }
        settle()
        assertEquals(0f, pulls.bottom.mDistance, 0f)
    }
}
