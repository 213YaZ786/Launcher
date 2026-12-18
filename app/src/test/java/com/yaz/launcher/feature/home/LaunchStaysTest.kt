package com.yaz.launcher.feature.home

// Requests.md point 33: a launch leaves the Apps panel open, as ActivityContext.startActivitySafely never changes the state: Home closes it, a failed
// start keeps it with the toast activity_not_found, and a start while the home has not been resumed waits for its next resume and runs once
// (Launcher.startActivitySafely's deferral).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/ActivityContext.java#L418-L467
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#L2139-L2156
// The screen as HomeTouchTest draws it (Compose's testing API, https://developer.android.com/develop/ui/compose/testing); the toast read from
// Robolectric's ShadowToast; the lifecycle moved by hand with androidx.lifecycle's LifecycleRegistry.
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowToast
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class LaunchStaysTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val launched = mutableListOf<String>()
    private val homeSignal = mutableIntStateOf(0)

    // A context with no LauncherApps: the start fails as a refused one does (a NullPointerException, one of the exceptions startActivitySafely catches).
    private class NoLauncherApps(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? = if (name == Context.LAUNCHER_APPS_SERVICE) null else super.getSystemService(name)
    }

    // The Apps panel at the bottom, open at the start; [launch] is the start the tap runs.
    private fun show(launch: (com.yaz.launcher.data.apps.AppEntry) -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val actions = HomeActions(launch = launch)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                Fixtures.full, ThemeMode.SYSTEM, actions, initial = Panel.BOTTOM, homeSignal = homeSignal.intValue,
                                layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.RECENTS, bottom = PanelKind.APPS)
                            )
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

    @Test
    fun aLaunchFromTheAppsPanelLeavesItOpenAndHomeClosesIt() {
        show { launched += it.packageName }
        compose.onNodeWithText("Calculator").performClick()
        settle()
        assertEquals(listOf("com.example.app0"), launched)
        compose.onNodeWithText("Calculator").assertIsDisplayed()
        homeSignal.intValue++
        settle()
        compose.onNodeWithText("Calculator").assertDoesNotExist()
    }

    @Test
    fun aFailedStartKeepsThePanelOpenWithItsToast() {
        val context = NoLauncherApps(compose.activity)
        show { entry -> AppActions.startActivitySafely(context, ComponentName(entry.packageName, entry.className), entry.user, null) }
        compose.onNodeWithText("Calculator").performClick()
        settle()
        assertEquals(context.getString(com.yaz.launcher.R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
        compose.onNodeWithText("Calculator").assertIsDisplayed()
    }

    @Test
    fun aStartWhileTheHomeIsPausedWaitsForItsResumeAndRunsOnce() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        val starts = DeferredStarts(owner.lifecycle)
        owner.lifecycle.addObserver(starts)
        var runs = 0
        owner.registry.currentState = Lifecycle.State.STARTED
        assertFalse(starts.hasBeenResumed())
        starts.startActivitySafely { runs++ }
        assertEquals("nothing starts while paused", 0, runs)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(starts.hasBeenResumed())
        assertEquals("it starts at the resume", 1, runs)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertEquals("once only", 1, runs)
        starts.startActivitySafely { runs++ }
        assertEquals("resumed, a start runs at once", 2, runs)
    }
}
