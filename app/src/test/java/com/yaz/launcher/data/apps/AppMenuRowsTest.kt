package com.yaz.launcher.data.apps

// The rows of an app's menu that call the system (requests.md point 31): "Update in Store" starts the installer's sender and falls back to Store's
// root (SystemApiWrapper.getAppMarketActivityIntent), the private space's Uninstall row (SystemShortcut.UNINSTALL_APP). Robolectric for the
// android types (https://robolectric.org/); an IntentSender is a PendingIntent's.
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.feature.home.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class AppMenuRowsTest {

    private fun sender(): IntentSender {
        val context = RuntimeEnvironment.getApplication()
        return PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW), PendingIntent.FLAG_IMMUTABLE).intentSender
    }

    @Test
    fun updateInStoreStartsTheInstallersSender() {
        val started = mutableListOf<IntentSender>()
        var root = 0
        val sender = sender()
        assertTrue(AppActions.openAppMarket(sender, { started += it; true }) { root++; true })
        assertEquals(listOf(sender), started)
        assertEquals(0, root)
    }

    @Test
    fun withoutASenderStoresRootOpens() {
        var root = 0
        assertTrue(AppActions.openAppMarket(null, { error("no sender to start") }) { root++; true })
        assertEquals(1, root)
    }

    @Test
    fun aSenderThatFailsFallsBackToStoresRoot() {
        var root = 0
        assertTrue(AppActions.openAppMarket(sender(), { false }) { root++; true })
        assertEquals(1, root)
    }

    @Test
    fun nothingOpeningIsAnswered() {
        assertFalse(AppActions.openAppMarket(null, { true }) { false })
    }

    // SystemShortcut.UNINSTALL_APP: "If app is not Private Space app", no row.
    @Test
    fun aRegularAppHasNoPrivateUninstallRow() {
        assertNull(AppActions.UNINSTALL_APP(RuntimeEnvironment.getApplication(), Fixtures.apps[0]))
    }

    // A private app with no uninstall target (a system app resolves to none): "don't show uninstall shortcut".
    @Test
    fun aPrivateAppWithoutATargetHasNoRow() {
        val private = Fixtures.apps[0].copy(profile = ProfileKind.PRIVATE)
        assertNull(AppActions.UNINSTALL_APP(RuntimeEnvironment.getApplication(), private))
    }
}
