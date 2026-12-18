package com.yaz.launcher.data.apps

// The count of every activity's deep shortcuts (requests.md point 29): BgDataModel.deepShortcutMap filled at each load by LoaderTask.loadDeepShortcuts,
// only with the shortcut host permission, and kept current by ShortcutsChangedTask when LauncherApps reports a change. Robolectric's ShadowLauncherApps
// holds the shortcuts, the host permission and the callbacks, as its own ShadowLauncherAppsTest does
// (https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowLauncherAppsTest.java).
// Robolectric enforces no permission: the refused state is the shadow's setHasShortcutHostPermission(false).
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.os.UserManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.shadows.ShadowUserManager
import com.yaz.launcher.feature.home.AppMarks
import com.yaz.launcher.feature.home.Fixtures
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ShortcutCountsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private val user = Process.myUserHandle()
    private val calculator = ComponentName("com.example.calc", "com.example.calc.Main")

    // A published shortcut of [activity]: Android marks it dynamic (FLAG_DYNAMIC, 1), which the hidden addFlags sets here.
    private fun dynamic(context: Context, id: String, activity: ComponentName = calculator): ShortcutInfo {
        val info = ShortcutInfo.Builder(context, id).setShortLabel(id).setActivity(activity).setIntent(Intent(Intent.ACTION_VIEW)).build()
        ShortcutInfo::class.java.getMethod("addFlags", Int::class.javaPrimitiveType).invoke(info, 1)
        // The shortcut belongs to the activity's package, as the shortcut service gives it (the builder takes the caller's own).
        ShortcutInfo::class.java.getDeclaredField("mPackageName").apply { isAccessible = true }.set(info, activity.packageName)
        return info
    }

    // The shadow's users start locked: LoaderTask.loadDeepShortcuts reads an unlocked user only (UserManager.isUserUnlocked); Robolectric's
    // ShadowUserManager.setUserState (https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowUserManager.java#setUserState).
    private fun unlocked(context: Context) {
        shadowOf(context.getSystemService(UserManager::class.java)).setUserState(user, ShadowUserManager.UserState.STATE_RUNNING_UNLOCKED)
    }

    private fun model(context: Context) = LauncherModel(
        context, AppsRepository(context, scope), RemovedRecents(File(folder.root, "removed.json")), HiddenApps(File(folder.root, "hidden-apps.json")), scope
    )

    // Waits for a state the model reaches on its own threads, the main looper let run as the callbacks are posted to it.
    private fun await(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out: $what")
    }

    private fun LauncherModel.count(activity: ComponentName = calculator) = deepShortcuts.value[activity to user] ?: 0

    @Test
    fun theLoadCountsEachActivitysShortcuts() {
        val context = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(context.getSystemService(LauncherApps::class.java))
        shadow.setHasShortcutHostPermission(true)
        unlocked(context)
        shadow.addDynamicShortcut(dynamic(context, "scientific"))
        shadow.addDynamicShortcut(dynamic(context, "history"))
        shadow.addDynamicShortcut(dynamic(context, "other",ComponentName("com.example.maps", "com.example.maps.Main")))
        val model = model(context)
        model.start(this)
        await("two shortcuts counted") { model.count() == 2 }
        assertEquals(1, model.count(ComponentName("com.example.maps", "com.example.maps.Main")))
        model.stop(this)
    }

    @Test
    fun withoutTheHostPermissionNothingIsCounted() {
        val context = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(context.getSystemService(LauncherApps::class.java))
        shadow.setHasShortcutHostPermission(false)
        unlocked(context)
        shadow.addDynamicShortcut(dynamic(context, "scientific"))
        val model = model(context)
        model.start(this)
        Thread.sleep(500)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(model.deepShortcuts.value.isEmpty())
        assertEquals(0, AppMarks(shortcuts = model.deepShortcuts.value).getShortcutCountForItem(Fixtures.apps[0]))
        model.stop(this)
    }

    // ShortcutsChangedTask: the package's counts are cleared and counted again from what the callback brings.
    @Test
    fun aChangeOfShortcutsReachesTheNextCount() {
        val context = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(context.getSystemService(LauncherApps::class.java))
        shadow.setHasShortcutHostPermission(true)
        unlocked(context)
        shadow.addDynamicShortcut(dynamic(context, "scientific"))
        shadow.addDynamicShortcut(dynamic(context, "history"))
        val model = model(context)
        model.start(this)
        await("two shortcuts counted") { model.count() == 2 }

        // The shadow's callback brings the one shortcut it was given (onShortcutsChanged gives a package's current shortcuts): the package's count is
        // replaced by it, which only the callback can do.
        shadow.addDynamicShortcut(dynamic(context, "converter"))
        await("the change counted") { model.count() == 1 }
        model.stop(this)
    }

    @Test
    fun theCountOfAPackageIsReplacedNotAdded() {
        val context = RuntimeEnvironment.getApplication()
        val model = model(context)
        model.updateDeepShortcutCounts(null, user, listOf(dynamic(context, "a"), dynamic(context, "b")))
        model.bindDeepShortcuts()
        assertEquals(2, model.count())
        model.updateDeepShortcutCounts(calculator.packageName, user, listOf(dynamic(context, "c")))
        model.bindDeepShortcuts()
        assertEquals(1, model.count())
        model.updateDeepShortcutCounts(calculator.packageName, user, emptyList())
        model.bindDeepShortcuts()
        assertEquals(0, model.count())
    }

    // BgDataModel.updateDeepShortcutCounts counts a shortcut only when it is enabled, dynamic or in the manifest, and has an activity: a pinned
    // one alone (FLAG_PINNED, 4) has none of that.
    @Test
    fun aPinnedShortcutAloneIsNotCounted() {
        val context = RuntimeEnvironment.getApplication()
        val model = model(context)
        val pinned = ShortcutInfo.Builder(context, "pinned").setShortLabel("pinned").setActivity(calculator).setIntent(Intent(Intent.ACTION_VIEW)).build()
        ShortcutInfo::class.java.getMethod("addFlags", Int::class.javaPrimitiveType).invoke(pinned, 4)
        model.updateDeepShortcutCounts(null, user, listOf(pinned, dynamic(context, "a")))
        model.bindDeepShortcuts()
        assertEquals(1, model.count())
    }
}
