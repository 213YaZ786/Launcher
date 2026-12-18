package com.yaz.launcher.feature

// Each view shows the mark in the middle while its data loads, and its empty state only once it is loaded and empty (Dialer's RecentsScreen:
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#RecentsScreen).
// Compose's testing API (https://developer.android.com/develop/ui/compose/testing), the setup of this app's screenshot test (LauncherScreenshotTest):
// Koin started with the app's module, the theme, the glass look and inspection mode as showApp gives them. The clock is held: the mark's
// infinite loop never lets a test idle.
import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.activities.ActivitiesScreen
import com.yaz.launcher.feature.activities.Loaded
import kotlinx.coroutines.CompletableDeferred
import com.yaz.launcher.feature.hidden.HiddenAppsContent
import com.yaz.launcher.feature.home.AppsPanel
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.NoTrustListener
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.RecentsPanel
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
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
class LoadingViewsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun start() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
        compose.mainClock.autoAdvance = false
    }

    @After
    fun stop() {
        stopKoin()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize()) { content() }
                    }
                }
            }
        }
    }

    private fun text(id: Int) = compose.activity.getString(id)

    private fun assertLoading() {
        compose.onNodeWithTag("loading").assertExists()
    }

    private fun assertNotLoading() {
        compose.onNodeWithTag("loading").assertDoesNotExist()
    }

    private val notLoaded = LauncherState(loaded = false)

    // ---- Hidden apps

    @Test
    fun hiddenAppsLoading() {
        show { HiddenAppsContent(notLoaded, emptySet(), hasSecureKeyguard = true, listener = NoTrustListener) }
        assertLoading()
        compose.onNodeWithText(Fixtures.full.apps.first().label).assertDoesNotExist()
    }

    // LoadTrustComponentsTask.onPostExecute: the list shows once loaded
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/LoadTrustComponentsTask.java#doInBackground
    @Test
    fun hiddenAppsLoaded() {
        show { HiddenAppsContent(Fixtures.full, emptySet(), hasSecureKeyguard = true, listener = NoTrustListener) }
        assertNotLoading()
        compose.onNodeWithText(Fixtures.full.apps.first().label).assertExists()
    }

    // ---- Activities (its own load: the activities of the package, off the main thread)

    private fun install(packageName: String) {
        val app = ApplicationInfo().apply {
            this.packageName = packageName
            nonLocalizedLabel = "Empty"
            name = "Empty"
            enabled = true
        }
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = app
            activities = emptyArray()
        }
        shadowOf(compose.activity.packageManager).installPackage(info)
    }

    @Test
    fun activitiesLoading() {
        install("com.example.empty")
        // The read is held, as the IO thread holds it before it answers.
        val gate = CompletableDeferred<Loaded>()
        show { ActivitiesScreen("com.example.empty", read = { _, _ -> gate.await() }) }
        assertLoading()
        compose.onNodeWithText(text(R.string.activities_empty_title)).assertDoesNotExist()
    }

    @Test
    fun activitiesEmpty() {
        install("com.example.empty")
        val gate = CompletableDeferred<Loaded>()
        show { ActivitiesScreen("com.example.empty", read = { _, _ -> gate.await() }) }
        assertLoading()
        gate.complete(Loaded("Empty", emptyList()))
        compose.mainClock.advanceTimeBy(500L)
        assertNotLoading()
        compose.onNodeWithText(text(R.string.activities_empty_title)).assertExists()
    }

    // ---- The Apps panel (no empty state of its own: an empty list is an empty grid)

    @Test
    fun appsPanelLoading() {
        show { AppsPanel(notLoaded, emptyList(), HomeActions(), rememberLazyGridState(), allAppsIconSizePx = 144) }
        assertLoading()
    }

    @Test
    fun appsPanelLoadedHasNoMark() {
        show { AppsPanel(Fixtures.full, emptyList(), HomeActions(), rememberLazyGridState(), allAppsIconSizePx = 144) }
        assertNotLoading()
    }

    // ---- The Recents panel

    @Test
    fun recentsPanelLoading() {
        show { RecentsPanel(LauncherState(loaded = false, usageGranted = true), HomeActions(), allAppsIconSizePx = 144) }
        assertLoading()
        compose.onNodeWithText(text(R.string.recents_empty_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.recents_usage_title)).assertDoesNotExist()
    }

    @Test
    fun recentsPanelEmpty() {
        show { RecentsPanel(Fixtures.noRecents, HomeActions(), allAppsIconSizePx = 144) }
        assertNotLoading()
        compose.onNodeWithText(text(R.string.recents_empty_title)).assertExists()
    }
}
