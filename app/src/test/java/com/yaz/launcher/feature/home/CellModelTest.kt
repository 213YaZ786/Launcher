package com.yaz.launcher.feature.home

// An app cell as the model's (requests.md points 28, 30 and 32), through the app's own root as HomeTouchTest does: the press grows the icon alone
// (FastBitmapDrawable.onStateChange, PRESSED_SCALE 1.1 in CLICK_FEEDBACK_DURATION 200 ms, ACCEL pressing and DEACCEL releasing), nothing pops in,
// no click label, no dot on a suspended or paused app, the dot hidden while the app's menu is open, the description with its count, the custom
// actions of LauncherAccessibilityDelegate.getSupportedActions. Compose's testing API (https://developer.android.com/develop/ui/compose/testing,
// mainClock, performTouchInput, captureToImage), the setup of HomeTouchTest, Robolectric's ShadowAccessibilityManager.
import android.app.Application
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.cancel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class CellModelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val uninstalled = mutableListOf<String>()

    @After
    fun clock() {
        compose.mainClock.autoAdvance = true
    }

    private val calculator get() = Fixtures.apps[0]

    private fun key(app: AppEntry) = DotKey(app.packageName, app.user)

    // The home with one panel open: Apps, or Recents, at the bottom.
    private fun show(
        state: LauncherState = Fixtures.full,
        actions: HomeActions = HomeActions(uninstall = { uninstalled += it.packageName }),
        marks: AppMarks = AppMarks(),
        panel: PanelKind = PanelKind.APPS,
        accessibility: Boolean = false
    ) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        shadowOf(compose.activity.getSystemService(AccessibilityManager::class.java)).setEnabled(accessibility)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(
                                state, ThemeMode.SYSTEM, actions, initial = Panel.BOTTOM, marks = marks,
                                layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = panel)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun cell(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun SemanticsNodeInteraction.scale(): Float = fetchSemanticsNode().config[SCALE]()

    // The one dot of the screen, in the unmerged tree (the open menu takes its cell out of the merged one); Compose's testing API
    // (https://developer.android.com/develop/ui/compose/testing, onAllNodes with useUnmergedTree).
    private fun dotScale(): Float = compose.onAllNodes(SemanticsMatcher.keyIsDefined(DOT_SCALE_KEY), useUnmergedTree = true)
        .fetchSemanticsNodes().single().config[DOT_SCALE_KEY]()

    private fun SemanticsNodeInteraction.customActions() =
        fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()

    private fun SemanticsNodeInteraction.run(label: String) {
        val action = customActions().first { it.label == label }
        compose.runOnUiThread { action.action() }
    }

    private fun suspended(app: AppEntry, flag: Int = AppEntry.FLAG_DISABLED_SUSPENDED) = app.copy(runtimeStatusFlags = flag)

    private fun withApp(app: AppEntry) = Fixtures.full.copy(apps = listOf(app) + Fixtures.apps.drop(1))

    @Test
    fun theIconGrowsUnderThePressAndTheLabelStays() {
        show()
        settle()
        val label = compose.onNodeWithText("Calculator", useUnmergedTree = true)
        val labelBefore = label.fetchSemanticsNode().boundsInRoot
        assertEquals(1f, cell("Calculator").scale(), 0f)

        compose.mainClock.autoAdvance = false
        cell("Calculator").performTouchInput { down(center) }
        // The cell is in a scrolling grid: the pressed state comes after the tap timeout (100 ms), as View.isInScrollingContainer's prepress. Then one
        // frame recomposes with it, the next runs its effect: the animation starts there.
        compose.mainClock.advanceTimeBy(150)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertEquals("at 0 ms", 1f, cell("Calculator").scale(), 0.01f)
        // ACCEL at half the duration: 0.5 squared of the 0.1 travelled.
        compose.mainClock.advanceTimeBy(CLICK_FEEDBACK_DURATION / 2L)
        val half = cell("Calculator").scale()
        assertTrue("at 100 ms: $half", half in 1.015f..1.07f)
        compose.mainClock.advanceTimeBy(CLICK_FEEDBACK_DURATION / 2L + 32)
        assertEquals("at 200 ms", PRESSED_SCALE, cell("Calculator").scale(), 0.001f)
        assertEquals("the label is not scaled", labelBefore, label.fetchSemanticsNode().boundsInRoot)

        // Released without a click (a click starts the app and the panel leaves with it).
        cell("Calculator").performTouchInput { cancel() }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        // DEACCEL at half the duration: 1 minus 0.5 squared of the way back.
        compose.mainClock.advanceTimeBy(CLICK_FEEDBACK_DURATION / 2L)
        val back = cell("Calculator").scale()
        assertTrue("released at 100 ms: $back", back in 1.015f..1.04f)
        compose.mainClock.advanceTimeBy(CLICK_FEEDBACK_DURATION / 2L + 32)
        assertEquals("after the release", 1f, cell("Calculator").scale(), 0.001f)
        assertEquals(labelBefore, label.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun theCellsAppearStill() {
        show()
        compose.mainClock.autoAdvance = false
        // The first frame that has the panel built: the icons' bounds (the layer's scale counts in them) are those of the settled panel.
        compose.mainClock.advanceTimeByFrame()
        val icons = SemanticsMatcher.keyIsDefined(SCALE)
        val first = compose.onAllNodes(icons, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.size }
        assertTrue(first.isNotEmpty())
        compose.mainClock.advanceTimeBy(2_000)
        val later = compose.onAllNodes(icons, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.size }
        // (icons cut by the panel's edge are smaller: the whole ones are the widest)
        assertEquals("the icons at their size from the first frame", later.maxOf { it.width }, first.maxOf { it.width }, 0f)
    }

    @Test
    fun noCellSaysItsClickAction() {
        show()
        settle()
        assertNull(cell("Calculator").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label)
    }

    // Compose's testing API, one composition a test (https://developer.android.com/develop/ui/compose/testing).
    @Test
    fun noRecentCellSaysItsClickAction() {
        show(panel = PanelKind.RECENTS)
        settle()
        val recent = Fixtures.full.recents.first().label
        assertNull(cell(recent).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label)
    }

    @Test
    fun noDotOnASuspendedOrAPausedApp() {
        val dots = setOf(key(calculator))
        val marks = AppMarks(dots)
        assertTrue(marks.dot(calculator))
        assertFalse(marks.dot(suspended(calculator)))
        assertFalse(marks.dot(suspended(calculator, AppEntry.FLAG_DISABLED_QUIET_USER)))
        assertNull(marks.getDotInfoForItem(suspended(calculator)))
    }

    @Test
    fun theDotIsHiddenWhileTheMenuIsOpenAndBackAfter() {
        show(marks = AppMarks(setOf(key(calculator))))
        settle()
        assertEquals(1f, dotScale(), 0f)
        cell("Calculator").performTouchInput { longClick() }
        compose.waitUntilAtLeastOneExists(hasText("App info"), 5_000)
        assertEquals("hidden at once", 0f, dotScale(), 0f)
        compose.onNodeWithText("App info").performClick()
        settle()
        assertEquals("back after the menu closes", 1f, dotScale(), 0.001f)
    }

    @Test
    fun theDescriptionCarriesTheCount() {
        show(marks = AppMarks(setOf(key(calculator)), counts = mapOf(key(calculator) to 1)))
        settle()
        compose.onNodeWithContentDescription("Calculator has 1 notification").assertExistsNow()
    }

    // Compose's testing API, one composition a test (https://developer.android.com/develop/ui/compose/testing).
    @Test
    fun theDescriptionCarriesThreeNotifications() {
        show(marks = AppMarks(setOf(key(calculator)), counts = mapOf(key(calculator) to 3)))
        settle()
        compose.onNodeWithContentDescription("Calculator has 3 notifications").assertExistsNow()
    }

    private fun SemanticsNodeInteraction.assertExistsNow() {
        assertNotNull(fetchSemanticsNode())
    }

    @Test
    fun theActionsAreThereOnlyWhenTheyApply() {
        show(accessibility = true)
        settle()
        assertEquals(listOf("Shortcut Menu", "Uninstall"), cell("Calculator").customActions().map { it.label })
    }

    // Compose's testing API, one composition a test (https://developer.android.com/develop/ui/compose/testing).
    @Test
    fun noUninstallWhereItIsNotAllowed() {
        show(actions = HomeActions(getButtonType = { AppActions.INVALID }), accessibility = true)
        settle()
        assertEquals(listOf("Shortcut Menu"), cell("Calculator").customActions().map { it.label })
    }

    // Compose's testing API, one composition a test (https://developer.android.com/develop/ui/compose/testing).
    @Test
    fun noShortcutMenuOnASuspendedApp() {
        show(state = withApp(suspended(calculator)), accessibility = true)
        settle()
        assertEquals(listOf("Uninstall"), cell("Calculator").customActions().map { it.label })
    }

    @Test
    fun theActionsRunWhatTheMenuRows() {
        show(accessibility = true)
        settle()
        cell("Calculator").run("Uninstall")
        compose.waitForIdle()
        assertEquals(listOf(calculator.packageName), uninstalled)
        cell("Calculator").run("Shortcut Menu")
        compose.waitUntilAtLeastOneExists(hasText("App info"), 5_000)
    }
}
