package com.yaz.launcher

// Point 50: what is still stays still. Each view the model leaves at rest reaches idle on the automatic clock (waitForIdle returns: no
// animation left running), and on the held clock five seconds more change no pixel of its frame. The views that show the mark while loading
// carry no node tagged "loading" once loaded. The guide's mark is the exception (the user, 2026-11-07): it runs, two frames 600 ms apart differ.
// The clock as MainTestClock documents it: autoAdvance on lets the test idle, off holds currentTime until advanceTimeBy moves it
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/MainTestClock.kt#autoAdvance
// Drawn through the app's own roots as LauncherScreenshotTest draws them (Koin with the app's module, inspection mode, AppTheme, the glass
// look, SettingsWindow for SettingsActivity's pages).
import android.app.Application
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.hidden.HiddenAppsContent
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.NoTrustListener
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.setup.GuideScreen
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class AtRestTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun show(content: @Composable () -> Unit) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
                    }
                }
            }
        }
    }

    private fun frame(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)

    // autoAdvance on: waitForIdle returns, so nothing keeps animating; then the clock held, a frame, five seconds more, the frame again.
    private fun assertAtRest(what: String) {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val before = frame()
        val start = compose.mainClock.currentTime
        compose.mainClock.advanceTimeBy(5_000L)
        assertTrue("$what: the clock moved", compose.mainClock.currentTime >= start + 5_000L)
        assertTrue("$what: a frame changed with nothing touched", before.sameAs(frame()))
    }

    private fun assertNotLoading() {
        compose.onNodeWithTag("loading").assertDoesNotExist()
    }

    @Test
    fun homeAtRest() {
        show { HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions()) }
        assertAtRest("home")
    }

    @Test
    fun appsPanelOpenAndSettled() {
        show { HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT) }
        assertAtRest("Apps panel")
        assertNotLoading()
    }

    @Test
    fun settingsFirstPage() {
        show { SettingsWindow { SettingsApp() } }
        assertAtRest("Settings")
    }

    @Test
    fun hiddenAppsLoaded() {
        show { SettingsWindow { HiddenAppsContent(Fixtures.full, emptySet(), hasSecureKeyguard = true, listener = NoTrustListener) } }
        assertAtRest("Hidden apps")
        assertNotLoading()
    }

    // Activities reads the package on the IO dispatcher: the page is drawn once its rows are there.
    @Test
    fun activitiesLoaded() {
        val pkg = "com.example.tools"
        val app = ApplicationInfo().apply {
            packageName = pkg
            nonLocalizedLabel = "Tools"
            name = "Tools"
            enabled = true
        }
        val main = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.SettingsPageActivity"
            nonLocalizedLabel = "Settings page"
            exported = true
            enabled = true
            applicationInfo = app
        }
        val info = PackageInfo().apply {
            packageName = pkg
            applicationInfo = app
            activities = arrayOf(main)
        }
        shadowOf(compose.activity.packageManager).installPackage(info)
        val args = Bundle().apply {
            putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.ACTIVITIES)
            putString(Routes.PACKAGE, pkg)
        }
        show { SettingsWindow { SettingsApp(args) } }
        compose.waitUntil(10_000L) { compose.onAllNodesWithText("Settings page").fetchSemanticsNodes().isNotEmpty() }
        assertAtRest("Activities")
        assertNotLoading()
    }

    // The exception of 2026-11-07: the guide's mark keeps running, so two frames 600 ms apart differ.
    @Test
    fun theGuidesMarkKeepsRunning() {
        compose.mainClock.autoAdvance = false
        show { GuideScreen(onFinish = {}) }
        compose.mainClock.advanceTimeBy(500L)
        val first = frame()
        compose.mainClock.advanceTimeBy(600L)
        assertFalse("the guide's mark did not move", first.sameAs(frame()))
    }
}
