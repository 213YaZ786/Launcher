package com.yaz.launcher.feature.home

// The panels' top is fixed while a panel is open, as Trebuchet's AllAppsTransitionController keeps its shift range
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setShiftRange):
// the Apps panel is open, a missed call arrives, the header gains its row of capsules, and the panel's apps stay where they were. Compose's testing
// API (https://developer.android.com/develop/ui/compose/testing: createAndroidComposeRule, onNodeWithText, getUnclippedBoundsInRoot), the
// setup of HideInPanelTest; the default phone app through Robolectric's ShadowTelecomManager, the count through NotificationDots as the
// listener feeds it.
import android.app.Application
import android.os.Process
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.notify.NotificationKeyData
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class HeaderShiftTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dialer = "com.yaz.dialer"

    // NotificationDots is the process's own: its counts are emptied after the test, as the listener's full refresh empties them.
    @After
    fun noCountsLeft() = NotificationDots.onNotificationFullRefresh(emptyList())

    @Test
    fun theOpenPanelKeepsItsTopWhenTheHeaderGainsARow() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(TelecomManager::class.java)).setDefaultDialerPackage(dialer)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val before = compose.onNodeWithText("Calculator").getUnclippedBoundsInRoot().top

        // A missed call while the panel is open: the header shows its capsule.
        NotificationDots.onNotificationPosted(DotKey(dialer, Process.myUserHandle()), NotificationKeyData("missed", 2))
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Missed calls: 2").assertExists()

        assertEquals(before, compose.onNodeWithText("Calculator").getUnclippedBoundsInRoot().top)
    }
}
