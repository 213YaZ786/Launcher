package com.yaz.launcher.feature.settings

// The Notification dots tile's three states and taps, the App names tile and the Left-handed tiles, in Settings and in the guide (requests.md points
// 39, 40 and 44), on the real Settings page of the tablet as SettingsBothWaysTest draws it, the system's values set as Robolectric's ShadowSettings
// keeps them (Settings.Secure "notification_badging" and "enabled_notification_listeners", the two NotificationDotsPreference.onSettingsChanged reads),
// each tap read as the intent the activity started (Shadows.shadowOf(activity).nextStartedActivity).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/settings/NotificationDotsPreference.java#onSettingsChanged
// https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.core.update.SigningPackageManager
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.setup.GuideContent
import com.yaz.launcher.feature.setup.rememberSetupTiles
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
@Config(application = Application::class, sdk = [36], qualifiers = "w1280dp-h800dp-320dpi", shadows = [SigningPackageManager::class])
class SettingsDotsTest {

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

    private val resolver get() = compose.activity.contentResolver

    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun says(name: String, state: String): Boolean =
        compose.onAllNodes(hasText(name) and hasStateDescription(state)).fetchSemanticsNodes().isNotEmpty()

    // The system's two values the model reads: dots on (1) or off (0), and the enabled listeners holding ours or not.
    private fun system(badging: Int, listener: Boolean) {
        AndroidSettings.Secure.putInt(resolver, "notification_badging", badging)
        AndroidSettings.Secure.putString(
            resolver, "enabled_notification_listeners", if (listener) NotificationDots.component(compose.activity).flattenToString() else ""
        )
    }

    // A guide tile is described by its title and its state starts its state description ("Off, Not done", the kit's SetupTile). Compose's finders and
    // custom matchers: https://developer.android.com/develop/ui/compose/testing#finders and https://developer.android.com/develop/ui/compose/testing/semantics
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt
    private fun guideSays(title: String, state: String): Boolean = compose.onAllNodes(
        hasContentDescription(title) and SemanticsMatcher("state starts with $state") {
            it.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith(state) == true
        }
    ).fetchSemanticsNodes().isNotEmpty()

    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt
    private fun guideTap(title: String) {
        compose.onAllNodes(hasContentDescription(title)).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun settingsPage(open: String) {
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { SettingsScreen(onGuide = {}, onHidden = {}) }
        }
        compose.waitForIdle()
        tap(open)
    }

    private fun started(): Intent? = shadowOf(compose.activity).nextStartedActivity

    // Settings' tile: On with access and dots on, Off with the system's switch off (whatever the access), "Notification access needed" without access.
    // One state per test, the page drawn once (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt).
    private fun tileSays(badging: Int, listener: Boolean, state: String) {
        system(badging, listener)
        settingsPage("Appearance")
        assertTrue(says("Notification dots", state))
    }

    @Test
    fun tileSaysOn() = tileSays(badging = 1, listener = true, state = "On")

    @Test
    fun tileSaysOffWithAccess() = tileSays(badging = 0, listener = true, state = "Off")

    @Test
    fun tileSaysOffWithoutAccess() = tileSays(badging = 0, listener = false, state = "Off")

    @Test
    fun tileSaysAccessNeeded() = tileSays(badging = 1, listener = false, state = "Notification access needed")

    // The tap: Android's notification settings with the highlight of notification_badging on and off, the listener's page with access missing.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt
    private fun tileOpensNotificationSettings(badging: Int) {
        system(badging = badging, listener = true)
        settingsPage("Appearance")
        tap("Notification dots")
        val intent = started()
        assertNotNull(intent)
        assertEquals("android.settings.NOTIFICATION_SETTINGS", intent!!.action)
        val extras = intent.getBundleExtra(":settings:show_fragment_args") as Bundle
        assertEquals("notification_badging", extras.getString(":settings:fragment_args_key"))
    }

    @Test
    fun tileTapWhenOnOpensNotificationSettings() = tileOpensNotificationSettings(1)

    @Test
    fun tileTapWhenOffOpensNotificationSettings() = tileOpensNotificationSettings(0)

    @Test
    fun tileTapWithoutAccessOpensTheListenersPage() {
        system(badging = 1, listener = false)
        settingsPage("Appearance")
        tap("Notification dots")
        val intent = started()
        assertNotNull(intent)
        assertEquals(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, intent!!.action)
        assertEquals(
            NotificationDots.component(compose.activity).flattenToString(),
            intent.getStringExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME)
        )
    }

    // The guide's tile reads the same three states and taps the same pages.
    @Test
    fun guideTileSaysOffAndOpensNotificationSettings() {
        system(badging = 0, listener = true)
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { GuideContent(rememberSetupTiles(), reopened = true) }
        }
        compose.waitForIdle()
        assertTrue(guideSays("Show notification dots", "Off"))
        guideTap("Show notification dots")
        assertEquals("android.settings.NOTIFICATION_SETTINGS", started()!!.action)
    }

    // The same tile with the access missing, drawn alone.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt
    @Test
    fun guideTileSaysAccessNeededAndOpensTheListenersPage() {
        system(badging = 1, listener = false)
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { GuideContent(rememberSetupTiles(), reopened = true) }
        }
        compose.waitForIdle()
        assertTrue(guideSays("Show notification dots", "Notification access needed"))
        guideTap("Show notification dots")
        assertEquals(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, started()!!.action)
    }

    // App names: on by default, the tile switches the store's setting off and on.
    @Test
    fun appNamesTileBothWays() {
        settingsPage("Appearance")
        assertTrue(store.current.drawerShowLabels)
        assertTrue(says("App names", "On"))
        tap("App names")
        assertFalse(store.current.drawerShowLabels)
        assertTrue(says("App names", "Off"))
        tap("App names")
        assertTrue(store.current.drawerShowLabels)
    }

    // Left-handed: off by default, the Layout tile switches it both ways, and the guide's tile too.
    @Test
    fun leftHandedTileBothWays() {
        settingsPage("Layout")
        assertFalse(store.current.leftHanded)
        assertTrue(says("Left-handed", "Off"))
        tap("Left-handed")
        assertTrue(store.current.leftHanded)
        assertTrue(says("Left-handed", "On"))
        tap("Left-handed")
        assertFalse(store.current.leftHanded)
    }

    @Test
    fun leftHandedGuideTileBothWays() {
        compose.activity.setContent {
            AppTheme(darkTheme = false, dynamicColor = false) { GuideContent(rememberSetupTiles(), reopened = true) }
        }
        compose.waitForIdle()
        assertTrue(guideSays("Left-handed", "Off"))
        guideTap("Left-handed")
        assertTrue(store.current.leftHanded)
        assertTrue(guideSays("Left-handed", "On"))
        guideTap("Left-handed")
        assertFalse(store.current.leftHanded)
    }
}
