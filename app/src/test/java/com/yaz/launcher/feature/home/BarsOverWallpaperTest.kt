package com.yaz.launcher.feature.home

// The bars over the wallpaper as the model's (requests.md point 46), the logic of SysUiScrim, ScrimView.updateSysUiColors and
// AllAppsTransitionController.setProgress: where the two scrims are drawn, and when the bars' icons flip on the panel's progress.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/graphics/SysUiScrim.java
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/ScrimView.java
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AllAppsTransitionController.java
import android.app.WallpaperColors
import com.yaz.launcher.SystemUiController
import com.yaz.launcher.supportsDarkText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarsOverWallpaperTest {

    private val threeButtons = Insets(top = 63, bottom = 126)

    @Test
    fun theTopScrimIsUnderAShownStatusBar() {
        assertTrue(onInsetsChanged(threeButtons).mDrawTopScrim)
        assertFalse(onInsetsChanged(Insets(top = 0, bottom = 126)).mDrawTopScrim)
    }

    @Test
    fun theBottomScrimIsOverThreeButtonsOnly() {
        assertTrue(onInsetsChanged(threeButtons).mDrawBottomScrim)
        assertFalse(onInsetsChanged(Insets(top = 63, bottom = 63, isGestureMode = true)).mDrawBottomScrim)
        assertFalse(onInsetsChanged(Insets(top = 63, bottom = 126, isVerticalBarLayout = true)).mDrawBottomScrim)
        assertFalse(onInsetsChanged(Insets(top = 63, bottom = 126, isTaskbarPresent = true)).mDrawBottomScrim)
        assertFalse(onInsetsChanged(Insets(top = 63, bottom = 0)).mDrawBottomScrim)
    }

    @Test
    fun noScrimOnAWallpaperWithDarkText() {
        // mHideSysUiScrim is the wallpaper's HINT_SUPPORTS_DARK_TEXT, as Themes.getAttrBoolean(isWorkspaceDarkText) reads it.
        assertTrue(supportsDarkText(WallpaperColors.HINT_SUPPORTS_DARK_TEXT))
        assertTrue(supportsDarkText(WallpaperColors.HINT_SUPPORTS_DARK_TEXT or WallpaperColors.HINT_SUPPORTS_DARK_THEME))
        assertFalse(supportsDarkText(0))
        assertFalse(supportsDarkText(WallpaperColors.HINT_SUPPORTS_DARK_THEME))
    }

    @Test
    fun theStatusBarFlipsOnlyPastNinetyPercentOfTheScrim() {
        val light = SystemUiController.FLAG_LIGHT_NAV or SystemUiController.FLAG_LIGHT_STATUS
        val dark = SystemUiController.FLAG_DARK_NAV or SystemUiController.FLAG_DARK_STATUS
        assertEquals(0, updateSysUiColors(visible = true, alpha = 0f, backgroundAlpha = 1f, isScrimDark = false))
        assertEquals(0, updateSysUiColors(visible = true, alpha = 0.5f, backgroundAlpha = 1f, isScrimDark = false))
        assertEquals(0, updateSysUiColors(visible = true, alpha = 0.9f, backgroundAlpha = 1f, isScrimDark = false))
        assertEquals(light, updateSysUiColors(visible = true, alpha = 0.91f, backgroundAlpha = 1f, isScrimDark = false))
        assertEquals(dark, updateSysUiColors(visible = true, alpha = 1f, backgroundAlpha = 1f, isScrimDark = true))
        assertEquals(0, updateSysUiColors(visible = false, alpha = 1f, backgroundAlpha = 1f, isScrimDark = false))
        assertEquals(0, updateSysUiColors(visible = true, alpha = 1f, backgroundAlpha = 0.5f, isScrimDark = false))
    }

    @Test
    fun theNavigationBarFlipsOnlyWhenAllAppsIsWithinATenthOfOpen() {
        val flag = SystemUiController.FLAG_LIGHT_NAV or SystemUiController.FLAG_LIGHT_STATUS
        // The model's progress is 0 with all apps open, 1 closed.
        assertEquals(0, setProgress(1f, 126, flag))
        assertEquals(0, setProgress(0.5f, 126, flag))
        assertEquals(0, setProgress(0.1f, 126, flag))
        assertEquals(flag, setProgress(0.09f, 126, flag))
        assertEquals(flag, setProgress(0f, 126, flag))
        assertEquals(0, setProgress(0f, 0, flag))
    }

    // mNavScrimFlag and setProgress, with computeNavBarScrimHeight (the tappable element's bottom, 0 in gesture navigation):
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AllAppsTransitionController.java#L197-L198
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/LauncherAllAppsContainerView.java#computeNavBarScrimHeight
    @Test
    fun theNavigationFlagCarriesNoStatusBit() {
        val status = SystemUiController.FLAG_LIGHT_STATUS or SystemUiController.FLAG_DARK_STATUS
        assertEquals(SystemUiController.FLAG_DARK_NAV, mNavScrimFlagOf(true))
        assertEquals(SystemUiController.FLAG_LIGHT_NAV, mNavScrimFlagOf(false))
        assertEquals(0, mNavScrimFlagOf(true) and status)
        assertEquals(0, mNavScrimFlagOf(false) and status)
    }

    @Test
    fun aGestureInsetLeavesTheNavigationBarAlone() {
        assertEquals(0, setProgress(0f, 0, mNavScrimFlagOf(false)))
        assertEquals(SystemUiController.FLAG_LIGHT_NAV, setProgress(0f, 126, mNavScrimFlagOf(false)))
    }
}
