package com.yaz.launcher.data.apps

// ModelInitializer's archive compatibility, through the repository's injectable call: Robolectric's real framework classes, the params read by
// reflection (their getters are hidden).
import android.app.Application
import android.content.pm.LauncherApps
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ArchiveCompatibilityTest {

    private fun flag(params: LauncherApps.ArchiveCompatibilityParams, getter: String) =
        params.javaClass.getMethod(getter).invoke(params) as Boolean

    // ModelInitializer.initialize: from Android 15 `setEnableUnarchivalConfirmation(false)` and `setEnableIconOverlay(!Flags.useNewIconForArchivedApps())`
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/model/ModelInitializer.kt#L93-L100)
    @Test
    fun fromAndroid15TheDialogAndTheIconOverlayAreOff() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repository = AppsRepository(RuntimeEnvironment.getApplication(), scope)
        val given = mutableListOf<LauncherApps.ArchiveCompatibilityParams>()

        repository.setArchiveCompatibility(Build.VERSION_CODES.VANILLA_ICE_CREAM) { given += it }

        assertEquals(1, given.size)
        assertEquals(false, flag(given[0], "isEnableUnarchivalConfirmation"))
        assertEquals(false, flag(given[0], "isEnableIconOverlay"))
        scope.cancel()
    }

    @Test
    fun beforeAndroid15NothingIsAsked() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repository = AppsRepository(RuntimeEnvironment.getApplication(), scope)
        var asked = false

        repository.setArchiveCompatibility(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { asked = true }

        assertTrue(!asked)
        scope.cancel()
    }
}
