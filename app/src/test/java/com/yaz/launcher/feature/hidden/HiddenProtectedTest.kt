package com.yaz.launcher.feature.hidden

// Requests.md point 45: the Hidden and protected apps page as Trebuchet's. The lock screen is asked before the page and before a protected app starts
// (LineageUtils.showLockScreen, here a fake the test gives through LocalLineageUtils), every app is listed A to Z with its Hide and Protect switches
// (Protect only with a secure lock), a switch tells its listener, and a protected app's tap asks first, then starts; a cancel starts nothing.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/LineageUtils.java#showLockScreen
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/TrustAppsAdapter.java#onBindViewHolder
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#startAppShortcutOrInfoActivity
// Compose's testing API (https://developer.android.com/develop/ui/compose/testing), the toast read from Robolectric's ShadowToast.
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.ActivityModel
import com.yaz.launcher.feature.activities.ActivitiesScreen
import com.yaz.launcher.feature.activities.Loaded
import com.yaz.launcher.R
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.onClickAppShortcut
import com.yaz.launcher.ui.component.Haptics
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class HiddenProtectedTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun start() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stop() {
        stopKoin()
    }

    private enum class Answer { SUCCESS, CANCEL, NEVER }

    // The lock screen of a test: it records the title it was asked with and answers as told.
    private class FakeLineageUtils(val secure: Boolean = true, val answer: Answer = Answer.SUCCESS) : LineageUtils() {
        val asked = mutableListOf<String>()

        override fun hasSecureKeyguard(context: Context): Boolean = secure

        override fun showLockScreen(context: Context, title: String, onCancel: () -> Unit, successRunnable: () -> Unit) {
            asked += title
            when (answer) {
                Answer.SUCCESS -> successRunnable()
                Answer.CANCEL -> onCancel()
                Answer.NEVER -> Unit
            }
        }
    }

    // A context with no LauncherApps: the start fails and shows activity_not_found, which tells a start was tried.
    private class NoLauncherApps(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? = if (name == Context.LAUNCHER_APPS_SERVICE) null else super.getSystemService(name)
    }

    private class Changes : Listener {
        val hidden = mutableListOf<TrustComponent>()
        val protected = mutableListOf<TrustComponent>()
        override fun onHiddenItemChanged(component: TrustComponent) { hidden += component }
        override fun onProtectedItemChanged(component: TrustComponent) { protected += component }
    }

    private fun page(lineageUtils: LineageUtils, onLeave: () -> Unit) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalLineageUtils provides lineageUtils) {
                AppTheme(darkTheme = false, dynamicColor = false) { HiddenAppsScreen(onLeave = onLeave) }
            }
        }
        compose.waitForIdle()
    }

    private fun content(secure: Boolean, listener: Listener, protectedApps: Set<String> = emptySet()) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) { HiddenAppsContent(Fixtures.withHidden, protectedApps, secure, listener) }
            }
        }
        compose.waitForIdle()
    }

    private val title get() = compose.activity.getString(R.string.hidden_title)

    // showLockScreen before the page: asked once with the model's title; a success keeps the page, a cancel leaves it.
    @Test
    fun theLockScreenIsAskedBeforeThePageAndASuccessKeepsIt() {
        val lock = FakeLineageUtils()
        var left = 0
        page(lock) { left++ }
        assertEquals(listOf(title), lock.asked)
        assertEquals(0, left)
    }

    @Test
    fun aCancelLeavesThePage() {
        val lock = FakeLineageUtils(answer = Answer.CANCEL)
        var left = 0
        page(lock) { left++ }
        assertEquals(listOf(title), lock.asked)
        assertEquals(1, left)
    }

    @Test
    fun beforeTheAnswerThePageShowsNoApp() {
        val lock = FakeLineageUtils(answer = Answer.NEVER)
        page(lock) {}
        compose.onNodeWithTag("loading").assertExists()
    }

    // No secure lock: the model's toast, and the page opens.
    @Test
    fun withoutASecureLockTheToastShowsAndThePageOpens() {
        var left = 0
        page(LineageUtils()) { left++ }
        assertEquals(compose.activity.getString(R.string.trust_apps_no_lock_error), ShadowToast.getTextOfLatestToast())
        assertEquals(0, left)
    }

    // LoadTrustComponentsTask: every app, A to Z, with its two flags.
    @Test
    fun everyAppIsListedAToZWithItsFlags() {
        val components = LoadTrustComponentsTask.doInBackground(Fixtures.withHidden, setOf("com.example.app5"))
        assertEquals(Fixtures.withHidden.apps.size + Fixtures.withHidden.hidden.size, components.size)
        assertEquals(
            listOf("Authenticator for work accounts", "Books", "Browser", "Calculator", "Calendar"),
            components.take(5).map { it.label }
        )
        assertEquals(setOf("Calculator", "Calendar"), components.filter { it.isHidden }.map { it.label }.toSet())
        assertEquals(listOf("com.example.app5"), components.filter { it.isProtected }.map { it.packageName })
    }

    // TrustAppsAdapter: both switches on a row, Protect only with a secure lock.
    @Test
    fun aRowHasBothSwitchesAndProtectNeedsASecureLock() {
        content(secure = true, listener = Changes())
        compose.onNodeWithTag("hide:com.example.app2").assertExists()
        compose.onNodeWithTag("protect:com.example.app2").assertExists()
    }

    @Test
    fun withoutASecureLockOnlyHideIsThere() {
        content(secure = false, listener = Changes())
        compose.onNodeWithTag("hide:com.example.app2").assertExists()
        compose.onNodeWithTag("protect:com.example.app2").assertDoesNotExist()
    }

    // A switch inverts its flag and tells the listener; the row itself starts nothing.
    @Test
    fun aSwitchTellsTheListenerTheInvertedFlag() {
        val changes = Changes()
        content(secure = true, listener = changes)
        compose.onNodeWithTag("hide:com.example.app2").performClick()
        compose.onNodeWithTag("protect:com.example.app2").performClick()
        compose.onNodeWithTag("hide:com.example.app0").performClick()
        assertEquals(listOf("com.example.app2", "com.example.app0"), changes.hidden.map { it.packageName })
        assertEquals(listOf(true, false), changes.hidden.map { it.isHidden })
        assertEquals(listOf("com.example.app2"), changes.protected.map { it.packageName })
        assertEquals(listOf(true), changes.protected.map { it.isProtected })
    }

    // The switches reach the stores: protected into SettingsStore, hidden into the model's set.
    @Test
    fun theSwitchesWriteTheStores() {
        val store = SettingsStore(compose.activity)
        val hidden = mutableSetOf<String>()
        val listener = TrustAppsActivity(store, { hidden += it }, { hidden -= it })
        val component = LoadTrustComponentsTask.doInBackground(Fixtures.full, emptySet()).first { it.packageName == "com.example.app2" }
        listener.onProtectedItemChanged(component.invertProtection())
        assertEquals(setOf("com.example.app2"), store.current.protectedApps)
        listener.onProtectedItemChanged(component.invertProtection().invertProtection())
        assertEquals(emptySet<String>(), store.current.protectedApps)
        listener.onHiddenItemChanged(component.invertVisibility())
        assertEquals(setOf("com.example.app2"), hidden)
        listener.onHiddenItemChanged(component.invertVisibility().invertVisibility())
        assertEquals(emptySet<String>(), hidden)
    }

    // ItemClickHandler's protected branch: the lock screen first, then the start.
    @Test
    fun aProtectedAppAsksFirstThenStarts() {
        val lock = FakeLineageUtils()
        val entry = Fixtures.full.apps[2]
        var deferred = 0
        onClickAppShortcut(
            null, entry, NoLauncherApps(compose.activity), Haptics(compose.activity.window.decorView), setOf(entry.packageName), lock
        ) { start -> deferred++; start() }
        assertEquals(listOf(title), lock.asked)
        assertEquals(1, deferred)
        assertEquals(compose.activity.getString(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aCancelStartsNothing() {
        val lock = FakeLineageUtils(answer = Answer.CANCEL)
        val entry = Fixtures.full.apps[2]
        var deferred = 0
        onClickAppShortcut(
            null, entry, NoLauncherApps(compose.activity), Haptics(compose.activity.window.decorView), setOf(entry.packageName), lock
        ) { start -> deferred++; start() }
        assertEquals(listOf(title), lock.asked)
        assertEquals(0, deferred)
        assertNull(ShadowToast.getLatestToast())
    }

    // The Activities page of an app: an activity of a protected app asks the lock screen first (ItemClickHandler's protected branch), a cancel starts nothing
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#startAppShortcutOrInfoActivity
    private fun activitiesOf(lock: LineageUtils, protectedApps: Set<String>) {
        val store: SettingsStore = org.koin.core.context.GlobalContext.get().get()
        store.update { it.copy(protectedApps = protectedApps) }
        val model = ActivityModel("Main", "com.example.app2", "com.example.app2.Main", "Open me", exported = true, enabled = true, permission = null)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalLineageUtils provides lock) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    ActivitiesScreen("com.example.app2", read = { _, _ -> Loaded("App", listOf(model)) })
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Open me").performClick()
        compose.waitForIdle()
    }

    // activitiesOf's tests: the protected branch of startAppShortcutOrInfoActivity, from the Activities page
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#startAppShortcutOrInfoActivity
    @Test
    fun aProtectedAppsActivityAsksFirstThenStarts() {
        val lock = FakeLineageUtils()
        activitiesOf(lock, setOf("com.example.app2"))
        assertEquals(listOf(title), lock.asked)
        assertEquals(compose.activity.getString(R.string.activity_not_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aCancelStartsNoActivity() {
        val lock = FakeLineageUtils(answer = Answer.CANCEL)
        activitiesOf(lock, setOf("com.example.app2"))
        assertEquals(listOf(title), lock.asked)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun anUnprotectedAppsActivityStartsAtOnce() {
        val lock = FakeLineageUtils()
        activitiesOf(lock, emptySet())
        assertTrue(lock.asked.isEmpty())
        assertFalse(ShadowToast.getLatestToast() == null)
    }

    @Test
    fun anUnprotectedAppStartsAtOnce() {
        val lock = FakeLineageUtils()
        val entry = Fixtures.full.apps[2]
        onClickAppShortcut(
            null, entry, NoLauncherApps(compose.activity), Haptics(compose.activity.window.decorView), setOf("com.other"), lock
        )
        assertTrue(lock.asked.isEmpty())
        assertFalse(ShadowToast.getLatestToast() == null)
    }
}
