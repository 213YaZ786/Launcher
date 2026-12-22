package com.yaz.launcher

// The screens as drawn on a phone and a tablet, by day and by night, with Glass effects off, at 200 % text and on a 360 dp phone, compared with
// the pictures kept in src/test/screenshots: a block moved or cut in two fails the build. From Now in Android's screenshot helper
// (https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt):
// the screen's size set through Robolectric's qualifiers, inspection mode on, one picture each, pixel for pixel (Roborazzi,
// https://github.com/takahirom/roborazzi). Every page is the app's own composable: Home and its panels over fixed apps, Settings as it opens and
// with each section open, Activities over a package given to Robolectric's package manager, Hidden apps (these three through SettingsActivity's
// root, SettingsWindow), the guide read from the system, and
// Home opening from the guide's Start (frames of the reveal). Settings' dialogs and every long press menu over their real screen, the whole
// screen taken with its windows.
// Every picture is drawn in its window's own frame (showApp): MainActivity's, or SettingsActivity's for its pages, the theme, text size, pure
// black and glass read from the app's SettingsStore, a dark or plain variant written there first. The home is the wallpaper: behind MainActivity's
// frame a fixed gradient stands for the window's wallpaper, the same in every picture. The moves (the panels opening, the long press menu, a
// Settings section folding) are frames on a held clock.
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.Intent
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.AlarmClock
import android.telecom.TelecomManager
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.os.Bundle
import android.os.Process
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.notify.NotificationKeyData
import com.yaz.launcher.data.settings.DateMode
import com.yaz.launcher.data.settings.IconShape
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.PinnedActivity
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.hidden.HiddenAppsContent
import com.yaz.launcher.feature.home.AppMarks
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.cutoutInsets
import androidx.core.view.ViewCompat
import com.yaz.launcher.feature.home.NoTrustListener
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.Insets
import com.yaz.launcher.feature.home.LocalShowLabels
import com.yaz.launcher.ui.component.LocalLeftHanded
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.home.PanelLayout
import com.yaz.launcher.feature.settings.SettingsScreen
import com.yaz.launcher.feature.setup.GuideContent
import com.yaz.launcher.feature.setup.GuideScreen
import com.yaz.launcher.feature.settings.DotsSummary
import com.yaz.launcher.feature.setup.guideTiles
import com.yaz.launcher.ui.component.StartRevealOverlay
import com.yaz.launcher.ui.component.StartRevealState
import com.yaz.launcher.ui.component.startRevealHole
import com.yaz.launcher.ui.checkScreen
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import com.yaz.launcher.ui.theme.AppTheme
import com.yaz.launcher.ui.theme.TEXT_SCALES
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertTrue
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowTelephony
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A plain Application: the app's own starts Koin at its creation, which a second test would start again; Koin is started per test below instead.
@Config(application = android.app.Application::class, sdk = [36])
class LauncherScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // Settings, Activities and the guide read their stores through Koin: started with the app's own module, whose stores read an empty files
    // folder and so give the defaults, as Koin's test guide starts and stops it around each test (https://insert-koin.io/docs/reference/koin-test/testing).
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    // NotificationDots is the process's own: the header's counts are emptied after each test, as the listener's full refresh empties them. The
    // wallpaper's hints given to MainActivity's frame are closed, as its onDestroy closes them.
    @After
    fun stopKoinAgain() {
        stopKoin()
        NotificationDots.onNotificationFullRefresh(emptyList())
        wallpaperColorHints?.close()
        wallpaperColorHints = null
    }

    // Now in Android's DefaultTestDevices, phone and tablet, by Robolectric's qualifiers.
    private val devices = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    // The edge pictures, phone by day only: the 200 % font and the narrowest phone of the suite.
    private val edges = listOf(
        Triple("font200", "w411dp-h914dp-420dpi", 2f),
        Triple("narrow", "w360dp-h760dp-xhdpi", 1f)
    )

    // DefaultRoborazziOptions: pixel-perfect matching, PNGs at half size.
    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    // The activity keeps the saved state of the screen drawn before (a section opened): a key per picture gives each its own.
    private var pictures = 0

    /**
     * Every variant of one screen: phone and tablet by day and by night, the phone again with Glass effects off (`_plain`), then the 200 % font and
     * the 360 dp phone (`_edge_*`). [rtl] draws the phone by day only, in Arabic right to left (the qualifiers ar and ldrtl set the configuration's
     * locale and layout direction, which the edge tabs' windows and Compose's LocalLayoutDirection both follow). [interact] taps what the picture
     * shows opened once the screen has settled. [held] stops the test clock for a page whose mark never rests (an infinite animation keeps
     * waitForIdle busy for ever): the clock moves by hand, half a second, so the page is drawn once settled. [window] takes the whole screen,
     * a dialog's or a menu's window over the page included (see captureForDevice). [host] is the window the page lives in (see showApp).
     * Ported from captureMultiDevice of
     * https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
     * not ported: captureMultiTheme and generateDescription (the dynamic colour and Android theme pairs: Launcher draws its own scheme only),
     * extractSpecs and TestDeviceSpecs (the devices are written as qualifiers), DefaultTestDevices' foldable (none of the suite's variants), and
     * captureForDevice's checkRoboAccessibility (the roborazzi-accessibility-check library is not in the shared catalogue).
     */
    private fun captureMultiDevice(
        screenshotName: String,
        rtl: Boolean = false,
        held: Boolean = false,
        window: Boolean = false,
        host: Host = Host.MAIN,
        interact: () -> Unit = {},
        body: @Composable () -> Unit
    ) {
        if (rtl) {
            val (deviceName, qualifiers) = devices.first()
            captureForDevice("ar-ldrtl-$qualifiers", "src/test/screenshots/${screenshotName}_${deviceName}_light.png", false, false, held, window, host, interact, body)
            return
        }
        devices.forEach { (deviceName, qualifiers) ->
            listOf(false, true).forEach { darkMode ->
                captureForDevice(qualifiers, "src/test/screenshots/${screenshotName}_${deviceName}_${if (darkMode) "dark" else "light"}.png", darkMode, false, held, window, host, interact, body)
            }
        }
        val (deviceName, qualifiers) = devices.first()
        listOf(false, true).forEach { darkMode ->
            captureForDevice(qualifiers, "src/test/screenshots/${screenshotName}_plain_${deviceName}_${if (darkMode) "dark" else "light"}.png", darkMode, true, held, window, host, interact, body)
        }
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            edges.forEach { (edge, edgeQualifiers, fontScale) ->
                RuntimeEnvironment.setFontScale(fontScale)
                captureForDevice(edgeQualifiers, "src/test/screenshots/${screenshotName}_edge_${edge}.png", false, false, held, window, host, interact, body)
            }
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    /**
     * One picture: the qualifiers set first, the variant written to the app's settings (night for [darkMode], Glass effects off for [plain]),
     * then the content set on the activity again in its window's own frame (showApp).
     * Ported from captureForDevice of
     * https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
     * not ported: DeviceConfigurationOverride.DarkMode (the app's own theme setting, as Frontr's setTheme writes it) and the accessibility
     * checks (see above).
     * [window]: a dialog or a long press menu is a window of its own, which the root of the page does not hold; the picture is then the
     * screen's, every window drawn, as Roborazzi's composeDialog sample takes it with captureScreenRoboImage
     * (https://github.com/takahirom/roborazzi/blob/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog).
     */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureForDevice(
        qualifiers: String,
        path: String,
        darkMode: Boolean,
        plain: Boolean,
        held: Boolean,
        window: Boolean,
        host: Host,
        interact: () -> Unit,
        body: @Composable () -> Unit
    ) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        val picture = pictures++
        setTheme(darkMode, plain)
        compose.mainClock.autoAdvance = !held
        showApp(host, picture, body)
        settle(held)
        interact()
        settle(held)
        if (window) {
            captureScreenRoboImage(path, roborazziOptions = roborazziOptions)
        } else {
            compose.onRoot().captureRoboImage(path, roborazziOptions = roborazziOptions)
        }
        checkScreen(path)
    }

    private fun settle(held: Boolean) {
        if (held) compose.mainClock.advanceTimeBy(500L) else compose.waitForIdle()
    }

    // The window a page lives in: MainActivity's, transparent over the wallpaper (Home, its panels and menus, the guide at the first start), or
    // SettingsActivity's, opaque (Settings, Hidden apps, Activities, the guide reopened), whose SettingsWindow paints its ground.
    private enum class Host { MAIN, SETTINGS }

    // MainActivity's wallpaper hints, made once per test as its onCreate makes them, closed after it (stopKoinAgain) as its onDestroy closes them.
    private var wallpaperColorHints: WallpaperColorHints? = null

    /**
     * The window's own frame, as MainActivity.onCreate sets its content: LocalWallpaperColorHints and LocalSystemUiController provided as it
     * provides them, then AppSurface's frame: the theme, pure black, text size and glass read from the SettingsStore, the quiet glass look, the
     * theme's content colour, no ground (the home is the wallpaper). dynamicColor off so the pictures do not depend on the machine's palette;
     * inspection mode on as captureForDevice sets it. [Host.MAIN] lies over the window's wallpaper, a fixed gradient here (Theme.Launcher's
     * windowShowWallpaper); [Host.SETTINGS] is SettingsActivity's setContent, AppSurface alone, its pages in SettingsWindow. [picture] keys
     * the page, so each picture starts from its own state.
     * Ported from showApp of
     * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/screenshot/ListingScreenshotTest.kt#showApp
     * Differences: AppTheme in place of FrontrTheme, the stored text size read as AppSurface reads it (a step outside TEXT_SCALES reads as 1),
     * LocalContentColor as AppSurface provides it, and no glassGround (Launcher's AppSurface paints none; SettingsWindow paints Settings').
     * not ported: DisplayPrefs (Frontr's compact posts and square avatars: Launcher draws no posts), FrontrApp (each picture gives its own
     * screen; LauncherApp would load the phone's apps), the clock held from the start and settle(1_000) (a still picture waits for idle or
     * holds the clock itself, see captureForDevice; the moves hold it in recordVideo), and MainActivity's and AppSurface's enableEdgeToEdge
     * with its bar styles, as Frontr's showApp leaves them (Robolectric draws no system bar)
     */
    private fun showApp(host: Host, picture: Int, body: @Composable () -> Unit) {
        val activity = compose.activity
        val hintsOfWallpaper = wallpaperColorHints ?: WallpaperColorHints(activity).also { wallpaperColorHints = it }
        val systemUiController = SystemUiController(activity.window, activity.window.decorView)
        activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                val store: SettingsStore = GlobalContext.get().get()
                val settings by store.settings.collectAsState()
                val dark = when (settings.themeMode) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
                val surface: @Composable () -> Unit = {
                    AppTheme(
                        darkTheme = dark,
                        dynamicColor = false,
                        pureBlack = settings.pureBlack,
                        textScale = settings.textScale.takeIf { it in TEXT_SCALES } ?: 1f
                    ) {
                        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
                        CompositionLocalProvider(
                            LocalGlass provides look,
                            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                            // AppSurface's LocalLeftHanded and LocalShowLabels, read from the same store.
                            LocalLeftHanded provides settings.leftHanded,
                            LocalShowLabels provides settings.drawerShowLabels
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                key(picture) { body() }
                            }
                        }
                    }
                }
                when (host) {
                    Host.MAIN -> Wallpaper {
                        CompositionLocalProvider(
                            LocalWallpaperColorHints provides hintsOfWallpaper.hints,
                            LocalSystemUiController provides systemUiController,
                            content = surface
                        )
                    }
                    Host.SETTINGS -> surface()
                }
            }
        }
    }

    // The app's own settings, as Settings > Appearance writes them: the theme (night for a dark picture, day otherwise) and Glass effects (off for
    // `_plain`). Ported from setTheme of
    // https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/screenshot/ListingScreenshotTest.kt#setTheme
    // not ported: its settle(500) (the content is set after it, reading the store at its first composition)
    private fun setTheme(darkMode: Boolean, plain: Boolean = false) {
        GlobalContext.get().get<SettingsStore>().update {
            it.copy(themeMode = if (darkMode) ThemeMode.DARK else ThemeMode.LIGHT, glass = !plain)
        }
    }

    // A node found by its text, as Compose's testing guide taps one; on a tablet a section's name is on its row and on its page, so the first.
    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
    }

    // Waits for a text drawn after a load off the main thread (Activities reads the package on the IO dispatcher).
    private fun waitFor(text: String) {
        compose.waitUntil(10_000L) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    // A tile found by its name and acted on through its own OnClick action, as Compose's testing guide acts on a node: no position on screen
    // is needed, so a tile below the fold of a phone opens too (https://developer.android.com/develop/ui/compose/testing/interactions;
    // hasClickAction and performSemanticsAction of
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Filters.kt#hasClickAction).
    private fun act(text: String) {
        compose.waitForIdle()
        compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    }

    // A long press through the node's own OnLongClick action, the one TalkBack runs (Filters.kt's hasKey, with the action's label read):
    // [matcher] picks the item, [label] the long press it carries (an app is in the Apps panel and in Recents at once, each cell its own label).
    private fun longPress(matcher: SemanticsMatcher?, label: String? = null) {
        val longClick = SemanticsMatcher("long press ${label.orEmpty()}") { node ->
            val action = node.config.getOrNull(SemanticsActions.OnLongClick)
            action?.action != null && (label == null || action.label == label)
        }
        compose.waitForIdle()
        // The kit's PillMenu lifts the picture its tracker recorded when the item was last drawn; Robolectric draws no frame of its own, so the
        // screen is drawn once first, as a phone has drawn it before any finger lands (YAZ/Contacts, LongPressMenuScreenshotTest.kt, hold).
        compose.onRoot().captureToImage()
        compose.onAllNodes(if (matcher == null) longClick else matcher and longClick).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
    }

    // The window's wallpaper, behind MainActivity's frame only (showApp): a fixed gradient, the same in every picture, never the theme's ground.
    @Composable
    private fun Wallpaper(content: @Composable () -> Unit) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B5BA5), Color(0xFFB5651D)))),
            content = { content() }
        )
    }

    // The forty apps with the names that try a layout: one letter, an Arabic name, a very long single word (hyphenated, then ellipsized past
    // the second line) and the longest name of the list.
    private val edgeNames: LauncherState = Fixtures.full.copy(
        apps = Fixtures.full.apps.mapIndexed { i, app ->
            when (i) {
                1 -> app.copy(label = "X")
                4 -> app.copy(label = "المصحف الشريف برواية حفص")
                7 -> app.copy(label = "Donaudampfschifffahrtsgesellschaft")
                else -> app
            }
        }
    )

    // ---- Home and its panels.

    @Test
    fun home() = captureMultiDevice("home") {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions())
    }

    // The bars over the wallpaper (point 46): SysUiScrim's top gradient under a shown status bar, then with the bottom one of three button
    // navigation (the wallpaper here has no dark text, so both are drawn).
    // Ported from captureMultiDevice of
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun homeStatusBar() = captureMultiDevice("home_status_bar") {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), insets = Insets(top = 63))
    }

    @Test
    fun homeThreeButtons() = captureMultiDevice("home_three_buttons") {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), insets = Insets(top = 63, bottom = 126))
    }

    // Right to left (Arabic): the panels and the tabs stay on the edge their swipe comes from, the text and the apps read right to left. Robolectric
    // places a dialog window's Gravity.START on the left whatever the configuration, so the tab (a dialog window) shows on the left here; on a phone
    // the window manager reads the configuration (WindowState.isRtl) and puts it on the right.
    @Test
    fun homeRightToLeft() = captureMultiDevice("home_rtl", rtl = true) {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions())
    }

    @Test
    fun appsPanelRightToLeft() = captureMultiDevice("apps_panel_rtl", rtl = true) {
        HomeContent(edgeNames, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    @Test
    fun appsPanel() = captureMultiDevice("apps_panel") {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    // Forty apps with a one-letter name, an Arabic name and the longest name of the list.
    @Test
    fun appsPanelNames() = captureMultiDevice("apps_panel_names") {
        HomeContent(edgeNames, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    // The marks over the icons (point 18): an update waiting in Store alone on Calculator and on Camera (a red icon, the badge's own colour), the
    // notification dot alone on Calendar, both on Clock and on Keyboard (red). Fed to HomeContent as HomeScreen feeds it from the model.
    private fun appsNamed(vararg labels: String) = Fixtures.apps.filter { it.label in labels }

    private val markedApps = AppMarks(
        dots = appsNamed("Calendar", "Clock", "Keyboard").map { DotKey(it.packageName, it.user) }.toSet(),
        updates = appsNamed("Calculator", "Camera", "Clock", "Keyboard").map { it.packageName }.toSet()
    )

    // The phone by day and by night, then right to left (Arabic), where the update mark takes the top right and the dot the top left. Each
    // picture by captureForDevice, as captureMultiDevice takes its phone and its rtl variant, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun appsPanelMarks() {
        val (deviceName, qualifiers) = devices.first()
        val body: @Composable () -> Unit = {
            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT, marks = markedApps)
        }
        listOf(false, true).forEach { darkMode ->
            val path = "src/test/screenshots/apps_panel_marks_${deviceName}_${if (darkMode) "dark" else "light"}.png"
            captureForDevice(qualifiers, path, darkMode, false, false, false, Host.MAIN, {}, body)
        }
        captureForDevice("ar-ldrtl-$qualifiers", "src/test/screenshots/apps_panel_marks_rtl_${deviceName}_light.png", false, false, false, false, Host.MAIN, {}, body)
    }

    // An archived app (Android 15) in the panel: its name starts with the cloud, BubbleTextView.applyLabel's setTextWithArchivingIcon
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/BubbleTextView.java#L646-L651).
    // The phone by day.
    @Test
    fun appsPanelWithAnArchivedApp() {
        val (deviceName, qualifiers) = devices.first()
        captureForDevice(
            qualifiers, "src/test/screenshots/apps_panel_archived_${deviceName}_light.png", false, false, false, false, Host.MAIN, {}
        ) {
            HomeContent(Fixtures.withArchived, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
        }
    }

    // The work profile running and the private space locked, then the work profile paused and the private space unlocked.
    @Test
    fun appsPanelWithProfiles() = captureMultiDevice("apps_panel_profiles") {
        HomeContent(Fixtures.withProfiles, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    @Test
    fun appsPanelWithPausedWork() = captureMultiDevice("apps_panel_paused_work") {
        HomeContent(Fixtures.withPausedWork, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    // Few apps: each profile starts a new column at its first row; the private space locked shows its header only, then unlocked with its apps.
    @Test
    fun appsPanelWithLockedPrivate() = captureMultiDevice("apps_panel_locked_private") {
        HomeContent(Fixtures.withLockedPrivate, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    @Test
    fun appsPanelWithUnlockedPrivate() = captureMultiDevice("apps_panel_unlocked_private") {
        HomeContent(Fixtures.withUnlockedPrivate, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
    }

    // Apps given to the swipe up (a vertical grid, screen wide) and to the swipe right (the left panel, the right one mirrored).
    @Test
    fun appsPanelFromTheBottom() = captureMultiDevice("apps_panel_bottom") {
        HomeContent(Fixtures.withProfiles, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM, layout = PanelLayout(bottom = PanelKind.APPS))
    }

    @Test
    fun appsPanelFromTheLeft() = captureMultiDevice("apps_panel_left") {
        HomeContent(
            Fixtures.withProfiles, ThemeMode.SYSTEM, HomeActions(), initial = Panel.LEFT,
            layout = PanelLayout(left = PanelKind.APPS, right = PanelKind.NONE)
        )
    }

    // The side panel scrolled with apps beyond on both ends (point 48): both ends fade, whatever the side and the direction. The grid is the
    // one scrolling node of the page, scrolled by its own scroll-to-index action. Each picture by captureForDevice, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
    private fun scrollPanelTo(index: Int) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(index)
    }

    @Test
    fun appsPanelFromTheLeftScrolled() {
        val (deviceName, qualifiers) = devices.first()
        captureForDevice(
            qualifiers, "src/test/screenshots/apps_panel_left_scrolled_${deviceName}_light.png", false, false, false, false, Host.MAIN, { scrollPanelTo(12) }
        ) {
            HomeContent(
                edgeNames, ThemeMode.SYSTEM, HomeActions(), initial = Panel.LEFT,
                layout = PanelLayout(left = PanelKind.APPS, right = PanelKind.NONE)
            )
        }
    }

    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
    @Test
    fun appsPanelFromTheRightScrolledRightToLeft() {
        val (deviceName, qualifiers) = devices.first()
        captureForDevice(
            "ar-ldrtl-$qualifiers", "src/test/screenshots/apps_panel_scrolled_rtl_${deviceName}_light.png", false, false, false, false, Host.MAIN,
            { scrollPanelTo(12) }
        ) {
            HomeContent(edgeNames, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
        }
    }

    @Test
    fun recentsPanel() = captureMultiDevice("recents_panel") {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
    }

    // The first nine of the edge names as recents: the one letter, the Arabic name and the long single word under their icons. Each variant by
    // captureMultiDevice, as the pictures above, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun recentsPanelNames() = captureMultiDevice("recents_panel_names") {
        HomeContent(edgeNames.copy(recents = edgeNames.apps.take(9)), ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
    }

    @Test
    fun recentsWithoutUsageAccess() = captureMultiDevice("recents_no_usage") {
        HomeContent(Fixtures.noUsage, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
    }

    // Usage access granted, no app opened yet: the empty state, by the same captureMultiDevice of
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun recentsEmpty() = captureMultiDevice("recents_empty") {
        HomeContent(Fixtures.noRecents, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
    }

    // Recents losing an app (point 15): its cells on the Apps panel's item motion, the removed icon fading out, the later ones and the block sliding
    // to their place. A filmstrip as the reveal's below: the test clock stopped, the second of the nine recents taken out of the list as
    // removeFromRecents has the model do, a frame at each instant after, phone size, by day: recents_remove_light.png, and the frame at 96 ms,
    // mid-slide, recents_remove_detail_light.png. The 0 ms frame is the list before (the change waits for the clock's next frame). Drawn in
    // MainActivity's frame (showApp), through HomeContent.
    // Ported from StartRevealDraftScreenshotTest of
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/StartRevealDraftScreenshotTest.kt#StartRevealDraftScreenshotTest
    private val removalTimes = listOf(0, 16, 48, 96, 160, 320, 640)

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun recentsRemoval() {
        RuntimeEnvironment.setQualifiers(devices.first().second)
        var state by mutableStateOf(Fixtures.full)
        compose.mainClock.autoAdvance = false
        setTheme(darkMode = false)
        showApp(Host.MAIN, pictures++) {
            Box(Modifier.testTag("stage").fillMaxSize().clipToBounds()) {
                HomeContent(state, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        state = state.copy(recents = state.recents - state.recents[1])
        val frames = mutableListOf<Bitmap>()
        var elapsed = 0
        removalTimes.forEach { t ->
            compose.mainClock.advanceTimeBy((t - elapsed).toLong())
            elapsed = t
            frames += compose.onNodeWithTag("stage").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        }
        compose.mainClock.autoAdvance = true
        sheet(false, frames, removalTimes, "recents_remove")
        frames[removalTimes.indexOf(96)].captureRoboImage("src/test/screenshots/recents_remove_detail_light.png", roborazziOptions = roborazziOptions)
    }

    // ---- The panels' header (PanelHeader, laid out as SystemUI's ExpandedShadeHeader), drawn through the home's own root over the open Apps
    // panel, with what the system tells it set through Robolectric's shadows (ShadowBatteryManager, ShadowPowerManager, ShadowAlarmManager,
    // ShadowAudioManager, ShadowTelecomManager, ShadowTelephony.ShadowSms), as a phone would give it: the battery's sticky ACTION_BATTERY_CHANGED,
    // its time to full, the battery saver, the next alarm clock, the ringer, the default phone and messages apps, and the counts NotificationDots
    // publishes.

    private val dialerApp = "com.yaz.dialer"
    private val messagesApp = "com.yaz.sms"

    private fun headerData(level: Int, charging: Boolean, saver: Boolean = false, alarm: Boolean = false, vibrate: Boolean = false, counts: Boolean = false) {
        val context = RuntimeEnvironment.getApplication()
        val status = if (charging) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_DISCHARGING
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, level)
                .putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_STATUS, status)
                .putExtra(BatteryManager.EXTRA_PLUGGED, if (charging) BatteryManager.BATTERY_PLUGGED_AC else 0)
        )
        shadowOf(context.getSystemService(BatteryManager::class.java)).setChargeTimeRemaining(70 * 60_000L)
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsPowerSaveMode(saver)
        if (alarm) {
            val showIntent = PendingIntent.getActivity(context, 0, Intent(AlarmClock.ACTION_SHOW_ALARMS), PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(AlarmManager::class.java).setAlarmClock(
                AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 6 * 60 * 60_000L, showIntent),
                PendingIntent.getBroadcast(context, 0, Intent("alarm").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
            )
        }
        if (vibrate) context.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_VIBRATE
        if (counts) {
            shadowOf(context.getSystemService(TelecomManager::class.java)).setDefaultDialerPackage(dialerApp)
            ShadowTelephony.ShadowSms.setDefaultSmsPackage(messagesApp)
            NotificationDots.onNotificationPosted(DotKey(dialerApp, Process.myUserHandle()), NotificationKeyData("missed", 2))
            NotificationDots.onNotificationPosted(DotKey(messagesApp, Process.myUserHandle()), NotificationKeyData("unread", 5))
        }
    }

    // The header over the Apps panel on the right, in the date mode given.
    @Composable
    private fun HeaderOverApps(dateMode: DateMode = DateMode.BOTH) {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT, dateMode = dateMode)
    }

    // One picture, the phone by day, of the header in one state ([qualifiers] and [fontScale] for the narrow phone at 200 %).
    private fun headerPicture(
        name: String,
        qualifiers: String = devices.first().second,
        fontScale: Float = 1f,
        interact: () -> Unit = {},
        body: @Composable () -> Unit
    ) {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(fontScale)
            captureForDevice(qualifiers, "src/test/screenshots/$name.png", false, false, false, false, Host.MAIN, interact, body)
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // Charging with its time to full, an alarm, the phone on vibrate, a missed call and unread messages, both calendars: every variant.
    @Test
    fun header() {
        headerData(level = 76, charging = true, alarm = true, vibrate = true, counts = true)
        captureMultiDevice("header") { HeaderOverApps() }
    }

    @Test
    fun headerRightToLeft() {
        headerData(level = 76, charging = true, alarm = true, vibrate = true, counts = true)
        captureMultiDevice("header_rtl", rtl = true) { HeaderOverApps() }
    }

    // Each date mode, the battery alone.
    @Test
    fun headerGregorian() {
        headerData(level = 64, charging = false)
        headerPicture("header_gregorian_phone_light") { HeaderOverApps(DateMode.GREGORIAN) }
    }

    @Test
    fun headerHijri() {
        headerData(level = 64, charging = false)
        headerPicture("header_hijri_phone_light") { HeaderOverApps(DateMode.HIJRI) }
    }

    // The battery saver, then 20 % or less.
    @Test
    fun headerSaver() {
        headerData(level = 45, charging = false, saver = true)
        headerPicture("header_saver_phone_light") { HeaderOverApps() }
    }

    @Test
    fun headerLow() {
        headerData(level = 12, charging = false)
        headerPicture("header_low_phone_light") { HeaderOverApps() }
    }

    // A phone with a camera hole at the top, in the middle then in the corner (point 59): the cut-out's insets given to the window as HeaderCutoutTest
    // gives them, the header drawn under it and nothing of it in its band; each picture by captureForDevice, as captureMultiDevice takes its phone, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    private fun cutoutGiven(centre: Boolean): () -> Unit = {
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, cutoutInsets(centre)) }
    }

    @Test
    fun headerCutoutCentre() {
        headerData(level = 76, charging = true, alarm = true, vibrate = true, counts = true)
        headerPicture("header_cutout_centre_phone_light", interact = cutoutGiven(centre = true)) { HeaderOverApps() }
    }

    @Test
    fun headerCutoutCorner() {
        headerData(level = 76, charging = true, alarm = true, vibrate = true, counts = true)
        headerPicture("header_cutout_corner_phone_light", interact = cutoutGiven(centre = false)) { HeaderOverApps() }
    }

    // Every app hidden (point 58's empty view): "No apps", "Every app is hidden" and the Hidden apps button, the Apps panel through
    // captureMultiDevice like the other Apps panel pictures, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun appsPanelAllHidden() = captureMultiDevice("apps_panel_all_hidden") {
        HomeContent(
            Fixtures.noRecents.copy(apps = emptyList(), hidden = Fixtures.apps.take(2)),
            ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT
        )
    }

    // A long date in a narrow row: the narrowest phone at 200 %, charging, with an alarm and the ringer's mode, takes the shorter patterns.
    @Test
    fun headerShortDate() {
        headerData(level = 76, charging = true, alarm = true, vibrate = true)
        headerPicture("header_short_date_narrow_font200", qualifiers = edges[1].second, fontScale = 2f) { HeaderOverApps() }
    }

    // Left-handed (point 44): the gear at the start of the header's first row, the store's leftHanded read by the frame as AppSurface reads it.
    // Dialer's leftHandedMagnifierOnTheLeft: the screen drawn left-handed, its first element read on the left.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/MenusAndSearchTest.kt#leftHandedMagnifierOnTheLeft
    @Test
    fun headerLeftHanded() {
        headerData(level = 64, charging = false)
        GlobalContext.get().get<SettingsStore>().update { it.copy(leftHanded = true) }
        headerPicture("header_left_handed_phone_light") { HeaderOverApps() }
        assertTrue("the gear sits on the start side", gearCentre() < compose.onRoot().fetchSemanticsNode().size.width / 2f)
    }

    // The same header with the setting off: the gear at the end, read from its bounds (Compose's semantics tree, boundsInRoot of a fetched node:
    // https://developer.android.com/develop/ui/compose/testing#finders).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/MenusAndSearchTest.kt#leftHandedMagnifierOnTheLeft
    @Test
    fun headerRightHanded() {
        headerData(level = 64, charging = false)
        // The picture is headerGregorian's own, taken again as it is.
        headerPicture("header_gregorian_phone_light") { HeaderOverApps(DateMode.GREGORIAN) }
        assertTrue("the gear sits on the end side", gearCentre() > compose.onRoot().fetchSemanticsNode().size.width / 2f)
    }

    // The header's gear is the topmost node described "Settings" (the panel's own Settings row sits lower).
    // https://developer.android.com/develop/ui/compose/testing#finders
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/MenusAndSearchTest.kt#leftHandedMagnifierOnTheLeft
    private fun gearCentre(): Float = compose.onAllNodes(hasContentDescription("Settings")).fetchSemanticsNodes()
        .map { it.boundsInRoot }.minByOrNull { it.top }!!.center.x

    // App names off (point 40): the Apps panel with the icons alone, drawn as headerPicture draws the header's states.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/MenusAndSearchTest.kt#leftHandedMagnifierOnTheLeft
    @Test
    fun appsPanelWithoutNames() {
        GlobalContext.get().get<SettingsStore>().update { it.copy(drawerShowLabels = false) }
        headerPicture("apps_panel_without_names_phone_light") {
            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
        }
        // No name is drawn (the merged cell says no text), each cell keeping its name as its description (BubbleTextView's).
        val name = Fixtures.apps.first().label
        assertTrue(compose.onAllNodesWithText(name).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasContentDescription(name, substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    // With the names on (the default), the same cell draws its name.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/MenusAndSearchTest.kt#leftHandedMagnifierOnTheLeft
    @Test
    fun appsPanelWithNames() {
        headerPicture("apps_panel_phone_light") {
            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
        }
        val name = Fixtures.apps.first().label
        assertTrue(compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty())
    }

    // ---- Settings, the real screen over the default settings (the store reads an empty files folder), drawn through SettingsActivity's own
    // root, SettingsWindow and SettingsApp, as its onCreate sets them inside AppSurface (here showApp's Host.SETTINGS).

    private fun settings(screenshotName: String, open: String? = null) =
        captureMultiDevice(screenshotName, host = Host.SETTINGS, interact = { if (open != null) tap(open) }) {
            SettingsWindow { SettingsApp() }
        }

    @Test
    fun settingsFolded() = settings("settings")

    @Test
    fun settingsAppearance() = settings("settings_appearance", open = "Appearance")

    @Test
    fun settingsLayout() = settings("settings_layout", open = "Layout")

    @Test
    fun settingsAbout() = settings("settings_about", open = "About")

    // Appearance right to left: the title centred and the tiles mirrored. captureMultiDevice's rtl, as homeRightToLeft above, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun settingsAppearanceRightToLeft() =
        captureMultiDevice("settings_appearance_rtl", rtl = true, host = Host.SETTINGS, interact = { tap("Appearance") }) {
            SettingsWindow { SettingsApp() }
        }

    // The Glass effects tile on the real Settings page, tapped off and on again: the setting AppSurface reads follows each tap. Found by its text
    // and clicked as Compose's testing guide does (https://developer.android.com/develop/ui/compose/testing#finders).
    @Test
    fun glassSwitchBothWays() {
        val store = GlobalContext.get().get<SettingsStore>()
        // The tablet: the open section's tiles sit beside the list, all in view, so the tap lands on the tile.
        RuntimeEnvironment.setQualifiers(devices.last().second)
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { SettingsScreen(onGuide = {}, onHidden = {}) }
        }
        compose.waitForIdle()
        tap("Appearance")
        compose.waitForIdle()
        org.junit.Assert.assertTrue(store.current.glass)
        tap("Glass effects")
        compose.waitForIdle()
        org.junit.Assert.assertFalse(store.current.glass)
        tap("Glass effects")
        compose.waitForIdle()
        org.junit.Assert.assertTrue(store.current.glass)
    }

    // ---- Settings' dialogs: the real Settings page, its section opened and the tile tapped, the dialog's window over it. Each in every
    // variant by captureMultiDevice, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice

    private fun settingsDialog(screenshotName: String, section: String, tile: String) =
        captureMultiDevice(screenshotName, window = true, host = Host.SETTINGS, interact = { tap(section); act(tile) }) {
            SettingsWindow { SettingsApp() }
        }

    @Test
    fun themeDialog() = settingsDialog("dialog_theme", "Appearance", "Theme")

    @Test
    fun textSizeDialog() = settingsDialog("dialog_text_size", "Appearance", "Text size")

    @Test
    fun dateDialog() = settingsDialog("dialog_date", "Appearance", "Date")

    @Test
    fun updatesDialog() = settingsDialog("dialog_updates", "About", "Updates")

    @Test
    fun swipeLeftDialog() = settingsDialog("dialog_swipe_left", "Layout", "Swipe left")

    // A shape other than the first chosen, so the mark is seen to follow the setting: the accent wash with the glass, the ring in `_plain`.
    @Test
    fun iconShapeDialog() {
        GlobalContext.get().get<SettingsStore>().update { it.copy(iconShape = IconShape.COOKIE_7) }
        settingsDialog("dialog_icon_shape", "Appearance", "Icon shape")
    }

    @Test
    fun backgroundDimDialog() = settingsDialog("dialog_background_dim", "Appearance", "Background dim")

    @Test
    fun edgeTabsDialog() = settingsDialog("dialog_edge_tabs", "Appearance", "Edge tabs")

    // ---- Hidden apps: the screen's content over fixed apps (the route reads the model, which loads the phone's apps), in SettingsActivity's root.

    @Test
    fun hiddenApps() = captureMultiDevice("hidden_apps", host = Host.SETTINGS) {
        SettingsWindow {
            HiddenAppsContent(Fixtures.withHidden, Fixtures.withHidden.apps.take(3).mapTo(HashSet()) { it.packageName }, hasSecureKeyguard = true, listener = NoTrustListener)
        }
    }

    // A one-letter name, an Arabic name and the longest name of the list, hidden.
    @Test
    fun hiddenAppsNames() = captureMultiDevice("hidden_apps_names", host = Host.SETTINGS) {
        SettingsWindow {
            val hiddenNames = edgeNames.apps.take(5) + edgeNames.apps[22]
            HiddenAppsContent(edgeNames.copy(apps = edgeNames.apps - hiddenNames.toSet(), hidden = hiddenNames), emptySet(), hasSecureKeyguard = true, listener = NoTrustListener)
        }
    }

    // TrustAppsAdapter's bind: `mProtectedView.setVisibility(hasSecureKeyguard ? View.VISIBLE : View.GONE)`; nothing hidden, no secure lock: Protect is not shown
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/TrustAppsAdapter.java#onBindViewHolder
    @Test
    fun hiddenAppsNoLock() = captureMultiDevice("hidden_apps_no_lock", host = Host.SETTINGS) {
        SettingsWindow { HiddenAppsContent(Fixtures.full, emptySet(), hasSecureKeyguard = false, listener = NoTrustListener) }
    }

    // Before the model has loaded: the mark in the middle, the clock held so the frame is fixed (captureMultiDevice's `held`, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    // and the same test as hiddenApps above, with its state not loaded).
    @Test
    fun hiddenAppsLoading() = captureMultiDevice("hidden_apps_loading", host = Host.SETTINGS, held = true) {
        SettingsWindow { HiddenAppsContent(LauncherState(loaded = false), emptySet(), hasSecureKeyguard = true, listener = NoTrustListener) }
    }

    // ---- Activities: the real screen over a package given to Robolectric's package manager (ShadowPackageManager.installPackage).

    private fun activity(packageName: String, className: String, label: String, exported: Boolean = true, permission: String? = null) =
        ActivityInfo().apply {
            this.packageName = packageName
            name = "$packageName.$className"
            nonLocalizedLabel = label
            this.exported = exported
            enabled = true
            this.permission = permission
        }

    private fun install(packageName: String, label: String, activities: List<ActivityInfo>) {
        val app = ApplicationInfo().apply {
            this.packageName = packageName
            nonLocalizedLabel = label
            name = label
            enabled = true
        }
        activities.forEach { it.applicationInfo = app }
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = app
            this.activities = activities.toTypedArray()
        }
        shadowOf(compose.activity.packageManager).installPackage(info)
    }

    // The args Home's long press gives SettingsActivity for an app's Activities (HomeScreen's openActivities: the page as the args' root, as
    // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/settings/SettingsActivity.java#onPreferenceStartScreen
    // puts it), the package beside it: SettingsApp opens on Activities.
    private fun activitiesArgs(packageName: String) = Bundle().apply {
        putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.ACTIVITIES)
        putString(Routes.PACKAGE, packageName)
    }

    @Test
    fun activities() {
        val pkg = "com.example.tools"
        install(
            pkg, "Tools",
            listOf(
                activity(pkg, "MainActivity", "Tools"),
                activity(pkg, "settings.AdvancedNetworkDiagnosticsAndCertificateInspectorActivity", "Advanced network diagnostics and certificate inspector"),
                activity(pkg, "ArabicSettingsActivity", "الإعدادات المتقدمة للشبكة"),
                activity(pkg, "X", "X"),
                activity(pkg, "InternalDebugActivity", "Internal debug", exported = false),
                activity(pkg, "GuardedActivity", "Guarded", permission = "com.example.tools.permission.OPEN")
            )
        )
        // One activity already in the Apps panel, so its row shows the pin.
        GlobalContext.get().get<SettingsStore>().update { it.copy(pinned = listOf(PinnedActivity(pkg, "$pkg.X", 0L, "X"))) }
        captureMultiDevice("activities", host = Host.SETTINGS, interact = { waitFor("Internal debug") }) { SettingsWindow { SettingsApp(activitiesArgs(pkg)) } }
    }

    @Test
    fun activitiesEmpty() {
        install("com.example.empty", "Empty", emptyList())
        captureMultiDevice("activities_empty", host = Host.SETTINGS, interact = { waitFor("No activities") }) { SettingsWindow { SettingsApp(activitiesArgs("com.example.empty")) } }
    }

    // ---- The long press menus: the real screens, the item long pressed through its own action, the menu's window over the page (PillMenu: the
    // item lifted, GlassMenu's groups under it). Each in every variant by captureMultiDevice, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice

    // The wallpaper's: Wallpaper and Settings (Trebuchet's OptionsPopupView), from the node's "Home options" long press.
    @Test
    fun wallpaperMenu() = captureMultiDevice("menu_wallpaper", window = true, interact = { longPress(null, "Home options") }) {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions())
    }

    // An app's in the Apps panel: its four shortcuts (the last with a long name), Activities, App info, Hide, then Uninstall in red. HomeActions'
    // shortcuts and getButtonType answer as the default home with an app that can be uninstalled; no recents, so the app's only cell is the panel's.
    private fun shortcut(id: String, label: String) =
        ShortcutInfo.Builder(compose.activity, id).setShortLabel(label).setIntent(Intent(Intent.ACTION_VIEW)).build()

    @Test
    fun appMenu() {
        val shortcuts = listOf(
            shortcut("scientific", "Scientific"),
            shortcut("history", "History"),
            shortcut("converter", "Converter"),
            shortcut("currencies", "Convert currencies at today's exchange rates")
        )
        val actions = HomeActions(shortcuts = { shortcuts }, setupItemInfo = { AppActions.UNINSTALL })
        captureMultiDevice("menu_app", window = true, interact = { longPress(hasContentDescription("Calculator"), "Shortcut Menu") }) {
            HomeContent(Fixtures.full.copy(recents = emptyList()), ThemeMode.SYSTEM, actions, initial = Panel.RIGHT, marks = Fixtures.fourShortcuts)
        }
    }

    // A recent's: Remove from this list, then the app's rows (Activities, App info, Hide, Uninstall in red); the cell found by its own "Options" long press (the Apps panel holds the app too).
    @Test
    fun recentMenu() = captureMultiDevice("menu_recent", window = true, interact = {
        longPress(hasContentDescription(Fixtures.full.recents.first().label), "Options")
    }) {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
    }

    // An activity's in Activities: Add to Apps, on the row with the longest name.
    @Test
    fun activityMenu() {
        val pkg = "com.example.tools"
        install(
            pkg, "Tools",
            listOf(
                activity(pkg, "MainActivity", "Tools"),
                activity(pkg, "settings.AdvancedNetworkDiagnosticsAndCertificateInspectorActivity", "Advanced network diagnostics and certificate inspector"),
                activity(pkg, "X", "X")
            )
        )
        val long = "Advanced network diagnostics and certificate inspector"
        captureMultiDevice("menu_activity", window = true, host = Host.SETTINGS, interact = { waitFor(long); longPress(hasText(long)) }) { SettingsWindow { SettingsApp(activitiesArgs(pkg)) } }
    }

    // ---- The home's menus beside their item (point 13): the icon stays at its place and the menu opens beside it, as Trebuchet's ArrowPopup
    // places its container (the kit's PillMenu placed beside). Phone by day and by night, then the 200 % font, where the Apps panel has 4 rows
    // to the 5 at full size: each picture names the cell at the same place in both. captureMultiDevice's variants, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice

    private fun captureBeside(screenshotName: String, interact: (fontScale: Float) -> Unit, body: @Composable () -> Unit) {
        val (deviceName, qualifiers) = devices.first()
        listOf(false, true).forEach { darkMode ->
            captureForDevice(qualifiers, "src/test/screenshots/${screenshotName}_${deviceName}_${if (darkMode) "dark" else "light"}.png", darkMode, false, false, true, Host.MAIN, { interact(1f) }, body)
        }
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            val (edge, edgeQualifiers, fontScale) = edges.first()
            RuntimeEnvironment.setFontScale(fontScale)
            captureForDevice(edgeQualifiers, "src/test/screenshots/${screenshotName}_edge_${edge}.png", false, false, false, true, Host.MAIN, { interact(fontScale) }, body)
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // An app's menu beside its icon in the Apps panel, the same rows as appMenu's: [fullSize] the cell long pressed at full size, [doubleSize]
    // the one at the same place at 200 %.
    private fun appMenuBeside(screenshotName: String, fullSize: String, doubleSize: String) {
        val shortcuts = listOf(
            shortcut("scientific", "Scientific"),
            shortcut("history", "History"),
            shortcut("converter", "Converter"),
            shortcut("currencies", "Convert currencies at today's exchange rates")
        )
        val actions = HomeActions(shortcuts = { shortcuts }, setupItemInfo = { AppActions.UNINSTALL })
        captureBeside(screenshotName, interact = { fontScale ->
            longPress(hasContentDescription(if (fontScale > 1f) doubleSize else fullSize), "Shortcut Menu")
        }) {
            HomeContent(Fixtures.full.copy(recents = emptyList()), ThemeMode.SYSTEM, actions, initial = Panel.RIGHT, marks = Fixtures.fourShortcuts)
        }
    }

    // Column 1, its middle row: above the icon, aligned to its left.
    @Test
    fun appMenuBesideColumn1() = appMenuBeside("menu_app_beside_column1", "Camera", "Camera")

    // Column 3, its middle row: above the icon, aligned to its right.
    @Test
    fun appMenuBesideColumn3() = appMenuBeside("menu_app_beside_column3", "Notes", "Messages")

    // The top row, in the middle column: below the icon, centred across (the menu is wider than either side leaves).
    @Test
    fun appMenuBesideTopRow() = appMenuBeside("menu_app_beside_top_row", "Dialer", "Contacts")

    // The bottom row, in the middle column: above the icon, centred across.
    @Test
    fun appMenuBesideBottomRow() = appMenuBeside("menu_app_beside_bottom_row", "Maps", "Gallery")

    // A long press of the finger at a place of the node whose long press is [label], [x] and [y] in parts of its size: Compose's touch
    // injection (https://developer.android.com/develop/ui/compose/testing/interactions, performTouchInput and longClick).
    private fun touchLongPress(label: String, x: Float, y: Float) {
        val longClick = SemanticsMatcher("long press $label") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label }
        compose.waitForIdle()
        compose.onAllNodes(longClick).onFirst().performTouchInput { longClick(percentOffset(x, y)) }
    }

    // The wallpaper's at a touch, the finger held where WorkspaceTouchListener takes it: the options beside the touch's square
    // (Launcher.showDefaultOptions(x, y), OptionsPopupView.show).
    @Test
    fun wallpaperMenuAtATouch() = captureBeside("menu_wallpaper_touch", interact = { touchLongPress("Home options", 0.3f, 0.6f) }) {
        HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions())
    }

    // The app's menu in the long press's frame (point 29; PopupContainerWithArrow.showForIcon counts the deep shortcut rows and builds the others
    // at once): it opens with Activities, App info, Hide and Uninstall while the shortcuts are still asked, and the shortcuts fill their rows
    // after (PopupPopulator.createUpdateRunnable), none is added to the others. Drawn in MainActivity's frame (showApp), through HomeContent.
    @Test
    fun appMenuOpensFilled() {
        val shortcutsAnswer = CompletableDeferred<List<ShortcutInfo>>()
        val actions = HomeActions(shortcuts = { shortcutsAnswer.await() }, setupItemInfo = { AppActions.UNINSTALL })
        RuntimeEnvironment.setQualifiers(devices.first().second)
        setTheme(darkMode = false)
        showApp(Host.MAIN, pictures++) {
            HomeContent(Fixtures.full.copy(recents = emptyList()), ThemeMode.SYSTEM, actions, initial = Panel.RIGHT, marks = Fixtures.fourShortcuts)
        }
        val rows = listOf("Scientific", "History", "Activities", "App info", "Hide", "Uninstall")
        fun shown() = rows.filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        longPress(hasContentDescription("Calculator"), "Shortcut Menu")
        compose.waitForIdle()
        org.junit.Assert.assertEquals(listOf("Activities", "App info", "Hide", "Uninstall"), shown())
        shortcutsAnswer.complete(listOf(shortcut("scientific", "Scientific"), shortcut("history", "History")))
        compose.waitForIdle()
        org.junit.Assert.assertEquals(rows, shown())
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
        org.junit.Assert.assertEquals(rows, shown())
    }

    // ---- The moves (point 16's motions on the theme's motion scheme), as a phone shows them under way: frames on a held clock, each the whole
    // screen with its windows, phone by day, in the window's own frame (showApp).

    // The Compose test clock's frame: recordVideo's frame step (RoboVideoOptions.frameStepMillis, 1000 / fps) at the clock's own 16 ms.
    private val frameStepMillis = 16L

    /**
     * Holds the clock while [block] runs, then gives it back as it was: recordVideo of
     * https://raw.githubusercontent.com/takahirom/roborazzi/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/RoboVideoRecording.kt#recordVideo
     * Difference: [block] takes its own frames, still pictures compared pixel for pixel (captureScreenRoboImage) at the times it chooses, where
     * recordVideo captures one each frame step into an animated image, which Roborazzi records but never compares.
     * not ported: canvases, captureFrame and rootComponentForFrame (the block captures its frames itself), RoboVideoRecorderScope (the block is
     * a plain function, its delay is [delay] below), recordUntilSettled (each frame is at a set time), the best-effort save of the frames
     * before a failure and saveAnimatedImage (no animated image is written), the canvases' release (none are kept)
     */
    private fun recordVideo(block: () -> Unit) {
        val mainClock = compose.mainClock
        val wasAutoAdvance = mainClock.autoAdvance
        val result = runCatching {
            compose.waitForIdle()
            mainClock.autoAdvance = false
            try {
                block()
            } finally {
                mainClock.autoAdvance = wasAutoAdvance
                compose.waitForIdle()
            }
        }
        val failure = result.exceptionOrNull()
        if (failure != null) throw failure
    }

    /**
     * RoboVideoRecorderScope.delay without its captureFrame: the Compose clock and the main looper stepped together, a frame at a time
     * (idleMainLooperFor's ShadowLooper.shadowMainLooper().idleFor, Robolectric being on the class path here).
     * https://raw.githubusercontent.com/takahirom/roborazzi/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/RoboVideoRecording.kt#delay
     */
    private fun delay(durationMillis: Long) {
        var remainingMillis = durationMillis
        while (remainingMillis > 0) {
            val stepMillis = minOf(frameStepMillis, remainingMillis)
            compose.mainClock.advanceTimeBy(stepMillis)
            ShadowLooper.shadowMainLooper().idleFor(stepMillis, TimeUnit.MILLISECONDS)
            compose.waitForIdle()
            remainingMillis -= stepMillis
        }
    }

    // The frames of a move just started, at [times] ms after its start, each the whole screen saved as [screenshotName] with its time.
    @OptIn(ExperimentalRoborazziApi::class)
    private fun frames(screenshotName: String, times: List<Long>) {
        val deviceName = devices.first().first
        var elapsed = 0L
        times.forEach { t ->
            delay(t - elapsed)
            elapsed = t
            captureScreenRoboImage("src/test/screenshots/${screenshotName}_${t}ms_${deviceName}_light.png", roborazziOptions = roborazziOptions)
        }
    }

    // A node whose long press is [label] (an app cell's "Shortcut Menu", a recent's "Options").
    private fun longPressOf(label: String) = SemanticsMatcher("long press $label") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label }

    // The activity's own root, the widest one: each edge tab is a window and a root of its own. Found by its id as Frontr's shown finds a node
    // (https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/screenshot/ListingScreenshotTest.kt#shown).
    // not ported from shown: onScreen (a root lies whole on the screen; the widest is the activity's)
    private fun homeRoot(): SemanticsNodeInteraction {
        val node = compose.onAllNodes(isRoot()).fetchSemanticsNodes().maxBy { it.size.width }
        return compose.onNode(SemanticsMatcher("node ${node.id}") { it.id == node.id }, useUnmergedTree = true)
    }

    // The panels opening: each kind held by the finger at a quarter, half and three quarters of its travel, the scrim, the header and the panel's
    // content on that progress (ShadeInterpolation), as a swipe shows them under way. The finger goes down on the wallpaper, passes the touch slop
    // the way the panel comes in, comes back past its start (AnchoredDraggableState keeps the offset within its anchors, so it rests at closed)
    // and from there moves the panel one for one: a first step of [probePx] shows the panel and its first [cell], whose place against the same
    // cell in the open panel gives the travel; the finger then goes on to the fraction and stays (Compose's touch injection,
    // https://developer.android.com/develop/ui/compose/testing/interactions, a gesture across performTouchInput calls).
    private val openings = listOf(25, 50, 75)
    private val probePx = 8f

    @OptIn(ExperimentalRoborazziApi::class)
    private fun panelOpening(screenshotName: String, edge: Panel, layout: PanelLayout, state: LauncherState, cell: SemanticsMatcher) {
        val deviceName = devices.first().first
        RuntimeEnvironment.setQualifiers(devices.first().second)
        setTheme(darkMode = false)
        // The way the finger moves to open it: up for the bottom panel, left for the right one.
        val way = if (edge == Panel.BOTTOM) Offset(0f, -1f) else Offset(-1f, 0f)
        fun place(): Float {
            val at = compose.onAllNodes(cell).onFirst().fetchSemanticsNode().positionInRoot
            return if (edge == Panel.BOTTOM) at.y else at.x
        }
        recordVideo {
            showApp(Host.MAIN, pictures++) { HomeContent(state, ThemeMode.SYSTEM, HomeActions(), initial = edge, layout = layout) }
            delay(1_000)
            val open = place()
            openings.forEach { percent ->
                showApp(Host.MAIN, pictures++) { HomeContent(state, ThemeMode.SYSTEM, HomeActions(), layout = layout) }
                delay(1_000)
                val slop = ViewConfiguration.get(compose.activity).scaledTouchSlop.toFloat()
                homeRoot().performTouchInput {
                    down(if (edge == Panel.BOTTOM) Offset(centerX, height * 0.8f) else Offset(width * 0.85f, centerY))
                    moveBy(way * (slop * 2))
                    moveBy(way * (-slop * 4))
                    moveBy(way * probePx)
                }
                delay(frameStepMillis)
                val travel = place() - open + probePx
                homeRoot().performTouchInput { moveBy(way * (travel * percent / 100f - probePx)) }
                delay(500)
                org.junit.Assert.assertEquals(open + travel * (100 - percent) / 100f, place(), 1f)
                captureScreenRoboImage("src/test/screenshots/${screenshotName}_${percent}_${deviceName}_light.png", roborazziOptions = roborazziOptions)
                homeRoot().performTouchInput { cancel() }
            }
        }
    }

    // Apps on the right edge, its swipe left (the default layout).
    @Test
    fun appsPanelOpening() = panelOpening("apps_panel_open", Panel.RIGHT, PanelLayout(), Fixtures.full, longPressOf("Shortcut Menu"))

    // Apps on the swipe up, screen wide.
    @Test
    fun appsPanelBottomOpening() =
        panelOpening("apps_panel_bottom_open", Panel.BOTTOM, PanelLayout(bottom = PanelKind.APPS), Fixtures.withProfiles, longPressOf("Shortcut Menu"))

    // Recents on the swipe up (the default layout).
    @Test
    fun recentsPanelOpening() = panelOpening("recents_panel_open", Panel.BOTTOM, PanelLayout(), Fixtures.full, longPressOf("Options"))

    // The long press menu opening beside its cell (point 13's placement; point 16's lift and groups on the theme's springs): Camera's, column 1 of
    // the Apps panel, the rows of appMenu's, at [menuTimes] ms after the long press: the groups show from 48 ms and rest by 176 ms, so a
    // quarter, half and three quarters of their growth.
    private val menuTimes = listOf(64L, 96L, 128L)

    @Test
    fun appMenuOpening() {
        RuntimeEnvironment.setQualifiers(devices.first().second)
        setTheme(darkMode = false)
        val shortcuts = listOf(
            shortcut("scientific", "Scientific"),
            shortcut("history", "History"),
            shortcut("converter", "Converter"),
            shortcut("currencies", "Convert currencies at today's exchange rates")
        )
        val actions = HomeActions(shortcuts = { shortcuts }, setupItemInfo = { AppActions.UNINSTALL })
        recordVideo {
            showApp(Host.MAIN, pictures++) {
                HomeContent(Fixtures.full.copy(recents = emptyList()), ThemeMode.SYSTEM, actions, initial = Panel.RIGHT, marks = Fixtures.fourShortcuts)
            }
            delay(1_000)
            longPress(hasContentDescription("Camera"), "Shortcut Menu")
            frames("menu_app_beside_open", menuTimes)
        }
    }

    // A Settings section folding while another unfolds (point 16: the height on the theme's defaultSpatialSpec, the fade on its
    // defaultEffectsSpec): Appearance open, Layout tapped, at [foldTimes] ms after the tap. SettingsActivity's frame. The fold starts at 64 ms and
    // rests by 256 ms, so a quarter, half and three quarters of it.
    private val foldTimes = listOf(96L, 144L, 192L)

    @Test
    fun settingsFolding() {
        RuntimeEnvironment.setQualifiers(devices.first().second)
        setTheme(darkMode = false)
        showApp(Host.SETTINGS, pictures++) { SettingsWindow { SettingsApp() } }
        compose.waitForIdle()
        // Its own click action, as the reveal's Start: an injected tap left its press ripple fading in the frames, a pixel apart from run to run.
        act("Appearance")
        compose.waitForIdle()
        recordVideo {
            act("Layout")
            frames("settings_fold", foldTimes)
        }
    }

    // Point 43: Hidden apps opening as the platform opens an activity, from
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_open_enter.xml
    // at 50 ms (the new page's alpha still 0, its start offset), 133 ms (the alpha done, the slide under way) and 450 ms (at rest), the clock held
    // as settingsFolding holds it.
    private val pageTimes = listOf(50L, 133L, 450L)

    @Test
    fun settingsPageOpening() {
        RuntimeEnvironment.setQualifiers(devices.first().second)
        setTheme(darkMode = false)
        showApp(Host.SETTINGS, pictures++) { SettingsWindow { SettingsApp() } }
        compose.waitForIdle()
        act("Layout")
        compose.waitForIdle()
        recordVideo {
            act("Hidden apps")
            frames("settings_page_open", pageTimes)
        }
    }

    // ---- The guide: the real screen, its tiles read from the system as the app reads them.

    private fun guideState(allowed: Boolean) {
        val context = compose.activity.application
        shadowOf(context.getSystemService(RoleManager::class.java)).apply {
            addAvailableRole(RoleManager.ROLE_HOME)
            // A fresh test holds no role, and the shadow refuses to remove one it does not hold.
            if (allowed) addHeldRole(RoleManager.ROLE_HOME)
        }
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        )
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(NotificationDots.component(context), allowed)
    }

    @Test
    fun guideFirstRun() {
        guideState(allowed = false)
        captureMultiDevice("guide_first_run", held = true) { GuideScreen(onFinish = {}) }
    }

    // The guide at 200 % scrolled mid way (point 48): its top and bottom fade under the bars. The 200 % font as captureMultiDevice sets it, from
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    @Test
    fun guideScrolledAtTwiceTheFont() {
        guideState(allowed = false)
        val (_, qualifiers, fontScale) = edges.first()
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(fontScale)
            captureForDevice(
                qualifiers, "src/test/screenshots/guide_scrolled_edge_font200.png", false, false, true, false, Host.MAIN,
                { compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 300f) } }
            ) { GuideScreen(onFinish = {}) }
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    @Test
    fun guideAllAllowed() {
        guideState(allowed = true)
        captureMultiDevice("guide_all_allowed", held = true) { GuideScreen(onFinish = {}) }
    }

    // The guide's content with fixed tiles: nothing done, the home app chosen, everything done and reopened from Settings (Done), the last a page
    // of SettingsActivity (SettingsApp's guide route, in SettingsWindow).
    @Test
    fun guideStart() = captureMultiDevice("guide_start", held = true) {
        GuideContent(guideTiles(home = false, usage = false, dots = DotsSummary.OFF), reopened = false)
    }

    @Test
    fun guideHome() = captureMultiDevice("guide_home", held = true) {
        GuideContent(guideTiles(home = true, usage = false, dots = DotsSummary.OFF), reopened = false)
    }

    @Test
    fun guideDone() = captureMultiDevice("guide_done", held = true, host = Host.SETTINGS) {
        SettingsWindow { GuideContent(guideTiles(home = true, usage = true, dots = DotsSummary.ON), reopened = true) }
    }

    // ---- The reveal: after Start, Home opens from the button outward with SystemUI's sparkle ripple (the kit's StartReveal.kt as it is).
    // A filmstrip: the test clock stopped, advanced to each instant, each frame captured with captureToImage, the frames side by side with their
    // time: 0, 150, 350, 600, 900, 1250, 1750 ms, phone size, start_reveal_light.png and start_reveal_dark.png, and one frame at 600 ms,
    // start_reveal_detail_light.png. Home (the wallpaper) lies under the real guide; Start's click runs, and its centre is the origin, as
    // LauncherApp hands it to StartRevealState.
    // Ported from StartRevealDraftScreenshotTest of
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/StartRevealDraftScreenshotTest.kt#StartRevealDraftScreenshotTest
    // not ported: startKoinOnce and stopKoinAgain (this class starts Koin around every test already)
    // not ported: tile (the draft's fixed tiles; here the app's guideTiles)
    // not ported: Feed (Frontr's Home; here Launcher's HomeContent over the wallpaper)
    // not ported: Guide (the draft's copy of WelcomeContent; here the real GuideContent, its Start tapped)
    // not ported: options (this class's roborazziOptions: pixel for pixel, half size)

    private val times = listOf(0, 150, 350, 600, 900, 1250, 1750)

    // One test per mode (a second setContent in the same test kept the first row's state).
    @Test
    fun filmstripLight() = filmstrip(false)

    @Test
    fun filmstripDark() = filmstrip(true)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun filmstrip(night: Boolean) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val frames = row(night)
        sheet(night, frames)
        if (!night) {
            frames[times.indexOf(600)].captureRoboImage(
                "src/test/screenshots/start_reveal_detail_light.png",
                roborazziOptions = roborazziOptions
            )
        }
    }

    // One row: the guide over Home, Start tapped, a frame at each instant on the stopped clock. In MainActivity's frame (showApp), night
    // written to the settings for the dark row.
    private fun row(night: Boolean): List<Bitmap> {
        compose.mainClock.autoAdvance = false
        setTheme(darkMode = night)
        showApp(Host.MAIN, pictures++) {
            Box(
                Modifier
                    .testTag("stage")
                    .fillMaxSize()
                    .clipToBounds()
            ) { Reveal() }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        // Start's own click action, as TalkBack runs it: the same onClick as a tap, without the injected touch whose press ripple moved a
        // pixel of the 150 ms frame from one run to the next.
        compose.onNodeWithContentDescription("Start").performSemanticsAction(SemanticsActions.OnClick)
        val frames = mutableListOf<Bitmap>()
        var elapsed = 0
        times.forEach { t ->
            compose.mainClock.advanceTimeBy((t - elapsed).toLong())
            elapsed = t
            frames += compose.onNodeWithTag("stage").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        }
        compose.mainClock.autoAdvance = true
        return frames
    }

    // The frames joined, the ms under each: the reveal's [times] and name by default, Recents' removal's too.
    @OptIn(ExperimentalRoborazziApi::class)
    private fun sheet(night: Boolean, frames: List<Bitmap>, times: List<Int> = this.times, name: String = "start_reveal") {
        val scale = 0.6f
        val w = (frames[0].width * scale).toInt()
        val h = (frames[0].height * scale).toInt()
        val ms = 40
        val gap = 12
        val sheet = Bitmap.createBitmap((w + gap) * times.size + gap, h + ms + gap, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(if (night) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (night) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(); textSize = 26f }
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, frame ->
            val left = gap + i * (w + gap)
            canvas.drawBitmap(frame, null, AndroidRect(left, gap, left + w, gap + h), smooth)
            canvas.drawText("${times[i]} ms", left + 4f, gap + h + 28f, text)
        }
        sheet.captureRoboImage(
            "src/test/screenshots/${name}_${if (night) "dark" else "light"}.png",
            roborazziOptions = roborazziOptions
        )
    }

    // Home under, the guide over it with the ripple's hole, the ripple over both while it runs: LauncherApp's Home route. What the app does
    // at Start's tap: the origin is the button's centre, then the ripple plays on the clock.
    @Composable
    private fun Reveal() {
        val reveal = remember { StartRevealState() }
        var revealing by remember { mutableStateOf(false) }
        LaunchedEffect(revealing) {
            if (revealing) reveal.startRipple {}
        }
        Box(Modifier.fillMaxSize()) {
            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions())
            Box(Modifier.fillMaxSize().startRevealHole(reveal)) {
                GuideContent(guideTiles(home = true, usage = true, dots = DotsSummary.OFF), reopened = false, onStart = { origin ->
                    reveal.origin = origin
                    reveal.currentPlayTime = 0f
                    revealing = true
                })
            }
            // As in the app, only while it runs: the overlay takes every touch of the window.
            if (revealing) StartRevealOverlay(reveal)
        }
    }
}
