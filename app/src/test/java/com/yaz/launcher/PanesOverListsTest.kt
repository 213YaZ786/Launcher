package com.yaz.launcher

// Rule 36 (requests.md point 61, ui-rules 36): a pane that appears over a list never covers the list's own controls, measured at each frame of its
// opening, the list at rest and scrolled, on every page that has it. In Launcher the pane is the panel header, drawn over the scrim and under the
// panels (HomeScreen.kt), and the lists are the Apps panel (the private space's tile, header, gear and Install, the paused work card's Unpause, the
// first app cell), Recents (its apps, its Allow usage access) and Settings' first page, Hidden apps and Activities, laid on the kit's frame. Each panel
// opens by a held drag (HomeGestureTest's touch: down, then moves, the finger kept on the screen) stopped at 0.1 to 1.0 of its travel, the fraction read
// from where the panel's first control is; at each frame the header's bounds, in dp as BoundsAssertions' getBoundsInRoot gives them, are set against the
// bounds of every control with a click action that is not the header's own, and none may share an area with the header. A list scrolled puts its cells
// where the header is only if they pass under it: then the tap at the overlap's centre must reach the list's cell, never the header's gear.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
// not ported: getUnclippedBoundsInRoot, withUnclippedBoundsInRoot (the clipped bounds are what a tap can reach; the unclipped left of a panel off the
// screen is read through layoutInfo.coordinates in PanelRig.position), getAlignmentLinePosition, getFirstLinkBounds, withDensity, withTouchBoundsInRoot,
// resolveEffectiveTolerance, isWithinTolerance, assertIsEqualTo, assertIsAtLeast and the assertWidth, assertHeight, assertTouch and assertPosition
// helpers (platform: this test reads the bounds itself, in the one report)
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.home.PanelLayout
import com.yaz.launcher.ui.theme.AppTheme
import org.koin.android.ext.koin.androidContext
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal typealias ComposeRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/** One panel of the home, the way it is opened and what it holds. */
internal data class Edge(
    val name: String,
    val panel: Panel,
    val state: LauncherState,
    val layout: PanelLayout
)

/** The phone of the suite and its tablet (LauncherScreenshotTest's, EdgeGutterBehaviourTest's). */
internal val phone = "w411dp-h914dp-420dpi"
internal val tablet = "w1280dp-h800dp-320dpi"

/**
 * The home drawn through its own root, a panel opened by a held finger and read in its semantics tree, as HomeGestureTest draws and drags it.
 * The panel's place is read from its first control: [rest] is where that control sits with the panel open, its travel is the screen's under the header
 * (the bottom panel) or the panel's width (a side one: HomeContent's sideWidth, 12 dp less than the screen, 420 dp at most).
 */
internal class PanelRig(val compose: ComposeRule) {

    private var pictures = 0
    var settingsTaps = 0
    val opened = mutableListOf<String>()

    // The activity keeps the saved state of the screen drawn before: a key per picture gives each its own.
    fun show(edge: Edge, initial: Panel, qualifiers: String = phone, edgeTabs: Int = 0, layout: PanelLayout = edge.layout, state: LauncherState = edge.state) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        val picture = pictures++
        val actions = HomeActions(openSettings = { settingsTaps++ }, openPackage = { opened += it }, launch = { opened += it.packageName })
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            key(picture) { HomeContent(state, ThemeMode.SYSTEM, actions, initial = initial, layout = layout, edgeTabs = edgeTabs) }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    fun root(): SemanticsNode = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first()

