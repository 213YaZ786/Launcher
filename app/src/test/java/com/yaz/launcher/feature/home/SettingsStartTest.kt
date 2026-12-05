package com.yaz.launcher.feature.home

// Requests.md point 12: Settings opened from the home. The header's gear over an open panel and the wallpaper menu's Settings start Trebuchet's
// intent, ACTION_APPLICATION_PREFERENCES in the app's own package with NEW_TASK and CLEAR_TASK
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/OptionsPopupView.java#startSettings),
// which the manifest resolves to SettingsActivity, and the open panel stays open under it. The real HomeScreen over the app's own Koin module
// (LauncherScreenshotTest's start), drawn and touched as HomeTouchTest does; the started intent read from Robolectric's ShadowActivity
// (getNextStartedActivity) and resolved by the package manager, as an app's own manifest gives it.
import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.SettingsActivity
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class SettingsStartTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // The app's module, its stores on an empty files folder (the defaults: Apps on the swipe left, the right panel), the guide done so the home
    // shows, as Koin's test guide starts and stops it around each test (https://insert-koin.io/docs/reference/koin-test/testing).
    @Before
    fun startKoinWithTheGuideDone() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
        GlobalContext.get().get<SettingsStore>().update { it.copy(setupDone = true) }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The home screen as LauncherApp draws it; [appsTab] opens the Apps panel as ACTION_ALL_APPS does (Launcher.showAllAppsFromIntent).
    private fun show(appsTab: Int? = null) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        HomeScreen(appsTab = appsTab)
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

    private fun assertSettingsStarted() {
        val activity = compose.activity
        val started = shadowOf(activity).nextStartedActivity
        assertNotNull("nothing started", started)
        assertEquals(Intent.ACTION_APPLICATION_PREFERENCES, started.action)
        assertEquals(activity.packageName, started.`package`)
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertEquals(flags, started.flags and flags)
        assertEquals(SettingsActivity::class.java.name, activity.packageManager.resolveActivity(started, 0)?.activityInfo?.name)
        assertNull("one start only", shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun theGearOverAnOpenPanelStartsSettingsAndLeavesThePanelOpen() {
        show(appsTab = AdapterHolder.MAIN)
        compose.onNodeWithContentDescription("Settings").performClick()
        assertSettingsStarted()
        settle()
        // The header and its gear are shown only while a panel is open (HomeContent clears their semantics otherwise).
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    @Test
    fun theWallpaperMenusSettingsStartsSettings() {
        show()
        compose.onAllNodes(isRoot())[0].performTouchInput { longClick(Offset(centerX, height * 0.4f)) }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        settle()
        // The row through its own OnClick, as TalkBack runs it (LauncherScreenshotTest's act); the row plays its icon's motion, then runs the item.
        compose.onAllNodes(hasText("Settings") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertSettingsStarted()
    }
}
