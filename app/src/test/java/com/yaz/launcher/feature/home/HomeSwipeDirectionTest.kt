package com.yaz.launcher.feature.home

// Requests.md point 54: a gesture starts only in a direction that leads to another state (AbstractStateChangeTouchController.getSwipeDirection with
// PortraitStatesTouchController.getTargetState), and a fling with no anchor in its way stays (onDragEnd). The real HomeContent with injected touches,
// the setup of HomeGestureTest in this folder; a panel is open when the window's exclusion rects are empty (Launcher.updateDisallowBack).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java#getSwipeDirection
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.SwipeDown
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class HomeSwipeDirectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var notified = 0

    private fun show(layout: PanelLayout, initial: Panel = Panel.NONE) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                Fixtures.full, ThemeMode.SYSTEM, HomeActions(openNotifications = { notified++ }), initial = initial,
                                layout = layout, swipeDown = SwipeDown.NOTIFICATIONS
                            )
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun isOpen() = compose.activity.window.decorView.systemGestureExclusionRects.isEmpty()

    // A fast fling: 60 ms over a third of the screen.
    private fun fling(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        compose.onAllNodes(isRoot())[0].performTouchInput {
            swipe(Offset(width * fromX, height * fromY), Offset(width * toX, height * toY), 60)
        }
        settle()
    }

    private fun flingDownOnTheHome(layout: PanelLayout) {
        show(layout)
        fling(0.5f, 0.3f, 0.5f, 0.6f)
        assertFalse(isOpen())
        assertEquals(1, notified)
    }

    @Test
    fun aFlingDownOpensNoPanelAndPullsTheShadeWithAppsUp() =
        flingDownOnTheHome(PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.APPS))

    @Test
    fun aFlingDownOpensNoPanelAndPullsTheShadeWithAppsLeft() =
        flingDownOnTheHome(PanelLayout(left = PanelKind.APPS, right = PanelKind.NONE, bottom = PanelKind.RECENTS))

    @Test
    fun aFlingDownOpensNoPanelAndPullsTheShadeWithAppsRight() =
        flingDownOnTheHome(PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.RECENTS))

    @Test
    fun aFlingDownOpensNoPanelAndPullsTheShadeWithRecentsUp() =
        flingDownOnTheHome(PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.RECENTS))

    @Test
    fun aFlingUpOpensTheBottomPanel() {
        show(PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.APPS))
        fling(0.5f, 0.6f, 0.5f, 0.3f)
        assertTrue(isOpen())
        assertEquals(0, notified)
    }

    @Test
    fun aFlingTowardsASideWithNoPanelOpensNothing() {
        show(PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.NONE))
        fling(0.3f, 0.5f, 0.7f, 0.5f)
        assertFalse(isOpen())
    }

    @Test
    fun aFlingTowardsASideWithAPanelOpensIt() {
        show(PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.NONE))
        fling(0.7f, 0.5f, 0.3f, 0.5f)
        assertTrue(isOpen())
    }

    @Test
    fun fromAnOpenPanelOnlyTheWayBackClosesIt() {
        show(PanelLayout(left = PanelKind.NONE, right = PanelKind.RECENTS, bottom = PanelKind.NONE), initial = Panel.RIGHT)
        assertTrue(isOpen())
        fling(0.3f, 0.5f, 0.7f, 0.5f)
        assertFalse(isOpen())
    }

    @Test
    fun aFlingWithNoAnchorInItsWayStays() {
        val sheet = AnchoredDraggableState(Sheet.CLOSED)
        sheet.updateAnchors(DraggableAnchors { Sheet.CLOSED at 0f; Sheet.OPEN at -500f })
        // Down is towards greater positions: none beyond CLOSED, the library's closestAnchor would answer OPEN.
        assertNull(sheet.anchors.anchorInWay(0f, true, inclusive = false))
        assertEquals(Sheet.CLOSED, sheet.releaseTarget(3000f, 100f) { _, _ -> 0.5f })
        assertEquals(Sheet.OPEN, sheet.releaseTarget(-3000f, 100f) { _, _ -> 0.5f })
    }
}
