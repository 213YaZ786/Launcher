package com.yaz.launcher.feature.settings

// Settings' new tiles turned one way, then the other, on the real Settings page, and their effect read where the user meets it (requests.md
// point 3; "every setting tested both ways"), as our Notes app's SettingsBothWaysTest reads its frame: each change goes through the page or the
// app's SettingsStore, and AppSurface, the frame every window of the app draws in, is drawn from it. Tiles found by their text and tapped as
// Frontr's SettingsScreenshotTest opens a section
// (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt), a tile's value read as
// its state for TalkBack (Compose's testing finders, https://developer.android.com/develop/ui/compose/testing#finders). Koin started with the
// app's module as in Koin's Android test documentation (https://insert-koin.io/docs/reference/koin-test/testing); Store installed as Frontr's
// OurReadersCheckTest installs it (SignedPackages, SigningPackageManager).
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.TextUnit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.BuildConfig
import com.yaz.launcher.core.update.SignedPackages
import com.yaz.launcher.core.update.SigningPackageManager
import com.yaz.launcher.core.update.StoreLink
import com.yaz.launcher.data.settings.Settings
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.theme.AppSurface
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The tablet: the open section's tiles sit beside the list, all in view, so a tap lands on its tile (as glassSwitchBothWays).
@Config(application = Application::class, sdk = [36], qualifiers = "w1280dp-h800dp-320dpi", shadows = [SigningPackageManager::class])
class SettingsBothWaysTest {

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

    private val store: SettingsStore get() = GlobalContext.get().get()

    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun shows(text: String): Boolean = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    // A tile's value is its state for TalkBack (the kit's TileFace): the tile named [name] says [state].
    private fun says(name: String, state: String): Boolean =
        compose.onAllNodes(hasText(name) and hasStateDescription(state)).fetchSemanticsNodes().isNotEmpty()