    // BoundsAssertions' getBoundsInRoot, on a node already fetched: the bounds of its layout as clipped to the root, in dp.
    fun SemanticsNode.getBoundsInRoot(): DpRect {
        return with(layoutInfo.density) {
            boundsInRoot.let {
                DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp())
            }
        }
    }

    fun nameOf(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            ?: "unnamed"

    /** The gear of the header: the topmost node described Settings with a click (the panel's own Settings app sits lower). */
    fun gear(): SemanticsNode? =
        compose.onAllNodes(hasContentDescription("Settings") and hasClickAction()).fetchSemanticsNodes().minByOrNull { it.boundsInRoot.top }

    /** The header: the first ancestor of the gear as wide as the window (the column of PanelHeader), its height; null while no panel shows it. */
    fun header(): Pair<Any, Float>? {
        val gear = gear() ?: return null
        val width = root().layoutInfo.width
        var info: androidx.compose.ui.layout.LayoutInfo? = gear.layoutInfo
        while (info != null && info.width < width) info = info.parentInfo
        return info?.let { it to it.height.toFloat() }
    }

    private fun insideHeader(node: SemanticsNode, header: Any): Boolean {
        var info: androidx.compose.ui.layout.LayoutInfo? = node.layoutInfo
        while (info != null) {
            if (info === header) return true
            info = info.parentInfo
        }
        return false
    }

    /** The controls of the window that are not the header's own: every node of the main root with a click action. */
    fun controls(): List<SemanticsNode> {
        val main = root()
        val header = header()?.first
        return compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.root == main.root && (header == null || !insideHeader(it, header)) }
    }

    /** A control that the header's area covers: both bounds share an area of more than half a pixel each way. */
    fun covered(taller: Float = 1f): List<String> {
        val bar = header() ?: return listOf("no header shown")
        val area = Rect(0f, 0f, root().layoutInfo.width.toFloat(), bar.second * taller)
        return controls().mapNotNull { node ->
            val b = node.boundsInRoot
            val width = minOf(b.right, area.right) - maxOf(b.left, area.left)
            val height = minOf(b.bottom, area.bottom) - maxOf(b.top, area.top)
            if (width > 0.5f && height > 0.5f) "'${nameOf(node)}' ${node.getBoundsInRoot()} under the header ${DpRect(0.dp, 0.dp, with(node.layoutInfo.density) { area.right.toDp() }, with(node.layoutInfo.density) { area.bottom.toDp() })}" else null
        }
    }

    /** The unclipped place of a node in its root, in px. */
    fun position(node: SemanticsNode): Offset = node.layoutInfo.coordinates.positionInRoot()

    /** The first control of the open panel, by name: the nearest to the header's bottom left, then its name for [find]. */
    fun firstControl(): String? {
        val bar = header()?.second ?: 0f
        return controls().filter { nameOf(it) != "unnamed" && it.boundsInRoot.top >= bar - 1f }
            .minWithOrNull(compareBy({ it.boundsInRoot.top.toInt() / 8 }, { it.boundsInRoot.left }))?.let { nameOf(it) }
    }

    fun find(name: String): SemanticsNode? =
        compose.onAllNodes((hasContentDescription(name) or hasText(name)) and hasClickAction()).fetchSemanticsNodes().firstOrNull()

    private val vertical = { edge: Edge -> edge.panel == Panel.BOTTOM }

    /** Where the first control of [edge] sits with the panel open, in px along its axis. */
    fun rest(edge: Edge, name: String): Float? = find(name)?.let { if (vertical(edge)) position(it).y else position(it).x }

    /** The travel of [edge] in px: the screen under the header, or the panel's width. */
    fun travel(edge: Edge, headerPx: Float): Float {
        val width = root().layoutInfo.width.toFloat()
        val height = root().layoutInfo.height.toFloat()
        val density = compose.activity.resources.displayMetrics.density
        return if (vertical(edge)) height - headerPx else minOf(width - 12f * density, 420f * density)
    }

    /** The share of its travel the panel has come out: 0 closed (no node of it), 1 open. */
    fun fraction(edge: Edge, name: String, rest: Float, travel: Float): Float {
        val node = find(name) ?: return 0f
        val now = if (vertical(edge)) position(node).y else position(node).x
        val sign = if (edge.panel == Panel.LEFT) -1f else 1f
        val closed = rest + sign * travel
        return ((now - closed) / (rest - closed)).coerceIn(0f, 1f)
    }

    // The finger: the way it goes to open the panel, +1 or -1 on x, y.
    private fun direction(edge: Edge): Offset = when (edge.panel) {
        Panel.BOTTOM -> Offset(0f, -1f)
        Panel.RIGHT -> Offset(-1f, 0f)
        else -> Offset(1f, 0f)
    }

    private fun start(edge: Edge, opening: Boolean): Offset {
        val width = root().layoutInfo.width.toFloat()
        val height = root().layoutInfo.height.toFloat()
        return when (edge.panel) {
            Panel.BOTTOM -> Offset(width / 2f, if (opening) height * 0.93f else height * 0.5f)
            Panel.RIGHT -> Offset(if (opening) width * 0.92f else width * 0.3f, height * 0.5f)
            else -> Offset(if (opening) width * 0.08f else width * 0.7f, height * 0.5f)
        }
    }

    /** The finger goes down at the panel's edge (or on it when it is open) and stays. */
    fun down(edge: Edge, opening: Boolean) {
        val at = start(edge, opening)
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { down(at) }
        compose.waitForIdle()
    }

    /** The finger moves [px] more towards opening the panel (a negative one closes it) and stays. */
    fun move(edge: Edge, px: Float) {
        val way = direction(edge) * px
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { moveBy(way) }
        compose.waitForIdle()
    }

    fun up() {
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { up() }
        compose.waitForIdle()
    }

    /** The finger moves by steps of 6 dp until the panel has come out [target] of its travel (opening) or gone back to it (closing). */
    fun holdAt(
        edge: Edge, name: String, rest: Float, travel: Float, target: Float, opening: Boolean,
        steps: MutableList<Float>? = null, first: Boolean = false
    ): Pair<Float, Float> {
        val step = 6f * compose.activity.resources.displayMetrics.density
        var moved = 0f
        var now = fraction(edge, name, rest, travel)
        var guard = 0
        // A list scrolled before a closing drag brings its first control back into view as the drag scrolls it: [first] goes on until it is there.
        var seen = !first || find(name) != null
        while (guard++ < 800 && (!seen || (if (opening) now < target - 0.004f else now > target + 0.004f))) {
            val by = if (opening) step else -step
            move(edge, by)
            moved += by
            steps?.add(by)
            now = fraction(edge, name, rest, travel)
            if (!seen && find(name) != null) seen = true
        }
        return now to moved
    }

    /** The scroll of the open list along its axis, in px (a scrolled list is a non-zero one). */
    fun scrolled(): Float {
        val nodes = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        val node = nodes.firstOrNull() ?: return 0f
        return (node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange))
            ?.value?.invoke() ?: 0f
    }

    fun scrollTo(index: Int) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(index)
        compose.waitForIdle()
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class PanesOverListsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // What each check found, all given together by [report].
    private val failures = mutableListOf<String>()

    @After
    fun noOneFinger() {
        compose.mainClock.autoAdvance = true
    }

    private fun report() {
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private val appsBottom = Edge("apps at the bottom", Panel.BOTTOM, Fixtures.withInstallCell, PanelLayout(PanelKind.NONE, PanelKind.NONE, PanelKind.APPS))
    private val appsRight = Edge("apps on the right", Panel.RIGHT, Fixtures.withInstallCell, PanelLayout(PanelKind.NONE, PanelKind.APPS, PanelKind.NONE))
    private val appsLeft = Edge("apps on the left", Panel.LEFT, Fixtures.withInstallCell, PanelLayout(PanelKind.APPS, PanelKind.NONE, PanelKind.NONE))
    private val recentsBottom = Edge("recents at the bottom", Panel.BOTTOM, Fixtures.full, PanelLayout(PanelKind.NONE, PanelKind.NONE, PanelKind.RECENTS))
    private val recentsRight = Edge("recents on the right", Panel.RIGHT, Fixtures.full, PanelLayout(PanelKind.NONE, PanelKind.RECENTS, PanelKind.NONE))
    private val recentsAllowBottom = Edge("recents without usage access at the bottom", Panel.BOTTOM, Fixtures.noUsage, PanelLayout(PanelKind.NONE, PanelKind.NONE, PanelKind.RECENTS))
    private val recentsAllowLeft = Edge("recents without usage access on the left", Panel.LEFT, Fixtures.noUsage, PanelLayout(PanelKind.RECENTS, PanelKind.NONE, PanelKind.NONE))

    // The controls the brief names, found by their words in the panel at rest: each must exist (a check that finds nothing could be one that sees nothing).
    private val named = mapOf(
        appsBottom.name to listOf("Unpause", "Install apps to Private Space", "Private Space Settings", "Private, unlocked."),
        appsRight.name to listOf("Unpause", "Install apps to Private Space", "Private Space Settings", "Private, unlocked."),
        appsLeft.name to listOf("Unpause", "Install apps to Private Space", "Private Space Settings", "Private, unlocked."),
        recentsAllowBottom.name to listOf("Allow usage access"),
        recentsAllowLeft.name to listOf("Allow usage access")
    )

    // The panel opened by a held finger, at 0.1 to 1.0 of its travel: at each frame no control sits under the header.
    private fun opening(edge: Edge, qualifiers: String = phone) {
        val rig = PanelRig(compose)
        rig.show(edge, edge.panel, qualifiers)
        val name = rig.firstControl() ?: run { failures += "${edge.name}: no first control found at rest"; return }
        val rest = rig.rest(edge, name) ?: run { failures += "${edge.name}: '$name' not found at rest"; return }
        val headerPx = rig.header()?.second ?: run { failures += "${edge.name}: no header at rest"; return }
        val travel = rig.travel(edge, headerPx)
        println("${edge.name} ($qualifiers): first control '$name' at rest $rest, header $headerPx px, travel $travel px")
        named[edge.name].orEmpty().forEach { word -> if (rig.find(word) == null) failures += "${edge.name}: '$word' not found at rest" }
        rig.covered().forEach { failures += "${edge.name}, open: $it" }
        // The panel again, closed, then pulled out.
        rig.show(edge, Panel.NONE, qualifiers)
        rig.down(edge, opening = true)
        var seen = 0
        (1..10).forEach { tenth ->
            val (now, moved) = rig.holdAt(edge, name, rest, travel, tenth / 10f, opening = true)
            // The drag follows the finger after the touch slop: the first frames are the panel's own start.
            if (rig.header() == null) {
                if (now > 0f) failures += "${edge.name} at $now: the panel shows and the header does not"
                return@forEach
            }
            seen++
            println("  ${edge.name}: finger $moved px, panel at $now, ${rig.controls().size} controls")
            rig.covered().forEach { failures += "${edge.name}, panel at $now: $it" }
        }
        rig.up()
        assertTrue("${edge.name}: no frame with the header shown", seen > 0)
        report()
    }

    // The control: a header half as tall again as it is would cover the first row, and the check says so (a check that finds nothing could be one
    // that sees nothing); its bounds are read as BoundsAssertions' getBoundsInRoot reads them.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
    @Test
    fun aHeaderTallerThanItIsWouldBeCaught() {
        val rig = PanelRig(compose)
        rig.show(appsBottom, Panel.BOTTOM)
        assertTrue(rig.covered().isEmpty())
        assertTrue("a taller header covers no control", rig.covered(taller = 1.6f).isNotEmpty())
    }

    @Test fun appsAtTheBottomKeepsItsControlsFromTheHeaderWhileOpening() = opening(appsBottom)

    @Test fun appsOnTheRightKeepsItsControlsFromTheHeaderWhileOpening() = opening(appsRight)

    @Test fun appsOnTheLeftKeepsItsControlsFromTheHeaderWhileOpening() = opening(appsLeft)

    @Test fun recentsAtTheBottomKeepsItsControlsFromTheHeaderWhileOpening() = opening(recentsBottom)

    @Test fun recentsOnTheRightKeepsItsControlsFromTheHeaderWhileOpening() = opening(recentsRight)

    @Test fun recentsAllowAtTheBottomKeepsItsControlsFromTheHeaderWhileOpening() = opening(recentsAllowBottom)

    @Test fun recentsAllowOnTheLeftKeepsItsControlsFromTheHeaderWhileOpening() = opening(recentsAllowLeft)

    @Test fun appsAtTheBottomOnATabletKeepsItsControlsFromTheHeaderWhileOpening() = opening(appsBottom, tablet)

    // The list scrolled, the panel open: a cell passes under the header only where the header is under the panel, so nothing of the list is covered.
    // Where a cell does reach the header's bounds, a tap at the middle of the overlap goes to the cell, never to the header's gear.
    private fun scrolledList(edge: Edge, state: LauncherState = edge.state) {
        val rig = PanelRig(compose)
        rig.show(edge, edge.panel, state = state)
        rig.covered().forEach { failures += "${edge.name}, at rest: $it" }
        listOf(4, 12, 24, 38).forEach { index ->
            rig.scrollTo(index)
            println("${edge.name}: scrolled to $index, ${rig.scrolled()} px")
            rig.covered().forEach { failures += "${edge.name}, scrolled to $index: $it" }
        }
        assertTrue("${edge.name}: the list never scrolled", rig.scrolled() > 0f)
        report()
    }

    @Test fun appsAtTheBottomScrolledKeepsItsControlsFromTheHeader() = scrolledList(appsBottom, Fixtures.full)

    @Test fun appsOnTheRightScrolledKeepsItsControlsFromTheHeader() = scrolledList(appsRight, Fixtures.full)

    @Test fun appsOnTheLeftScrolledKeepsItsControlsFromTheHeader() = scrolledList(appsLeft, Fixtures.full)
}

