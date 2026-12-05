package com.yaz.launcher.data.apps

// The mode allowBGLaunch gives a launch's options, per Android version: Trebuchet's MODE_BACKGROUND_ACTIVITY_START_ALLOWED below Android 16
// (Utilities.allowBGLaunch, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Utilities.java#allowBGLaunch),
// MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE from Android 16
// (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.1/core/java/android/app/ActivityOptions.java#L120-L167), read back through
// ActivityOptions.getPendingIntentBackgroundActivityStartMode. Robolectric runs each test on the framework of the level its @Config names
// (https://robolectric.org/configuring/). Android 14 stands for 14 and 15: one branch (Trebuchet's ATLEAST_U, below BAKLAVA).
import android.app.ActivityOptions
import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class BackgroundStartTest {

    @Suppress("DEPRECATION")
    @Test
    @Config(sdk = [34])
    fun `below Android 16 a launch may start from the background, as Trebuchet's`() {
        val options = AppActions.allowBGLaunch(ActivityOptions.makeBasic())
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED, options.pendingIntentBackgroundActivityStartMode)
    }

    @Test
    @Config(sdk = [36])
    fun `from Android 16 a launch starts only while the home is visible`() {
        val options = AppActions.allowBGLaunch(ActivityOptions.makeBasic())
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE, options.pendingIntentBackgroundActivityStartMode)
    }
}
