package com.yaz.launcher.screenshot

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.yaz.launcher.LocalWallpaperColors
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.checkScreen
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.LocalShowLabels
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.component.LocalLeftHanded
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Apps panel open over the busy wallpaper (yellow, blue, near black), drawn under the phone's own SPEC_2026 schemes (PhoneSchemes: CMF, a
 * light wallpaper by night, a dark one by day, and the monochrome style by night) for the owner (point 47). Phone size only, named
 * scheme2026_*; the pictures of the app's own palette stay as they are. The frame is LauncherScreenshotTest's showApp: the app's AppTheme, then
 * the scheme laid over it by MaterialExpressiveTheme as Dialer's Frame does, so the type and the motion stay the app's.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/Scheme2026ScreenshotTest.kt#Scheme2026ScreenshotTest
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#Frame
 * not ported: tabsDialpadButton, recentsFilterMenu, settingsFilledButton, callButtonsOneOn, callKeypad, openFilterMenu, call, tabs, both's call list,
 * allowAndSeen (point 47: Dialer's screens; Launcher's is the Apps panel)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class Scheme2026ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // The stores read through Koin, as LauncherScreenshotTest starts it.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() {
        stopKoin()
    }

    private val busy = listOf(Color(0xFFFFEB3B), Color(0xFF1B6EF3), Color(0xFF212121))

    private val schemes: List<Triple<String, ColorScheme, Boolean>>
        get() = listOf(
            Triple("light_seed_night", Scheme2026LightSeedNight, true),
            Triple("dark_seed_day", Scheme2026DarkSeedDay, false),
            Triple("monochrome_night", SchemeMonochromeNight, true)
        )

    private val options = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    private var pictures = 0

    // The frame of every picture: the wallpaper (a gradient of the busy colours, which the scrim reads through LocalWallpaperColors), AppTheme, the
    // scheme over it, the quiet glass look and the content colour, as showApp provides them.
    @Composable
    private fun Frame(night: Boolean, scheme: ColorScheme, picture: Int, body: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInspectionMode provides true, LocalWallpaperColors provides busy) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(busy))) {
                AppTheme(darkTheme = night, dynamicColor = false) {
                    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = MaterialTheme.typography) {
                        val store: SettingsStore = GlobalContext.get().get()
                        val settings by store.settings.collectAsState()
                        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
                        CompositionLocalProvider(
                            LocalGlass provides look,
                            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                            LocalLeftHanded provides settings.leftHanded,
                            LocalShowLabels provides settings.drawerShowLabels
                        ) {
                            Box(Modifier.fillMaxSize()) { key(picture) { body() } }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun appsPanelOverBusyWallpaper() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        schemes.forEach { (name, scheme, night) ->
            val picture = pictures++
            setContentFrame(night, scheme, picture)
            compose.waitForIdle()
            val path = "src/test/screenshots/scheme2026_apps_panel_busy_$name.png"
            compose.onRoot().captureRoboImage(path, roborazziOptions = options)
            checkScreen(path)
        }
    }

    // The content set on the activity in the frame, as Dialer's capture sets it (compose.activity.setContent { Frame(...) }).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#captureScheme
    private fun setContentFrame(night: Boolean, scheme: ColorScheme, picture: Int) {
        compose.activity.setContent {
            Frame(night, scheme, picture) {
                HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
            }
        }
    }
}
