package com.yaz.launcher.navigation

// Point 42, Launcher opened while it is not the home: at each start the guide shows over Home while ROLE_HOME is not held, the home when it is.
// Koin's startKoin with the app's module (https://insert-koin.io/docs/reference/koin-test/testing), the role set through Robolectric's
// ShadowRoleManager, the screen driven with Compose's testing API (https://developer.android.com/develop/ui/compose/testing); a new start is a
// new composition, as MainActivity's setContent makes at each launch.
import android.app.Application
import android.app.role.RoleManager
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class LauncherAppStartTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
        shadowOf(compose.activity.application.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_HOME)
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val store: SettingsStore get() = GlobalContext.get().get()

    private fun hold() {
        shadowOf(compose.activity.application.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME)
    }

    // The guide's mark never rests: the clock is moved by hand.
    private fun start() {
        compose.mainClock.autoAdvance = false
        compose.activity.setContent { AppTheme(darkTheme = false, dynamicColor = false) { LauncherApp() } }
        compose.mainClock.advanceTimeBy(500L)
    }

    // A second start in a new window of its own: a new composition, its state not carried over.
    private fun startAgain() {
        compose.runOnUiThread {
            compose.activity.setContentView(
                ComposeView(compose.activity).apply { setContent { AppTheme(darkTheme = false, dynamicColor = false) { LauncherApp() } } },
                ViewGroup.LayoutParams(-1, -1)
            )
        }
        compose.mainClock.advanceTimeBy(500L)
    }

    private fun guideShows() = runCatching { compose.onNodeWithContentDescription("Start").assertExists() }.isSuccess

    @Test
    fun startedWithoutTheRoleTheGuideShowsAtTheFirstRun() {
        start()
        assertTrue(guideShows())
    }

    @Test
    fun startedWithoutTheRoleAfterTheFirstRunTheGuideStillShows() {
        store.update { it.copy(setupDone = true) }
        start()
        assertTrue(guideShows())
    }

    @Test
    fun startedWithTheRoleAfterTheFirstRunTheHomeShows() {
        hold()
        store.update { it.copy(setupDone = true) }
        start()
        assertFalse(guideShows())
    }

    @Test
    fun backThenANewStartShowsTheGuideAgain() {
        start()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(500L)
        assertFalse(guideShows())
        assertTrue(store.current.setupDone)
        startAgain()
        assertTrue(guideShows())
    }

    @Test
    fun theRoleGrantedThenANewStartShowsTheHome() {
        start()
        assertTrue(guideShows())
        hold()
        store.update { it.copy(setupDone = true) }
        startAgain()
        assertFalse(guideShows())
    }
}
