package com.yaz.launcher.feature.home

// The home's exclusion from the system's Back gesture and what the screen going off leaves (requests.md points 21 and 23), read on the window's
// decor view and on the screen, with the setup of HomeTouchTest in this folder (Compose's testing API, createAndroidComposeRule, performTouchInput,
// https://developer.android.com/develop/ui/compose/testing). The model: Launcher.updateDisallowBack sets LauncherRootView.setDisallowBackGesture, the
// root's whole bounds as exclusion rects in the NORMAL state with no floating view open, none otherwise; Launcher.onScreenOnChanged goes to the NORMAL
// state, closing the panels and no floating view
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#updateDisallowBack).
import android.app.Application
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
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
class HomeBackGestureTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val homeSignal = mutableIntStateOf(0)
    private val screenOffSignal = mutableIntStateOf(0)

    // The home with Apps on the bottom panel; [initial] is the panel open at the start.
    private fun show(initial: Panel) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = initial,
                                layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.RECENTS, bottom = PanelKind.APPS),
                                homeSignal = homeSignal.intValue, screenOffSignal = screenOffSignal.intValue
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

    private fun exclusion(): List<Rect> = compose.activity.window.decorView.systemGestureExclusionRects

    private fun openTheWallpaperMenu() {
        compose.onAllNodes(isRoot())[0].performTouchInput { longClick(Offset(centerX, height * 0.4f)) }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        settle()
    }

    // LauncherRootView.setDisallowBackGesture(true): the root's whole bounds, as LauncherRootView.onLayout sets them.
    @Test
    fun theWholeWindowIsExcludedAtRest() {
        show(Panel.NONE)
        val decor = compose.activity.window.decorView
        assertEquals(listOf(Rect(0, 0, decor.width, decor.height)), exclusion())
        assertTrue(decor.width > 0 && decor.height > 0)
    }

    @Test
    fun nothingIsExcludedWithAPanelOpen() {
        show(Panel.BOTTOM)
        assertEquals(emptyList<Rect>(), exclusion())
    }

    @Test
    fun nothingIsExcludedWithAMenuOpenAndTheWindowAgainWhenItCloses() {
        show(Panel.NONE)
        openTheWallpaperMenu()
        assertEquals(emptyList<Rect>(), exclusion())
        homeSignal.intValue++
        settle()
        val decor = compose.activity.window.decorView
        assertEquals(listOf(Rect(0, 0, decor.width, decor.height)), exclusion())
    }

    // Launcher.onScreenOnChanged: goToState(NORMAL) closes the open panel and no floating view.
    @Test
    fun screenOffClosesAPanel() {
        show(Panel.BOTTOM)
        compose.onNodeWithText("Calculator").assertExists()
        screenOffSignal.intValue++
        settle()
        compose.onNodeWithText("Calculator").assertDoesNotExist()
    }

    @Test
    fun screenOffLeavesAMenuOpen() {
        show(Panel.NONE)
        openTheWallpaperMenu()
        screenOffSignal.intValue++
        settle()
        compose.onNodeWithText("Wallpaper").assertExists()
        assertEquals(emptyList<Rect>(), exclusion())
    }

    // Launcher.onNewIntent: closeAllOpenViewsExcept closes the menu when Home is pressed.
    @Test
    fun homeClosesAMenu() {
        show(Panel.NONE)
        openTheWallpaperMenu()
        homeSignal.intValue++
        settle()
        compose.onNodeWithText("Wallpaper").assertDoesNotExist()
    }
}
