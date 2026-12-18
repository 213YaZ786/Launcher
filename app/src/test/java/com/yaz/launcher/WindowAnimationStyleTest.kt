package com.yaz.launcher

// Point 52: the windows' animations are the platform's. The model's LauncherTheme (and its AppTheme, HomeSettings.Theme) set no
// android:windowAnimationStyle, so the platform's default runs; @null would remove what the model keeps. Each activity's theme is read as the
// platform resolves it: the package manager's ActivityInfo.theme, applied to a Resources.Theme, the attribute resolved through it.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/values/styles.xml#LauncherTheme
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.util.TypedValue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class WindowAnimationStyleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // The style the platform gives a window of a theme: android:windowAnimationStyle resolved through it.
    private fun animationStyle(theme: Resources.Theme): Int {
        val value = TypedValue()
        assertEquals(true, theme.resolveAttribute(android.R.attr.windowAnimationStyle, value, true))
        return value.resourceId
    }

    private fun themeOf(activity: Class<*>): Resources.Theme {
        val info = context.packageManager.getActivityInfo(ComponentName(context, activity), 0)
        val resolved = context.resources.newTheme()
        resolved.applyStyle(info.themeResource, true)
        return resolved
    }

    private fun platformTheme(style: Int): Resources.Theme = context.resources.newTheme().apply { applyStyle(style, true) }

    // Theme.Launcher parents android:Theme.Material.NoActionBar and sets none: the platform's own style, not 0 (@null).
    @Test
    fun mainActivityKeepsThePlatformsWindowAnimations() {
        val style = animationStyle(themeOf(MainActivity::class.java))
        assertNotEquals("@null removes the platform's window animations", 0, style)
        assertEquals(animationStyle(platformTheme(android.R.style.Theme_Material_NoActionBar)), style)
    }

    // HomeSettings.Theme parents the system's Settings theme and sets none either.
    @Test
    fun settingsActivityKeepsThePlatformsWindowAnimations() {
        val style = animationStyle(themeOf(SettingsActivity::class.java))
        assertNotEquals("@null removes the platform's window animations", 0, style)
        assertEquals(animationStyle(platformTheme(android.R.style.Theme_DeviceDefault_Settings)), style)
    }
}
