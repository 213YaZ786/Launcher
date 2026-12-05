package com.yaz.launcher.feature.setup

// Start's two ways on the real GuideScreen, its tiles read from the system: while Launcher is not the home app, Start runs the Home app tile's
// own request (RoleManager's consent screen, started for a result) and the guide stays; with the role held, Start finishes, setupDone set, with
// the button's centre for the reveal. Koin's startKoin with the app's module as in Koin's Android test documentation
// (https://insert-koin.io/docs/reference/koin-test/testing); the role set through Robolectric's ShadowRoleManager as LauncherScreenshotTest's
// guideState does; the screen driven with Compose's testing API (https://developer.android.com/develop/ui/compose/testing); the activity
// started for a result read with ShadowActivity's getNextStartedActivityForResult.
import android.app.Application
import android.app.role.RoleManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class GuideStartTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun homeRole(held: Boolean) {
        shadowOf(compose.activity.application.getSystemService(RoleManager::class.java)).apply {
            addAvailableRole(RoleManager.ROLE_HOME)
            // A fresh test holds no role, and the shadow refuses to remove one it does not hold.
            if (held) addHeldRole(RoleManager.ROLE_HOME)
        }
    }

    // The guide's mark never rests: the clock is moved by hand, as LauncherScreenshotTest's held pictures do.
    private fun showGuide(onStart: (Offset) -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) {
                GuideScreen(onFinish = {}, onStart = onStart)
            }
        }
        compose.mainClock.advanceTimeBy(500L)
    }

    // On the phone of the screenshot tests, where the whole guide fits (Robolectric's default window is shorter than the guide).
    private fun tapStart() {
        compose.onNodeWithContentDescription("Start").performClick()
        compose.mainClock.advanceTimeBy(500L)
    }

    @Test
    fun startWithHomeLeftRunsItsRequestAndStays() {
        homeRole(held = false)
        var started = false
        showGuide { started = true }
        tapStart()
        assertFalse(started)
        assertFalse(GlobalContext.get().get<SettingsStore>().current.setupDone)
        val request = shadowOf(compose.activity).nextStartedActivityForResult
        assertNotNull(request)
        // RoleManager.ACTION_REQUEST_ROLE and Intent.EXTRA_ROLE_NAME, both hidden from the SDK: their values.
        assertEquals("android.app.role.action.REQUEST_ROLE", request.intent.action)
        assertEquals(RoleManager.ROLE_HOME, request.intent.getStringExtra("android.intent.extra.ROLE_NAME"))
        // The guide is still there, Start with it.
        compose.onNodeWithContentDescription("Start").assertExists()
    }

    @Test
    fun startWithHomeHeldFinishes() {
        homeRole(held = true)
        var origin: Offset? = null
        showGuide { origin = it }
        tapStart()
        assertNotNull(origin)
        assertNotEquals(Offset.Unspecified, origin)
        assertTrue(GlobalContext.get().get<SettingsStore>().current.setupDone)
        assertNull(shadowOf(compose.activity).nextStartedActivityForResult)
    }
}