    // The real page, with the section [open] chosen.
    private fun settingsPage(open: String) {
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { SettingsScreen(onGuide = {}, onHidden = {}) }
        }
        compose.waitForIdle()
        tap(open)
    }

    private class Seen(var background: Color = Color.Unspecified, var body: TextUnit = TextUnit.Unspecified)

    // The app's frame as every window draws in it, and what it hands the screens: the scheme's ground and the body text's size.
    private fun surface(): Seen {
        val seen = Seen()
        compose.activity.setContent {
            compose.activity.AppSurface {
                val background = MaterialTheme.colorScheme.background
                val body = MaterialTheme.typography.bodyLarge.fontSize
                SideEffect {
                    seen.background = background
                    seen.body = body
                }
            }
        }
        compose.waitForIdle()
        return seen
    }

    private fun change(transform: (Settings) -> Settings) {
        store.update(transform)
        compose.waitForIdle()
    }

    // Pure black toggles both ways from its tile; it is no tile while Light is chosen, and comes back with Dark or the system's theme.
    @Test
    fun pureBlackTileBothWaysAndAbsentUnderLight() {
        settingsPage("Appearance")
        assertFalse(store.current.pureBlack)
        tap("Pure black")
        assertTrue(store.current.pureBlack)
        tap("Pure black")
        assertFalse(store.current.pureBlack)
        change { it.copy(themeMode = ThemeMode.LIGHT) }
        assertFalse(shows("Pure black"))
        change { it.copy(themeMode = ThemeMode.DARK) }
        assertTrue(shows("Pure black"))
        change { it.copy(themeMode = ThemeMode.SYSTEM) }
        assertTrue(shows("Pure black"))
    }

    // At night the ground turns black, and back; under Light it changes nothing.
    @Test
    fun pureBlackReachesTheTheme() {
        val seen = surface()
        change { it.copy(themeMode = ThemeMode.DARK, pureBlack = true) }
        assertEquals(Color.Black, seen.background)
        change { it.copy(pureBlack = false) }
        assertNotEquals(Color.Black, seen.background)
        change { it.copy(themeMode = ThemeMode.LIGHT, pureBlack = true) }
        assertNotEquals(Color.Black, seen.background)
    }

    // Text size opens its three steps; the one chosen is stored, shown as the tile's value and applied to every text style, and back.
    @Test
    fun textSizeChosenAndApplied() {
        settingsPage("Appearance")
        assertTrue(says("Text size", "Default"))
        tap("Text size")
        tap("Largest")
        assertEquals(1.3f, store.current.textScale)
        assertTrue(says("Text size", "Largest"))
        tap("Text size")
        tap("Default")
        assertEquals(1f, store.current.textScale)
        assertTrue(says("Text size", "Default"))
    }

    // The step reaches the typography through AppSurface; a stored step that is no longer offered (0.9) reads as 1.
    @Test
    fun textSizeReachesTheTheme() {
        val seen = surface()
        val body = seen.body.value
        change { it.copy(textScale = 1.3f) }
        assertEquals(body * 1.3f, seen.body.value, 0.01f)
        change { it.copy(textScale = 1.15f) }
        assertEquals(body * 1.15f, seen.body.value, 0.01f)
        change { it.copy(textScale = 0.9f) }
        assertEquals(body, seen.body.value, 0.01f)
        change { it.copy(textScale = 1f) }
        assertEquals(body, seen.body.value, 0.01f)
    }

    // Without Store the app always updates itself: the tile is on, says so, and a tap changes nothing.
    @Test
    fun updateByItselfLockedWithoutStore() {
        val context = compose.activity
        assertFalse(StoreLink.present(context))
        settingsPage("About")
        assertTrue(says("Update by itself", "Store is not installed"))
        assertTrue(StoreLink.selfUpdates(context))
        tap("Update by itself")
        assertTrue(StoreLink.selfUpdates(context))
        assertTrue(says("Update by itself", "Store is not installed"))
    }

    // With Store, it starts off (Store updates the app) and toggles both ways. Store's debug package, signed as the app, counts in a debug
    // build only (StoreLink.storePackage), the build the suite's tests run.
    @Test
    fun updateByItselfBothWaysWithStore() {
        assumeTrue(BuildConfig.DEBUG)
        val context = compose.activity
        SignedPackages.signThisApp(context, SignedPackages.OURS)
        SignedPackages.install("com.yaz.store.debug", SignedPackages.OURS)
        SignedPackages.grantDoor("com.yaz.store.debug")
        assertTrue(StoreLink.present(context))
        settingsPage("About")
        assertFalse(StoreLink.selfUpdates(context))
        assertTrue(says("Update by itself", "Off"))
        tap("Update by itself")
        assertTrue(StoreLink.selfUpdates(context))
        assertTrue(says("Update by itself", "On"))
        tap("Update by itself")
        assertFalse(StoreLink.selfUpdates(context))
        assertTrue(says("Update by itself", "Off"))
    }

    // Rotation (the model's pref_allowRotation,
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_allowRotation),
    // on a phone (its default off): the tile switches the setting on and off, shown as the tile's state.
    @Test
    fun rotationTileBothWaysWhereTheDefaultIsOff() {
        compose.activity.setContent {
            val settings by store.settings.collectAsState()
            AppTheme(darkTheme = false, dynamicColor = false) {
                SettingsContent(
                    settings = settings, rotationDefault = false,
                    onRotation = { on -> store.update { it.copy(allowRotation = on) } }
                )
            }
        }
        compose.waitForIdle()
        tap("Layout")
        assertEquals(null, store.current.allowRotation)
        assertTrue(says("Rotation", "Off"))
        tap("Rotation")
        assertEquals(true, store.current.allowRotation)
        assertTrue(says("Rotation", "On"))
        tap("Rotation")
        assertEquals(false, store.current.allowRotation)
        assertTrue(says("Rotation", "Off"))
    }

    // Where the default is on (a tablet), the tile is not shown: the display decides, the screen here is the tablet's.
    @Test
    fun rotationTileAbsentOnATablet() {
        settingsPage("Layout")
        assertFalse(shows("Rotation"))
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { SettingsContent(settings = Settings(), rotationDefault = true) }
        }
        compose.waitForIdle()
        tap("Layout")
        assertFalse(shows("Rotation"))
        assertTrue(shows("Hidden apps"))
    }

    // Hidden apps' value is their count: None, 1 app, N apps.
    @Test
    fun hiddenAppsCount() {
        val count = mutableIntStateOf(0)
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { SettingsContent(settings = Settings(), hiddenCount = count.intValue) }
        }
        compose.waitForIdle()
        tap("Layout")
        assertTrue(says("Hidden apps", "None"))
        count.intValue = 1
        compose.waitForIdle()
        assertTrue(says("Hidden apps", "1 app"))
        count.intValue = 12
        compose.waitForIdle()
        assertTrue(says("Hidden apps", "12 apps"))
    }
}
