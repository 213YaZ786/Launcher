package com.yaz.launcher

// Rule 34 (requests.md point 58): no state leaves a screen empty. Launcher's flags that hide something, each combination reachable, walked open,
// hide, remove the reason: something to act on stays shown (content, or an empty view that says why and gives its way out, as the model's
// WorkPausedCard: the empty profile says why and its onClick, Unpause, undoes the reason), and the view comes back when the reason is gone.
// WorkPausedCard.onClick: "getWorkManager().setWorkProfileEnabled(true)", the click that turns the reason off; the helper onClick below is the test's.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/WorkPausedCard.java#onClick
// The setup of the other tests of feature/home (Compose's testing API, https://developer.android.com/develop/ui/compose/testing).
//
// The table (the flag, what shows, the way out):
//  1. a panel open, the edge tabs hidden: the panel's apps and the header's gear; Back, the scrim and Home close it, the tabs come back
//  2. the header shown only with a panel open: its gear opens Settings; at rest the wallpaper's menu answers a long press
//  3. an app's menu open, its dot hidden: the menu's rows; closed, the cell and its dot come back
//  4. apps hidden, every app of the Apps panel hidden: the empty view "No apps" with the Hidden apps button; an app shown again brings the grid back
//  5. a work profile paused: WorkPausedCard with Unpause, also with no other app; Unpause lists its apps
//  6. a private space locked: its "Private" tile unlocks; unlocked with its apps, Lock; unlocked and empty, no header (the model's rule), the
//     panel is the empty view when nothing else is listed
//  7. usage access refused: Recents' title and its Allow button; once granted, the recents
//  8. Recents empty (nothing used, or every recent hidden or removed): the empty view says why; an app used again brings its cell back
//  9. the edge tabs off with a panel's gesture on nothing: the wallpaper's menu gives Wallpaper and Settings, and the panels the layout sets;
//     Apps always keeps a gesture (point 60, PanelGestureTest), so the wallpaper's menu always lists Apps
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.apps.ProfileInfo
import com.yaz.launcher.data.apps.ProfileKind
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.feature.home.AppMarks
import com.yaz.launcher.feature.home.DOT_SCALE_KEY
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.home.PanelLayout
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class NeverEmptyTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // What the screen shows, kept in state so a test changes it as the model does; what each action did.
    private var state by mutableStateOf(Fixtures.full)
    private var marks by mutableStateOf(AppMarks())
    private var layout by mutableStateOf(PanelLayout())
    private var edgeTabs by mutableStateOf(30)
    private val asked = mutableListOf<String>()

    private val calculator get() = Fixtures.apps[0]

    // The model's own answers to the actions that change what is listed: Hide moves the app to the hidden list, a pause or a lock moves the profile
    // (LauncherModel's hide and setWorkProfileEnabled).
    private val actions = HomeActions(
        hide = { entry ->
            state = state.copy(
                apps = state.apps.filter { it.packageName != entry.packageName },
                recents = state.recents.filter { it.packageName != entry.packageName },
                hidden = state.hidden + entry
            )
        },
        removeFromRecents = { entry -> state = state.copy(recents = state.recents.filter { it.packageName != entry.packageName }) },
        setQuiet = { profile, quiet -> state = withQuiet(state, profile, quiet) },
        openHidden = { asked += "hidden" },
        openSettings = { asked += "settings" },
        allowUsage = { asked += "usage" }
    )

    private val everyOther: List<AppEntry> = Fixtures.withUnlockedPrivate.others

    private fun withQuiet(from: LauncherState, profile: ProfileInfo, quiet: Boolean): LauncherState {
        val profiles = from.profiles.map { if (it.serial == profile.serial) it.copy(quiet = quiet) else it }
        val privateLocked = profiles.any { it.kind == ProfileKind.PRIVATE && it.quiet }
        return from.copy(profiles = profiles, others = everyOther.filter { !(privateLocked && it.profile == ProfileKind.PRIVATE) })
    }

    private fun show(initial: Panel, panelLayout: PanelLayout = PanelLayout(), from: LauncherState = Fixtures.full) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        state = from
        layout = panelLayout
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(state, ThemeMode.SYSTEM, actions, initial = initial, layout = layout, marks = marks, edgeTabs = edgeTabs)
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

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun described(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    // A tap on the node, then the clock moves on.
    private fun onClick(node: SemanticsNodeInteraction) {
        node.performClick()
        settle()
    }

    private fun tap(text: String) = onClick(compose.onAllNodes(hasText(text)).onFirst())

    private fun tapDescribed(description: String) = onClick(compose.onAllNodes(hasContentDescription(description) and hasClickAction()).onFirst())

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun openMenuOf(label: String) {
        val action = compose.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
            .first { it.label == "Shortcut Menu" }
        compose.runOnUiThread { action.action() }
        settle()
    }

    // The apps of the Apps panel: a cell carries its name and the long press of the app's menu.
    private fun cells() = compose.onAllNodes(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).fetchSemanticsNodes().size

    private fun tab(name: String) = compose.onAllNodes(hasContentDescription(name) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    private fun gear() = compose.onAllNodes(hasContentDescription("Settings") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    // ---- 1 and 2: a panel open, the edge tabs hidden, the header shown.

    @Test
    fun aPanelOpenHidesTheTabsAndTheHeaderShowsItsGearThenTheHomeComesBack() {
        show(Panel.NONE)
        assertTrue("the tab at rest", tab("Apps"))
        assertFalse("no header at rest", gear())
        assertTrue("the wallpaper's menu is the home's way in", described("Home screen"))

        tapDescribed("Apps")
        assertFalse("the tab leaves with its panel open", tab("Apps"))
        assertTrue("the panel's apps", cells() > 0)
        assertTrue("the header's gear", gear())

        back()
        assertTrue("the tab is back with the home", tab("Apps"))
        assertFalse(gear())
        assertEquals(0, cells())
    }

    @Test
    fun theTabIsThereWithTheEdgeTabsOffAndOpensItsPanel() {
        edgeTabs = 0
        show(Panel.NONE)
        assertTrue(tab("Apps"))
        tapDescribed("Apps")
        assertTrue(cells() > 0)
        back()
        assertTrue(tab("Apps"))
        edgeTabs = 30
    }

    // ---- 3: an app's menu open, its dot hidden.

    @Test
    fun anAppsMenuOpenKeepsItsRowsAndTheDotComesBackWhenItCloses() {
        marks = AppMarks(setOf(DotKey(calculator.packageName, calculator.user)))
        show(Panel.RIGHT)
        fun dotScale() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(DOT_SCALE_KEY), useUnmergedTree = true)
            .fetchSemanticsNodes().single().config[DOT_SCALE_KEY]()
        assertEquals(1f, dotScale(), 0f)

        openMenuOf("Calculator")
        listOf("Activities", "App info", "Hide").forEach { assertTrue("the menu's $it", shown(it)) }
        assertEquals("the dot is hidden under the menu", 0f, dotScale(), 0f)

        tap("App info")
        assertFalse("the menu closed", shown("App info"))
        assertEquals("the dot is back", 1f, dotScale(), 0.001f)
        assertTrue("the cell is back", cells() > 0)
        marks = AppMarks()
    }

    // ---- 4: every app of the Apps panel hidden, on each edge.

    private fun hidingEveryAppGivesTheEmptyViewAndShowingOneBringsTheGridBack(initial: Panel, panelLayout: PanelLayout) {
        val two = Fixtures.noRecents.copy(apps = Fixtures.apps.take(2))
        show(initial, panelLayout, two)
        assertTrue("the two cells", cells() >= 2)
        assertFalse(shown("No apps"))

        two.apps.forEach { app ->
            openMenuOf(app.label)
            tap("Hide")
        }
        assertEquals(0, state.apps.size)
        assertTrue("the empty view says why", shown("No apps") && shown("Every app is hidden"))
        assertTrue("its way out", shown("Hidden apps"))
        tap("Hidden apps")
        assertEquals(listOf("hidden"), asked)
        asked.clear()
        assertTrue("the header's gear stays", gear())

        // The reason is gone: an app shown again (the Hidden apps page unhid it), the grid comes back.
        state = state.copy(apps = listOf(calculator), hidden = state.hidden.filter { it != calculator && it.packageName != calculator.packageName })
        settle()
        assertFalse("the empty view leaves", shown("No apps"))
        assertTrue("the cell is back", cells() >= 1)
    }

    @Test
    fun everyAppHiddenFromTheRightPanelGivesAWayToTheHiddenApps() =
        hidingEveryAppGivesTheEmptyViewAndShowingOneBringsTheGridBack(Panel.RIGHT, PanelLayout())

    @Test
    fun everyAppHiddenFromTheLeftPanelGivesAWayToTheHiddenApps() =
        hidingEveryAppGivesTheEmptyViewAndShowingOneBringsTheGridBack(Panel.LEFT, PanelLayout(left = PanelKind.APPS, right = PanelKind.NONE, bottom = PanelKind.RECENTS))

    @Test
    fun everyAppHiddenFromTheBottomPanelGivesAWayToTheHiddenApps() =
        hidingEveryAppGivesTheEmptyViewAndShowingOneBringsTheGridBack(Panel.BOTTOM, PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.APPS))

    @Test
    fun withNoAppAtAllTheEmptyViewIsItsTitleAlone() {
        show(Panel.RIGHT, from = Fixtures.noRecents.copy(apps = emptyList()))
        assertTrue(shown("No apps"))
        assertFalse(shown("Every app is hidden"))
        assertFalse(shown("Hidden apps"))
        assertTrue("the gear is the way out", gear())
    }

    // ---- 5: a work profile paused.

    @Test
    fun pausingTheWorkAppsGivesTheCardAndUnpauseBringsTheAppsBack() {
        // Few apps, so the work block is in the columns that show (the grid composes only what is in view).
        show(Panel.RIGHT, from = Fixtures.withLockedPrivate)
        assertTrue("the work apps are listed", shown("Work mail"))
        assertFalse(shown("Work apps are paused"))

        tapDescribed("Pause")
        assertTrue("the card says why", shown("Work apps are paused"))
        assertFalse("the apps wait behind it", shown("Work mail"))
        assertTrue("its way out", shown("Unpause"))

        tap("Unpause")
        assertFalse(shown("Work apps are paused"))
        assertTrue("the work apps are back", shown("Work mail"))
    }

    @Test
    fun theWorkCardIsTheWholePanelWhenNoOtherAppIsListed() {
        val paused = withQuiet(Fixtures.withProfiles.copy(apps = emptyList(), others = everyOther), Fixtures.withProfiles.profiles.first { it.kind == ProfileKind.WORK }, true)
        show(Panel.RIGHT, from = paused)
        assertTrue(shown("Work apps are paused"))
        assertFalse("not the empty view: the card is the content", shown("No apps"))
        tap("Unpause")
        assertTrue(shown("Work mail"))
    }

    // ---- 6: a private space locked, unlocked, unlocked and empty.

    @Test
    fun theLockedPrivateTileUnlocksAndLockLocksAgain() {
        show(Panel.RIGHT, from = withQuiet(Fixtures.withUnlockedPrivate, Fixtures.withUnlockedPrivate.profiles.first { it.kind == ProfileKind.PRIVATE }, true))
        assertTrue("the locked header", described("Private, locked."))
        assertFalse(shown("Vault"))

        tapDescribed("Private, locked.")
        assertTrue("its apps once unlocked", shown("Vault"))
        assertTrue("the header says Lock", shown("Lock"))

        tap("Lock")
        assertTrue(described("Private, locked."))
        assertFalse(shown("Vault"))
    }

    @Test
    fun anUnlockedEmptyPrivateSpaceWithNothingElseIsTheEmptyViewNotABlankPanel() {
        val profiles = Fixtures.withProfiles.profiles.filter { it.kind != ProfileKind.WORK }.map { if (it.kind == ProfileKind.PRIVATE) it.copy(quiet = false) else it }
        show(Panel.RIGHT, from = Fixtures.noRecents.copy(apps = emptyList(), profiles = profiles, others = emptyList()))
        assertFalse("no header for an empty unlocked space (the model's rule)", described("Private, unlocked."))
        assertTrue("the empty view", shown("No apps"))
    }

    // ---- 7 and 8: usage access refused, Recents empty.

    @Test
    fun withoutUsageAccessRecentsAsksForItAndOnceGrantedShowsTheRecents() {
        show(Panel.BOTTOM, from = Fixtures.noUsage)
        assertTrue("it says why", shown("Recents needs usage access"))
        assertTrue("its way out", shown("Allow usage access"))
        tap("Allow usage access")
        assertEquals(listOf("usage"), asked)
        asked.clear()

        state = Fixtures.full
        settle()
        assertFalse(shown("Recents needs usage access"))
        assertTrue("the recents", cells() > 0)
    }

    @Test
    fun removingEveryRecentGivesTheEmptyViewAndAnAppUsedAgainBringsItsCellBack() {
        val two = Fixtures.full.copy(recents = Fixtures.apps.take(2))
        show(Panel.BOTTOM, from = two)
        assertTrue(cells() >= 2)

        two.recents.forEach { recent ->
            openMenuOf(recent.label)
            tap("Remove from this list")
        }
        assertEquals(0, state.recents.size)
        assertTrue("the empty view says why", shown("No recent apps") && shown("The apps you open show here"))
        assertTrue("the header's gear stays", gear())

        state = state.copy(recents = listOf(calculator))
        settle()
        assertFalse(shown("No recent apps"))
        assertTrue("the cell is back", cells() >= 1)
    }

    @Test
    fun hidingEveryRecentGivesTheSameEmptyView() {
        show(Panel.BOTTOM, from = Fixtures.full.copy(recents = listOf(calculator)))
        openMenuOf("Calculator")
        tap("Hide")
        assertTrue(shown("No recent apps"))
    }

    // ---- 9: the edge tabs off with a panel's gesture on nothing.

    @Test
    fun withTheEdgeTabsOffAndEveryGestureOnNothingTheWallpaperMenuStillGivesSettings() {
        edgeTabs = 0
        show(Panel.NONE, PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.NONE))
        assertFalse(tab("Apps"))
        val longPress = compose.onNode(hasContentDescription("Home screen")).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnLongClick)
        compose.runOnUiThread { longPress!!.action!!() }
        settle()
        assertTrue("Wallpaper", shown("Wallpaper"))
        assertTrue("Settings, the way to the layout", shown("Settings"))
        assertFalse("no panel on a gesture, none in the menu", shown("Apps"))

        // The reason removed: a gesture on Apps, its tab and its entry in the menu come back.
        back()
        layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.APPS, bottom = PanelKind.NONE)
        settle()
        assertTrue(tab("Apps"))
        edgeTabs = 30
    }
}