// The pages on the kit's frame: Settings' first page, Hidden apps and Activities, drawn through their own roots as EdgeGutterBehaviourTest draws them
// (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot).
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class PanesOverKitListsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @org.junit.Before
    fun startKoinOnce() {
        org.koin.core.context.startKoin {
            androidContext(compose.activity.applicationContext)
            modules(com.yaz.launcher.di.appModule)
        }
    }

    @After
    fun stopKoinAgain() {
        org.koin.core.context.stopKoin()
    }

    private var pictures = 0

    private fun frame(qualifiers: String, body: @androidx.compose.runtime.Composable () -> Unit) {
        val store: com.yaz.launcher.data.settings.SettingsStore = org.koin.core.context.GlobalContext.get().get()
        store.update { it.copy(themeMode = ThemeMode.LIGHT) }
        RuntimeEnvironment.setQualifiers(qualifiers)
        val picture = pictures++
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                val settings by store.settings.collectAsState()
                AppTheme(darkTheme = false, dynamicColor = false, pureBlack = settings.pureBlack, textScale = 1f) {
                    val look = com.yaz.launcher.ui.glass.rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
                    CompositionLocalProvider(
                        com.yaz.launcher.ui.glass.LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground
                    ) {
                        Box(Modifier.fillMaxSize()) { key(picture) { body() } }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // BoundsAssertions' getBoundsInRoot, on a node already fetched: the bounds of its layout as clipped to the root, in dp.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
    private fun SemanticsNode.getBoundsInRoot(): DpRect {
        return with(layoutInfo.density) {
            boundsInRoot.let {
                DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp())
            }
        }
    }

    private fun nameOf(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            ?: "unnamed"

    private fun main(): SemanticsNode = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first()

    // The header of the kit's frame (FloatingFrame): the node the header's drag drives, as wide as the window, at its top and a part of its height.
    private fun header(): SemanticsNode? {
        val root = main()
        return compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().filter {
            it.root == root.root && it.boundsInRoot.top <= 0.5f && it.boundsInRoot.width >= root.boundsInRoot.width - 1f &&
                it.boundsInRoot.height < root.boundsInRoot.height / 3f
        }.minByOrNull { it.boundsInRoot.height }
    }

    // Only what the window shows: a control clipped out whole has empty bounds, at 0. https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
    private fun clicks(): List<SemanticsNode> {
        val root = main()
        return compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.root == root.root && !it.boundsInRoot.isEmpty }
    }

    // A page at rest: no control starts above the header's bottom or sits under it. Scrolled to its last row: the header holds no control (a title
    // only), so no tap of the header is taken from a cell that passes under it. The bounds are read as getBoundsInRoot reads them.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
    private fun page(state: String, qualifiers: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        frame(qualifiers) { SettingsWindow { content() } }
        val failures = mutableListOf<String>()
        val bar = header()
        if (bar == null) {
            failures += "$state: no header found"
        } else {
            val bottom = bar.boundsInRoot.bottom
            println("kit $state: header ${bar.getBoundsInRoot()}, ${clicks().size} controls")
            clicks().filter { it.boundsInRoot.top < bottom - 0.5f }
                .forEach { failures += "$state, at rest: '${nameOf(it)}' ${it.getBoundsInRoot()} reaches the header, whose bottom is ${bar.getBoundsInRoot().bottom}" }
            val list = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().filter { it.root == main().root && it !== bar }.maxByOrNull { it.boundsInRoot.height }
            if (list != null && list.config.contains(SemanticsActions.ScrollToIndex)) {
                val rows = list.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount ?: 0
                list.config[SemanticsActions.ScrollToIndex].action?.invoke(maxOf(rows, 2) - 1)
                compose.waitForIdle()
                val again = header()
                val under = clicks().filter { again != null && it.boundsInRoot.top < again.boundsInRoot.bottom }
                println("kit $state: scrolled to row ${maxOf(rows, 2) - 1}, ${clicks().size} controls, ${under.size} under the header")
                if (again == null) failures += "$state, scrolled: no header found"
                else {
                    // Every node below the header's own: a click it holds would take the tap of a cell that passes under it.
                    val own = generateSequence(listOf(again)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten()
                        .filter { it.config.contains(SemanticsActions.OnClick) }.toList()
                    own.forEach { failures += "$state, scrolled: the header holds a control '${nameOf(it)}' over the list" }
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private val hiddenArgs = Fixtures.withHidden.apps.take(3).mapTo(HashSet()) { it.packageName }

    @Test fun settingsFirstPageKeepsItsRowsFromTheHeader() = page("settings", phone) { SettingsApp() }

    @Test fun settingsFirstPageOnAShortWindowKeepsItsRowsFromTheHeader() = page("settings, short", "w411dp-h240dp-420dpi") { SettingsApp() }

    @Test fun hiddenAppsKeepsItsRowsFromTheHeader() = page(
        "hidden apps", phone
    ) { com.yaz.launcher.feature.hidden.HiddenAppsContent(Fixtures.withHidden, hiddenArgs, hasSecureKeyguard = true, listener = com.yaz.launcher.feature.home.NoTrustListener) }

    @Test fun activitiesKeepsItsRowsFromTheHeader() {
        val pkg = "com.example.tools"
        val activities = (1..14).map {
            com.yaz.launcher.data.apps.ActivityModel("Activity$it", pkg, "$pkg.Activity$it", "Activity number $it of the tools", exported = true, enabled = true, permission = null)
        }
        page("activities", phone) {
            com.yaz.launcher.feature.activities.ActivitiesScreen(pkg, read = { _, _ -> com.yaz.launcher.feature.activities.Loaded("Tools", activities) })
        }
    }
}
