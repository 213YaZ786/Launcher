package com.yaz.launcher.data.apps

// Requests.md point 34: the model's messages where something is refused, each read from Robolectric's ShadowToast: the home role refused
// (Launcher.onActivityResult, REQUEST_HOME_ROLE), a shortcut that cannot start (ItemClickHandler.onClickAppShortcut's disabled branch), Uninstall and
// Install apps failing (ActivityContext.startActivitySafely's activity_not_found), the wallpaper picker refused (OptionsPopupView.startWallpaperPicker).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onActivityResult
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#onClickAppShortcut
// The home role as GuideStartTest sets it (ShadowRoleManager), its consent screen started for a result and answered with ShadowActivity's
// receiveResult (https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowActivity.html).
import android.app.Activity
import android.app.Application
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class RefusedStartTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    // A context that has no activity manager of its own to start with: every start through it fails as a refused one does.
    private class Refusing(base: Context) : ContextWrapper(base) {
        override fun startActivity(intent: Intent?) = throw SecurityException("refused")
        override fun startActivity(intent: Intent?, options: android.os.Bundle?) = throw SecurityException("refused")
    }

    @Test
    fun theHomeRoleRefusedShowsTheToastWithTheAppsName() {
        AppActions.onActivityResult(context, AppActions.REQUEST_HOME_ROLE, Activity.RESULT_CANCELED)
        assertEquals("Set Launcher as default home app in Settings", ShadowToast.getTextOfLatestToast())
        assertEquals(text(R.string.set_default_home_app, text(R.string.app_name)), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theHomeRoleGrantedShowsNoToast() {
        AppActions.onActivityResult(context, AppActions.REQUEST_HOME_ROLE, Activity.RESULT_OK)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun theRoleRequestAskedByAQuietModeRefusalShowsTheToastWhenTheUserRefuses() {
        val roles = shadowOf(context.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_HOME)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        AppActions.assignDefaultHomeRole(activity)
        val started = shadowOf(activity).nextStartedActivityForResult
        assertNotNull("the consent screen is started for a result", started)
        assertNull("nothing yet", ShadowToast.getLatestToast())
        shadowOf(activity).receiveResult(started.intent, Activity.RESULT_CANCELED, Intent())
        assertEquals(text(R.string.set_default_home_app, text(R.string.app_name)), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aShortcutsOwnMessageIsShownFirst() {
        assertEquals(true, AppShortcuts.handleDisabledItemClicked(AppShortcuts.FLAG_DISABLED_BY_PUBLISHER, "Sign in first", context))
        assertEquals("Sign in first", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aShortcutDisabledForNoNamedReasonSaysTheAppIsNotAvailable() {
        // FLAG_DISABLED_NOT_AVAILABLE
        AppShortcuts.handleDisabledItemClicked(1 shl 1, null, context)
        assertEquals(text(R.string.activity_not_available), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aShortcutDisabledInSafeModeSaysSo() {
        AppShortcuts.handleDisabledItemClicked(AppShortcuts.FLAG_DISABLED_SAFEMODE or AppShortcuts.FLAG_DISABLED_BY_PUBLISHER, "", context)
        assertEquals(text(R.string.safemode_shortcut_error), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aShortcutDisabledByItsPublisherOrALockedUserSaysItIsNotAvailable() {
        AppShortcuts.handleDisabledItemClicked(AppShortcuts.FLAG_DISABLED_BY_PUBLISHER, null, context)
        assertEquals(text(R.string.shortcut_not_available), ShadowToast.getTextOfLatestToast())
        ShadowToast.reset()
        AppShortcuts.handleDisabledItemClicked(AppShortcuts.FLAG_DISABLED_LOCKED_USER, null, context)
        assertEquals(text(R.string.shortcut_not_available), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aShortcutOfALockedUserIsNotStartedAndSaysSo() {
        val shortcut = android.content.pm.ShortcutInfo.Builder(context, "id").setShortLabel("New").build()
        val users = shadowOf(context.getSystemService(android.os.UserManager::class.java))
        users.setUserState(Process.myUserHandle(), org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_LOCKED)
        val started = AppShortcuts.onClickAppShortcut(context, shortcut, null)
        assertFalse(started)
        assertEquals(text(R.string.shortcut_not_available), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun uninstallFailingSaysTheAppIsNotInstalled() {
        val started = AppActions.uninstall(Refusing(context), android.content.ComponentName("com.example", "com.example.Main"), Process.myUserHandle())
        assertFalse(started)
        assertEquals(text(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun installAppsFailingSaysTheAppIsNotInstalled() {
        // No app market intent sender in the private space: the start fails.
        val started = AppActions.onClickPrivateSpaceInstall(context, Process.myUserHandle())
        assertFalse(started)
        assertEquals(text(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun thePrivateSpaceSettingsFailingSaysTheAppIsNotInstalled() {
        assertFalse(AppActions.onClickPrivateSpaceSettings(context))
        assertEquals(text(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theWallpaperPickerRefusedByTheAdminSaysSo() {
        shadowOf(context.getSystemService(WallpaperManager::class.java)).setIsSetWallpaperAllowed(false)
        assertFalse(AppActions.openWallpaper(context))
        assertEquals(text(R.string.msg_disabled_by_admin), ShadowToast.getTextOfLatestToast())
        assertEquals("Disabled by your admin", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theWallpaperPickerFailingSaysTheAppIsNotInstalled() {
        shadowOf(context.getSystemService(WallpaperManager::class.java)).setIsSetWallpaperAllowed(true)
        assertFalse(AppActions.openWallpaper(Refusing(context)))
        assertEquals(text(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }
}
