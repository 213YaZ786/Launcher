package com.yaz.launcher.feature.home

// An app's menu as the model's (requests.md points 29, 31 and 32), through the app's own root as CellModelTest does: PopupContainerWithArrow.showForIcon
// builds it in the long press's frame with the deep shortcut rows counted by the model (PopupDataProvider.getShortcutCountForItem), the shortcuts fill
// them after (PopupPopulator.createUpdateRunnable), none for an app that is not active or while another menu is open, one haptic per long press, the
// menu closed when its app leaves the list (dismissInvalidPopup), one menu for an app in Apps, pinned and Recents, a shortcut's long label when it fits
// (DeepShortcutView.applyShortcutInfo), the private space's Uninstall row (SystemShortcut.UNINSTALL_APP), the Uninstall action of TalkBack once an
// accessibility service is switched on. Compose's testing API (https://developer.android.com/develop/ui/compose/testing), the setup of CellModelTest.
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.PinnedActivity
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
@OptIn(ExperimentalTestApi::class)
class AppMenuTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clock() {
        compose.mainClock.autoAdvance = true
    }

    private val calculator get() = Fixtures.apps[0]

    // What the screen shows, kept in state so a test changes it as the model does.
    private var state by mutableStateOf(Fixtures.full)
    private var marks by mutableStateOf(Fixtures.fourShortcuts)
    private var view: View? = null
    private var longPressHaptics = 0

    // Compose's own long press haptic goes through LocalHapticFeedback (combinedClickable's onLongClick); the menu's own goes through the view.
    private val haptic = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            if (hapticFeedbackType == HapticFeedbackType.LongPress) longPressHaptics++
        }
    }

    private val opened = mutableListOf<String>()
    private val market = mutableListOf<String>()

    private fun show(
        actions: HomeActions = HomeActions(),
        panel: PanelKind = PanelKind.APPS,
        pinned: List<PinnedRow> = emptyList(),
        accessibility: Boolean = false
    ) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        shadowOf(compose.activity.getSystemService(AccessibilityManager::class.java)).setEnabled(accessibility)
        val wired = actions.copy(
            appInfo = { entry, _ -> opened += entry.packageName },
            openAppMarket = { market += it.packageName }
        )
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalHapticFeedback provides haptic) {
                val host = LocalView.current
                SideEffect { view = host }
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                state, ThemeMode.SYSTEM, wired, initial = Panel.BOTTOM, marks = marks, pinned = pinned,
                                layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = panel)
                            )
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun cell(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun SemanticsNodeInteraction.customActions() =
        fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()

    private fun SemanticsNodeInteraction.run(label: String) {
        val action = customActions().first { it.label == label }
        compose.runOnUiThread { action.action() }
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun suspended(app: AppEntry, flag: Int = AppEntry.FLAG_DISABLED_SUSPENDED) = app.copy(runtimeStatusFlags = flag)

    private fun withApp(app: AppEntry) = Fixtures.full.copy(apps = listOf(app) + Fixtures.apps.drop(1))

    private fun shortcut(id: String, shortLabel: String, longLabel: String? = null) =
        ShortcutInfo.Builder(compose.activity, id).setShortLabel(shortLabel).apply { if (longLabel != null) setLongLabel(longLabel) }
            .setIntent(Intent(Intent.ACTION_VIEW)).build()

    private fun counts(app: AppEntry, count: Int) = AppMarks(shortcuts = mapOf((ComponentName(app.packageName, app.className) to app.user) to count))

    // PopupContainerWithArrow.showForIcon: the rows are known when the menu opens; the shortcuts' query is still waiting.
    @Test
    fun theMenuIsThereInTheLongPressFrameWithItsRows() {
        marks = counts(calculator, 2)
        val answer = CompletableDeferred<List<ShortcutInfo>>()
        show(HomeActions(shortcuts = { answer.await() }))
        cell("Calculator").run("Shortcut Menu")
        // The Dialog's window composes as the menu shows, the query still waiting: the rows are there.
        compose.waitForIdle()
        listOf("Activities", "App info", "Hide", "Uninstall").forEach { assertTrue(it, shown(it)) }
        // Two rows wait for the shortcuts, still asked.
        assertFalse(shown("Scientific"))
        answer.complete(listOf(shortcut("scientific", "Scientific"), shortcut("history", "History")))
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue("Scientific", shown("Scientific"))
        assertTrue("History", shown("History"))
    }

    // PopupPopulator.createUpdateRunnable fills `i < shortcuts.size() && i < shortcutViews.size()`: the count bounds the rows
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/PopupPopulator.java#L128-L137).
    @Test
    fun theCountBoundsTheRows() {
        marks = counts(calculator, 2)
        show(HomeActions(shortcuts = { listOf(shortcut("a", "Alpha"), shortcut("b", "Beta"), shortcut("c", "Gamma")) }))
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("Alpha"))
        assertTrue(shown("Beta"))
        assertFalse(shown("Gamma"))
    }

    // The refused state (no host permission): the model counts nothing, the menu has no shortcut row and the query is never asked.
    @Test
    fun withNoCountThereIsNoShortcutRowAndNoQuery() {
        marks = AppMarks()
        var asked = 0
        show(HomeActions(shortcuts = { asked++; emptyList() }))
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("App info"))
        assertEquals(0, asked)
    }

    // ShortcutUtil.supportsShortcuts: no menu on a suspended app, nor on an app of a paused profile.
    @Test
    fun noMenuOnASuspendedApp() {
        state = withApp(suspended(calculator))
        show()
        cell("Calculator").performTouchInput { longClick() }
        settle()
        assertFalse(shown("App info"))
    }

    @Test
    fun noMenuOnAPausedProfilesApp() {
        state = withApp(suspended(calculator, AppEntry.FLAG_DISABLED_QUIET_USER))
        show()
        cell("Calculator").performTouchInput { longClick() }
        settle()
        assertFalse(shown("App info"))
    }

    // PopupContainerWithArrow.showForIcon: `if (getOpen(launcher) != null)` "There is already an items container open, so don't open this one."
    @Test
    fun noSecondMenuWhileOneIsOpen() {
        show()
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertEquals(1, compose.onAllNodesWithText("App info").fetchSemanticsNodes().size)
        cell("Calendar").run("Shortcut Menu")
        settle()
        assertEquals(1, compose.onAllNodesWithText("App info").fetchSemanticsNodes().size)
    }

    // View.performLongClick gives the haptic once; the menu opens without a second one. Compose's long press is the one haptic, the menu's own (the
    // view's LONG_PRESS) never comes.
    private fun assertOneHaptic(open: () -> Unit) {
        assertEquals(-1, shadowOf(view).lastHapticFeedbackPerformed())
        longPressHaptics = 0
        open()
        settle()
        assertTrue(shown("App info"))
        assertEquals("the press's haptic", 1, longPressHaptics)
        assertEquals("the menu's own", -1, shadowOf(view).lastHapticFeedbackPerformed())
    }

    @Test
    fun oneHapticPerLongPressOnAnAppsCell() {
        show()
        assertOneHaptic { cell("Calculator").performTouchInput { longClick() } }
    }

    @Test
    fun oneHapticPerLongPressOnAPinnedCell() {
        val pin = PinnedActivity(calculator.packageName, calculator.className + "2", 0L, "Scientific mode")
        show(pinned = listOf(PinnedRow(pin, calculator)))
        assertOneHaptic { cell("Scientific mode").performTouchInput { longClick() } }
    }

    @Test
    fun oneHapticPerLongPressOnARecentsCell() {
        show(panel = PanelKind.RECENTS)
        val recent = Fixtures.full.recents.first()
        assertOneHaptic { cell(recent.label).performTouchInput { longClick() } }
    }

    // The next menu counts what the model counted last (ShortcutsChangedTask): a change of the map between two long presses changes the rows.
    @Test
    fun aChangeOfTheCountReachesTheNextMenu() {
        marks = counts(calculator, 1)
        val all = listOf(shortcut("a", "Alpha"), shortcut("b", "Beta"), shortcut("c", "Gamma"))
        show(HomeActions(shortcuts = { all }))
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("Alpha"))
        assertFalse(shown("Beta"))
        compose.onAllNodesWithText("Hide")[0].performClick()
        settle()
        marks = counts(calculator, 3)
        settle()
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("Gamma"))
    }

    // PopupContainerWithArrow.dismissInvalidPopup: the app leaves the list while its menu is open, the menu closes with its exit.
    @Test
    fun theAppRemovedWithItsMenuOpenClosesTheMenu() {
        show()
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("App info"))
        state = Fixtures.full.copy(apps = Fixtures.apps.drop(1), recents = emptyList())
        settle()
        assertFalse(shown("App info"))
    }

    @Test
    fun theAppSuspendedWithItsMenuOpenClosesTheMenu() {
        show()
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("App info"))
        state = withApp(suspended(calculator))
        settle()
        assertFalse(shown("App info"))
    }

    // One menu for an app wherever it shows: Recents has the Apps rows and Remove from this list, no Force stop, Uninstall the one row in red (the
    // danger rows are the kit's last: Remove from this list stands with the plain rows, before Activities).
    @Test
    fun theRecentsMenuIsTheAppsMenuWithRemoveFromThisList() {
        show(panel = PanelKind.RECENTS)
        val recent = Fixtures.full.recents.first()
        cell(recent.label).performTouchInput { longClick() }
        settle()
        assertFalse(shown("Force stop"))
        listOf("Remove from this list", "Activities", "App info", "Hide", "Uninstall").forEach { assertTrue(it, shown(it)) }
        fun top(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().last().boundsInRoot.top
        assertTrue("Remove from this list first", top("Remove from this list") < top("Activities"))
        assertTrue("Uninstall last", top("Uninstall") > top("Hide"))
    }

    @Test
    fun thePinnedMenuIsTheAppsMenuWithRemove() {
        val pin = PinnedActivity(calculator.packageName, calculator.className + "2", 0L, "Scientific mode")
        show(pinned = listOf(PinnedRow(pin, calculator)))
        cell("Scientific mode").performTouchInput { longClick() }
        settle()
        listOf("Remove", "Activities", "App info", "Hide", "Uninstall").forEach { assertTrue(it, shown(it)) }
    }

    // DeepShortcutView.applyShortcutInfo: "Use the long label as long as it exists and fits."
    @Test
    fun theLongLabelIsUsedWhenItFitsTheShortWhenNot() {
        val long = shortcut("a", "New", "New message")
        val tooLong = shortcut("b", "Call", "Call the person you spoke with last, at the number saved for work")
        val noLong = shortcut("c", "Scan")
        val measure = { text: String -> text.length * 10f }
        assertEquals("New message", applyShortcutInfo(long, 192f, measure))
        assertEquals("Call", applyShortcutInfo(tooLong, 192f, measure))
        assertEquals("Scan", applyShortcutInfo(noLong, 192f, measure))
        assertEquals("exactly the width fits", "New message", applyShortcutInfo(long, 120f, measure))
    }

    @Test
    fun theLongLabelShowsInTheMenuWhenItFits() {
        marks = counts(calculator, 2)
        val actions = HomeActions(
            shortcuts = {
                listOf(
                    shortcut("a", "New", "New message"),
                    shortcut("b", "Call", "Call the person you spoke with last, at the number saved for work, from the home screen")
                )
            }
        )
        show(actions)
        cell("Calculator").run("Shortcut Menu")
        settle()
        assertTrue(shown("New message"))
        assertFalse(shown("New"))
        assertTrue(shown("Call"))
    }

    // SystemShortcut.UNINSTALL_APP: a private space app has the model's Uninstall row (a regular app keeps its own), once, never twice.
    @Test
    fun aPrivateAppGetsTheUninstallRow() {
        state = Fixtures.withUnlockedPrivate
        show(HomeActions(setupItemInfo = { AppActions.getButtonType(it, false) { ComponentName(it.packageName, it.className) } }))
        cell("Vault").run("Shortcut Menu")
        settle()
        assertEquals(1, compose.onAllNodesWithText("Uninstall").fetchSemanticsNodes().size)
    }

    @Test
    fun aPrivateAppWithoutATargetHasNoUninstallRow() {
        state = Fixtures.withUnlockedPrivate
        show(HomeActions(setupItemInfo = { AppActions.INVALID }, uninstallApp = { false }))
        cell("Vault").run("Shortcut Menu")
        settle()
        assertTrue(shown("App info"))
        assertFalse(shown("Uninstall"))
    }

    // Update in Store opens the installer's page of the app (HomeActions.openAppMarket, AppActions.updateInStore).
    @Test
    fun updateInStoreAsksTheAppsMarketPage() {
        marks = AppMarks(updates = setOf(calculator.packageName))
        show()
        cell("Calculator").run("Shortcut Menu")
        settle()
        compose.onAllNodesWithText("Update in Store")[0].performClick()
        settle()
        assertEquals(listOf(calculator.packageName), market)
    }

    // supportsAccessibilityDrop: the Uninstall action appears once an accessibility service is switched on after the cell was composed, and goes
    // with the listener when the cell leaves (AndroidComposeViewAccessibilityDelegateCompat registers and removes its state listeners).
    @Test
    fun theUninstallActionAppearsAfterAccessibilityIsSwitchedOn() {
        show(accessibility = false)
        assertEquals(listOf("Shortcut Menu"), cell("Calculator").customActions().map { it.label })
        compose.runOnUiThread { shadowOf(compose.activity.getSystemService(AccessibilityManager::class.java)).setEnabled(true) }
        settle()
        assertEquals(listOf("Shortcut Menu", "Uninstall"), cell("Calculator").customActions().map { it.label })
    }

    @Test
    fun noListenerIsLeftWhenTheCellsAreGone() {
        show(accessibility = false)
        val manager = compose.activity.getSystemService(AccessibilityManager::class.java)
        compose.runOnUiThread { compose.activity.setContent { Box(Modifier.size(1.dp)) } }
        settle()
        // Switching a service on reaches no composed cell: nothing throws, the listeners were removed on dispose.
        compose.runOnUiThread { shadowOf(manager).setEnabled(true) }
        settle()
    }
}
