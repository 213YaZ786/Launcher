package com.yaz.launcher

// Requests.md point 12: what SettingsActivity.onCreate reads from its intent, as Trebuchet's onCreate reads it
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/settings/SettingsActivity.java#onCreate):
// the args, with the root page put in them. Other apps' door, APPLICATION_PREFERENCES, always opens Settings, whatever page it names; the home's
// own explicit intent (startPreference, an app's Activities) opens its page with its package. The started intent read from Robolectric's
// ShadowApplication (getNextStartedActivity).
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class SettingsActivityTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun activitiesArgs(packageName: String) = Bundle().apply {
        putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.ACTIVITIES)
        putString(Routes.PACKAGE, packageName)
    }

    @Test
    fun theGearOfDefaultAppsOpensSettingsWhateverPageItNames() {
        val intent = Intent(Intent.ACTION_APPLICATION_PREFERENCES)
            .setPackage(app.packageName)
            .putExtra(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.HIDDEN)
            .putExtra(SettingsActivity.EXTRA_FRAGMENT_ARGS, activitiesArgs("com.example.tools"))
        val args = fragmentArgs(intent)
        assertTrue(args.isEmpty)
        assertNull(args.getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY))
    }

    @Test
    fun theHomesActivitiesOpenTheirPageWithTheirPackage() {
        SettingsActivity.startPreference(app, activitiesArgs("com.example.tools"))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, started.component?.className)
        assertNull(started.action)
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertEquals(flags, started.flags and flags)
        val args = fragmentArgs(started)
        assertEquals(Routes.ACTIVITIES, args.getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY))
        assertEquals("com.example.tools", args.getString(Routes.PACKAGE))
    }

    @Test
    fun aRootOfTheAppsOwnIntentIsPutInTheArgs() {
        val intent = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.HIDDEN)
        assertEquals(Routes.HIDDEN, fragmentArgs(intent).getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY))
    }

    @Test
    fun noRootOpensSettings() {
        assertNull(fragmentArgs(Intent(app, SettingsActivity::class.java)).getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY))
    }
}
