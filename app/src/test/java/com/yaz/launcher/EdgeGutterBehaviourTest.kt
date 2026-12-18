package com.yaz.launcher

// Rule 33 (requests.md point 57): nothing tappable nearer to a window edge than the page gutter, both sides, whatever the optional side elements
// (Left-handed, the edge tabs, a side panel narrower than the screen) and at the first frame as well as settled. Dialer's EdgeGutterBehaviourTest,
// translated to Launcher's own roots: the frame is LauncherScreenshotTest's showApp (the theme, text size, pure black, glass and Left-handed read from
// the SettingsStore), each screen is the app's own composable (HomeContent over fixed apps, Settings, Hidden apps, Activities and the guide through
// SettingsActivity's root). Every node with a click action at least 40 % as wide as the window must keep PageGutter (half a dp of tolerance) from both
// edges; the panel header's gear, a small target, is read by its name. Bounds are the node's unclipped ones (a capsule cut by the window would read as
// touching it), as androidx's getUnclippedBoundsInRoot; the report gives them in dp as getBoundsInRoot does.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/EdgeGutterBehaviourTest.kt
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
// One exemption, Dialer's: a node whose middle lies outside the window (a panel laid out beside the shown one).
// not ported: Dialer's tabs, contacts, number page, helplines, call statistics and dialpad screens (Dialer's own), assertLeftPositionInRootIsEqualTo and
// the other assert helpers of BoundsAssertions (this test reads the edges itself)
// not ported: a grid cell of the Apps panel and of Recents (platform: the cell is the tap slice of its column, 1/3 or less of the window, its icon
// drawn in the middle of it; no capsule or row touches an edge there)
import android.app.Application
import android.os.Process
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.ActivityModel
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.notify.NotificationKeyData
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.activities.ActivitiesScreen
import com.yaz.launcher.feature.activities.Loaded
import com.yaz.launcher.feature.hidden.HiddenAppsContent
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.HomeActions
import com.yaz.launcher.feature.home.HomeContent
import com.yaz.launcher.feature.home.LocalShowLabels
import com.yaz.launcher.feature.home.NoTrustListener
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.home.PanelLayout
import com.yaz.launcher.feature.settings.DotsSummary
import com.yaz.launcher.feature.setup.GuideContent
import com.yaz.launcher.feature.setup.guideTiles
import com.yaz.launcher.ui.component.LocalLeftHanded
import com.yaz.launcher.ui.component.PageGutter
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import com.yaz.launcher.ui.theme.AppTheme
import com.yaz.launcher.ui.theme.TEXT_SCALES
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTelephony

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class EdgeGutterBehaviourTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    // NotificationDots is the process's own: the header's counts are emptied after each test.
    @After
    fun stopKoinAgain() {
        stopKoin()
        NotificationDots.onNotificationFullRefresh(emptyList())
    }

    // The phone, the narrowest phone of the suite and the tablet of LauncherScreenshotTest.
    private val widths = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "narrow" to "w360dp-h760dp-xhdpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    // What each check found, all given together by [report].
    private val failures = mutableListOf<String>()

    // The activity keeps the saved state of the screen drawn before: a key per frame gives each its own.
    private var pictures = 0

    // BoundsAssertions' getBoundsInRoot, on a node already fetched: the bounds of its layout as clipped to the root, in dp.
    private fun SemanticsNode.getBoundsInRoot(): DpRect {
        return with(layoutInfo.density) {
            boundsInRoot.let {
                DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp())
            }
        }
    }

    // The unclipped left and right of a node in its root (getUnclippedBoundsInRoot's).
    private fun edges(node: SemanticsNode): Pair<Float, Float> {
        val left = node.layoutInfo.coordinates.positionInRoot().x
        return left to left + node.layoutInfo.coordinates.size.width
    }

    // The activity's own root: the edge tabs and the menus are dialog windows with roots of their own.
    private fun mainRoot(): SemanticsNode = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first()

    private fun nameOf(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            ?: "unnamed"

    // The frame of LauncherScreenshotTest's showApp: MainActivity's and SettingsActivity's AppSurface, its look read from the store.
    private fun frame(leftHanded: Boolean, body: @Composable () -> Unit) {
        val store: SettingsStore = GlobalContext.get().get()
        store.update { it.copy(themeMode = ThemeMode.LIGHT, leftHanded = leftHanded) }
        val picture = pictures++
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                val settings by store.settings.collectAsState()
                AppTheme(
                    darkTheme = false,
                    dynamicColor = false,
                    pureBlack = settings.pureBlack,
                    textScale = settings.textScale.takeIf { it in TEXT_SCALES } ?: 1f
                ) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides settings.leftHanded,
                        LocalShowLabels provides settings.drawerShowLabels
                    ) {
                        Box(Modifier.fillMaxSize()) { key(picture) { body() } }
                    }
                }
            }
        }
    }

    // Every node with a click action at least [share] as wide as the window keeps PageGutter from both edges (Dialer's assertGutters).
    private fun assertGutters(state: String, expectAny: Boolean, share: Float = 0.4f, only: SemanticsMatcher? = null) {
        val root = mainRoot()
        val rootWidth = edges(root).second
        val density = compose.activity.resources.displayMetrics.density
        val gutterPx = PageGutter.value * density
        val half = 0.5f * density
        val wide = compose.onAllNodes(
            SemanticsMatcher("a click at least $share of the window") { node ->
                // Exempt: a node whose middle is outside the window, or in the window of a dialog (the tabs and the menus have roots of their own).
                node.root == root.root && node.config.getOrNull(SemanticsActions.OnClick) != null && (only?.matches(node) ?: true) && edges(node).let {
                    it.second - it.first >= share * rootWidth && (it.first + it.second) / 2f in 0f..rootWidth
                }
            }
        ).fetchSemanticsNodes()
        if (wide.isEmpty()) {
            if (expectAny) failures += "$state: no wide clickable found"
            return
        }
        val worst = wide.minBy { node -> edges(node).let { minOf(it.first, rootWidth - it.second) } }
        val nearest = edges(worst).let { minOf(it.first, rootWidth - it.second) }
        println("gutter: $state: ${wide.size} nodes, nearest '${nameOf(worst)}' ${nearest / density} dp")
        if (nearest < gutterPx - half) {
            failures += "$state: '${nameOf(worst)}' is ${nearest / density} dp from the window, bounds ${worst.getBoundsInRoot()}, gutter ${PageGutter.value} dp"
        }
    }

    // The header's gear is small: read by its name, the topmost node described Settings (the panel's own Settings app sits lower), at both edges.
    private fun assertGear(state: String) {
        val root = mainRoot()
        val rootWidth = edges(root).second
        val density = compose.activity.resources.displayMetrics.density
        val gutterPx = PageGutter.value * density
        val gear = compose.onAllNodes(hasContentDescription("Settings") and hasClickAction()).fetchSemanticsNodes().minByOrNull { it.boundsInRoot.top }
        if (gear == null) {
            failures += "$state: no gear found"
            return
        }
        val (left, right) = edges(gear)
        val nearest = minOf(left, rootWidth - right)
        println("gutter: $state: the gear ${nearest / density} dp")
        if (nearest < gutterPx - 0.5f * density) {
            failures += "$state: the gear is ${nearest / density} dp from the window, bounds ${gear.getBoundsInRoot()}, gutter ${PageGutter.value} dp"
        }
    }

    // One screen at every width, drawn through its own root: the first frame, then settled (the clock held, a second passed), then after [interact].
    private fun check(
        state: String,
        leftHanded: Boolean = false,
        expectAny: Boolean = false,
        gear: Boolean = false,
        share: Float = 0.4f,
        interact: (() -> Unit)? = null,
        body: @Composable () -> Unit
    ) {
        widths.forEach { (name, qualifiers) ->
            RuntimeEnvironment.setQualifiers(qualifiers)
            compose.mainClock.autoAdvance = false
            frame(leftHanded, body)
            val where = "$state, ${if (leftHanded) "left-handed, " else ""}$name"
            // On the tablet the tiles and chips are a small part of the window's width: something wide is expected on the phones only.
            val expected = expectAny && name != "tablet"
            assertGutters("$where, first frame", expected, share)
            if (gear) assertGear("$where, first frame")
            compose.mainClock.advanceTimeBy(1_000)
            assertGutters("$where, settled", expected, share)
            if (gear) assertGear("$where, settled")
            if (interact != null) {
                interact()
                compose.mainClock.advanceTimeBy(1_000)
                assertGutters("$where, after the tap", expected, share)
            }
        }
    }

    private fun report() {
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // A tile found by its name and acted on through its own OnClick action (LauncherScreenshotTest's act).
    private fun act(text: String) {
        compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    }

    // The header's capsules: a missed call and unread messages, as LauncherScreenshotTest's headerData sets them.
    private fun withCounts() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(TelecomManager::class.java)).setDefaultDialerPackage("com.yaz.dialer")
        ShadowTelephony.ShadowSms.setDefaultSmsPackage("com.yaz.sms")
        NotificationDots.onNotificationPosted(DotKey("com.yaz.dialer", Process.myUserHandle()), NotificationKeyData("missed", 2))
        NotificationDots.onNotificationPosted(DotKey("com.yaz.sms", Process.myUserHandle()), NotificationKeyData("unread", 5))
    }

    private val appsFromTheBottom = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.APPS)
    private val appsOnTheLeft = PanelLayout(left = PanelKind.APPS, right = PanelKind.NONE, bottom = PanelKind.RECENTS)
    private val recentsOnTheRight = PanelLayout(left = PanelKind.NONE, right = PanelKind.RECENTS, bottom = PanelKind.APPS)

    // The control: a row 4 dp from each edge is caught (a check that finds nothing could be one that sees nothing), drawn as Dialer's firstFrame
    // draws a screen and read by its assertGutters, the failures it records counted.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/EdgeGutterBehaviourTest.kt
    @Test
    fun aRowNearTheEdgeIsCaught() {
        check("a row at 4 dp") {
            Box(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                Box(Modifier.fillMaxWidth().height(64.dp).clickable { })
            }
        }
        // Three widths, the first frame and settled: six sightings, each at about 4 dp (the pixel grid rounds it).
        assertTrue(failures.joinToString("\n"), failures.size == 6 && failures.all { "is 4." in it && "dp from the window" in it })
        failures.clear()
    }

    // ---- The home and its panels, header included (the chips and the gear, Left-handed on and off).

    private fun panel(state: String, initial: Panel, layout: PanelLayout, launcher: com.yaz.launcher.data.apps.LauncherState = Fixtures.withProfiles, edgeTabs: Int = 30) {
        withCounts()
        listOf(false, true).forEach { leftHanded ->
            check(state, leftHanded = leftHanded, expectAny = true, gear = true) {
                HomeContent(launcher, ThemeMode.SYSTEM, HomeActions(), initial = initial, layout = layout, edgeTabs = edgeTabs)
            }
        }
        report()
    }

    @Test
    fun theAppsPanelFromTheBottomKeepsTheGutter() = panel("apps panel at the bottom", Panel.BOTTOM, appsFromTheBottom)

    @Test
    fun theAppsPanelFromTheBottomWithTheEdgeTabsOffKeepsTheGutter() = panel("apps panel at the bottom, edge tabs off", Panel.BOTTOM, appsFromTheBottom, edgeTabs = 0)

    @Test
    fun theAppsPanelOnTheRightKeepsTheGutter() = panel("apps panel on the right", Panel.RIGHT, PanelLayout())

    @Test
    fun theAppsPanelOnTheRightWithTheEdgeTabsOffKeepsTheGutter() = panel("apps panel on the right, edge tabs off", Panel.RIGHT, PanelLayout(), edgeTabs = 0)

    @Test
    fun theAppsPanelOnTheLeftKeepsTheGutter() = panel("apps panel on the left", Panel.LEFT, appsOnTheLeft)

    @Test
    fun theAppsPanelOnTheLeftWithTheEdgeTabsOffKeepsTheGutter() = panel("apps panel on the left, edge tabs off", Panel.LEFT, appsOnTheLeft, edgeTabs = 0)

    @Test
    fun recentsFromTheBottomKeepsTheGutter() = panel("recents at the bottom", Panel.BOTTOM, PanelLayout())

    @Test
    fun recentsOnTheRightKeepsTheGutter() = panel("recents on the right", Panel.RIGHT, recentsOnTheRight)

    @Test
    fun recentsWithoutUsageAccessKeepsTheGutter() = panel("recents without usage access", Panel.BOTTOM, PanelLayout(), Fixtures.noUsage)

    @Test
    fun anEmptyRecentsPanelKeepsTheGutter() = panel("recents, nothing yet", Panel.BOTTOM, PanelLayout(), Fixtures.noRecents)

    @Test
    fun theAppsPanelWithEveryAppHiddenKeepsTheGutter() =
        panel("apps panel, every app hidden", Panel.RIGHT, PanelLayout(), Fixtures.noRecents.copy(apps = emptyList(), hidden = Fixtures.apps.take(2)))

    // The home at rest: the edge tabs shown and off, nothing wide to tap (the wallpaper only answers a long press).
    @Test
    fun theHomeAtRestKeepsTheGutterWithAndWithoutTheEdgeTabs() {
        listOf(30, 0).forEach { tabs ->
            check("home at rest, edge tabs $tabs") {
                HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), layout = PanelLayout(left = PanelKind.APPS, right = PanelKind.RECENTS), edgeTabs = tabs)
            }
        }
        report()
    }

    // ---- Settings: its first page, a section opened, then Hidden apps, Activities and the guide.

    @Test
    fun settingsFirstPageKeepsTheGutter() {
        listOf(false, true).forEach { leftHanded ->
            check("settings, first page", leftHanded = leftHanded, expectAny = true, share = 0.15f) { SettingsWindow { SettingsApp() } }
        }
        report()
    }

    @Test
    fun aSettingsSectionKeepsTheGutter() {
        listOf("Appearance", "Layout", "About").forEach { section ->
            listOf(false, true).forEach { leftHanded ->
                check("settings, $section", leftHanded = leftHanded, expectAny = true, share = 0.15f, interact = { act(section) }) { SettingsWindow { SettingsApp() } }
            }
        }
        report()
    }

    @Test
    fun hiddenAppsKeepsTheGutter() {
        // A row only switches: its switches are the taps, a small part of the window's width.
        check("hidden apps", expectAny = true, share = 0.1f) {
            SettingsWindow {
                HiddenAppsContent(Fixtures.withHidden, Fixtures.withHidden.apps.take(3).mapTo(HashSet()) { it.packageName }, hasSecureKeyguard = true, listener = NoTrustListener)
            }
        }
        report()
    }

    @Test
    fun activitiesKeepsTheGutter() {
        val pkg = "com.example.tools"
        val activities = listOf(
            ActivityModel("MainActivity", pkg, "$pkg.MainActivity", "Tools", exported = true, enabled = true, permission = null),
            ActivityModel("settings.AdvancedNetworkDiagnosticsAndCertificateInspectorActivity", pkg, "$pkg.settings.Advanced", "Advanced network diagnostics and certificate inspector", true, true, null),
            ActivityModel("InternalDebugActivity", pkg, "$pkg.InternalDebugActivity", "Internal debug", exported = false, enabled = true, permission = null)
        )
        check("activities", expectAny = true) {
            SettingsWindow { ActivitiesScreen(pkg, read = { _, _ -> Loaded("Tools", activities) }) }
        }
        report()
    }

    @Test
    fun theGuideKeepsTheGutter() {
        listOf(false, true).forEach { leftHanded ->
            check("guide, first run", leftHanded = leftHanded, expectAny = true, share = 0.15f) {
                GuideContent(guideTiles(home = false, usage = false, dots = DotsSummary.OFF, leftHanded = leftHanded), reopened = false)
            }
            check("guide, reopened", leftHanded = leftHanded, expectAny = true, share = 0.15f) {
                SettingsWindow { GuideContent(guideTiles(home = true, usage = true, dots = DotsSummary.ON, leftHanded = leftHanded), reopened = true) }
            }
        }
        report()
    }
}
