package com.yaz.launcher.feature.home

// Requests.md point 35: the wallpaper's menu names the panels. OptionsPopupView.getOptions lists Wallpaper, then All apps, then Settings; ours lists
// Wallpaper, then each panel the layout sets (Apps, then Recents), Settings last, a tap opening the panel as its edge tab does.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/OptionsPopupView.java#getOptions
// Drawn and touched as SettingsStartTest does (Compose's testing API, https://developer.android.com/develop/ui/compose/testing); the rows' order read
// from their places on the screen.
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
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
class WallpaperMenuTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(layout: PanelLayout) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), layout = layout)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun openMenu() {
        compose.onAllNodes(isRoot())[0].performTouchInput { longClick(Offset(centerX, height * 0.4f)) }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        settle()
    }

    // The menu's rows from the top of the screen down.
    private fun rows(): List<String> = listOf("Wallpaper", "Apps", "Recents", "Settings")
        .filter { compose.onAllNodes(hasText(it) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        .sortedBy { compose.onAllNodes(hasText(it) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.top }

    @Test
    fun theDefaultLayoutListsWallpaperAppsRecentsSettings() {
        show(PanelLayout())
        openMenu()
        assertEquals(listOf("Wallpaper", "Apps", "Recents", "Settings"), rows())
    }

    @Test
    fun aLayoutWithoutRecentsListsNoRecents() {
        show(PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.NONE))
        openMenu()
        assertEquals(listOf("Wallpaper", "Apps", "Settings"), rows())
    }

    @Test
    fun theAppsAreListedBeforeRecentsWhateverTheEdges() {
        show(PanelLayout(left = PanelKind.RECENTS, right = PanelKind.NONE, bottom = PanelKind.APPS))
        openMenu()
        assertEquals(listOf("Wallpaper", "Apps", "Recents", "Settings"), rows())
    }

    @Test
    fun aTapOnRecentsClosesTheMenuAndOpensThePanel() {
        show(PanelLayout())
        openMenu()
        compose.onAllNodes(hasText("Recents") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("Wallpaper").assertDoesNotExist()
        // Recents at the bottom: its icons, by last use, are on the screen.
        compose.onNodeWithText(Fixtures.full.recents.first().label).assertIsDisplayed()
    }
}
