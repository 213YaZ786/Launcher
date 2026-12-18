package com.yaz.launcher

// Rule 38 (requests.md point 61, ui-rules 38): nothing drawn reads "the current page" while two pages are on screen. Launcher has no pager: its
// panels are three states of one screen (a side one, the bottom one), and the rule's test is carried to them. A drag is held at 0.3, 0.5 and 0.7 of a
// panel's travel, opening and closing, with every other panel of the layout built (a side panel on each edge and the bottom one) and then again with
// that panel alone in the layout: the screen under the header is then pixel for pixel the same, which proves the other panels' offsets stay closed
// and draw nothing, and the same controls answer; the header's gear is the same pixels in both, so the header's shown state and alpha follow the
// dragged panel's progress alone; the scrim, read where no panel reaches, only darkens as the panel comes out and lightens as it goes back, never
// by the sum or the largest of the others'. One panel's list scrolled before a closing drag, the others at rest. The bounds are read as BoundsAssertions'
// getBoundsInRoot reads them, in dp.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
// not ported: getUnclippedBoundsInRoot, withUnclippedBoundsInRoot, getAlignmentLinePosition, getFirstLinkBounds, withDensity, withTouchBoundsInRoot,
// resolveEffectiveTolerance, isWithinTolerance, assertIsEqualTo, assertIsAtLeast and the assertWidth, assertHeight, assertTouch and assertPosition
// helpers (platform: this test reads the bounds itself, in the one report)
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.DpRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.feature.home.Fixtures
import com.yaz.launcher.feature.home.Panel
import com.yaz.launcher.feature.home.PanelLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class OnePanelAtATimeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val failures = mutableListOf<String>()

    @After
    fun noOneFinger() {
        compose.mainClock.autoAdvance = true
    }

    // BoundsAssertions' getBoundsInRoot, on a node already fetched: the bounds of its layout as clipped to the root, in dp.
    private fun SemanticsNode.getBoundsInRoot(): DpRect {
        return with(layoutInfo.density) {
            boundsInRoot.let {
                DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp())
            }
        }
    }

    private class Picture(val width: Int, val height: Int, val pixels: IntArray) {
        fun luma(x: Int, y: Int): Int {
            val p = pixels[y * width + x]
            return (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
    }

    private fun capture(): Picture {
        val bitmap = compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Picture(bitmap.width, bitmap.height, pixels)
    }

    // Pixels that differ by more than 2 in a channel, in the rows from [top] down, or inside [only] when it is given: left, top, right, bottom.
    private fun differing(a: Picture, b: Picture, top: Int, only: IntArray? = null): Int {
        assertEquals(a.width, b.width)
        assertEquals(a.height, b.height)
        var count = 0
        val left = only?.get(0) ?: 0
        val from = only?.get(1) ?: top
        val right = only?.get(2) ?: a.width
        val to = only?.get(3) ?: a.height
        for (y in from until to) for (x in left until right) {
            val p = a.pixels[y * a.width + x]
            val q = b.pixels[y * a.width + x]
            if (kotlin.math.abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)) > 2 ||
                kotlin.math.abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)) > 2 ||
                kotlin.math.abs((p and 0xFF) - (q and 0xFF)) > 2
            ) count++
        }
        return count
    }

    // The controls by name, the edge tabs apart: a tab belongs to its own edge and goes as a panel comes out, whatever the others are.
    private fun names(rig: PanelRig): List<String> = rig.controls().map { rig.nameOf(it) }.filter { it != "Apps" && it != "Recents" }.sorted()

    private val none = PanelKind.NONE
    private val apps = PanelKind.APPS
    private val recents = PanelKind.RECENTS

    // One panel dragged, with all three edges built (layout [all]) and then with that panel alone ([alone]).
    private class Case(val edge: Edge, val alone: PanelLayout)

    private val cases = listOf(
        Case(Edge("recents on the right", Panel.RIGHT, Fixtures.full, PanelLayout(apps, recents, apps)), PanelLayout(none, recents, none)),
        Case(Edge("apps on the right", Panel.RIGHT, Fixtures.full, PanelLayout(recents, apps, recents)), PanelLayout(none, apps, none)),
        Case(Edge("apps on the left", Panel.LEFT, Fixtures.full, PanelLayout(apps, recents, recents)), PanelLayout(apps, none, none)),
        Case(Edge("recents on the left", Panel.LEFT, Fixtures.full, PanelLayout(recents, apps, apps)), PanelLayout(recents, none, none)),
        Case(Edge("apps at the bottom", Panel.BOTTOM, Fixtures.full, PanelLayout(recents, apps, apps)), PanelLayout(none, none, apps)),
        Case(Edge("recents at the bottom", Panel.BOTTOM, Fixtures.full, PanelLayout(apps, apps, recents)), PanelLayout(none, none, recents))
    )

    private val fractions = listOf(0.3f, 0.5f, 0.7f)

    // Where no panel reaches at any of the fractions, for the scrim: the part of the screen away from the panel's edge, under the header.
    private fun sample(edge: Edge, picture: Picture, headerPx: Int): Int = when (edge.panel) {
        Panel.BOTTOM -> picture.luma(picture.width / 2, headerPx + 100)
        Panel.RIGHT -> picture.luma(100, picture.height / 2)
        else -> picture.luma(picture.width - 100, picture.height / 2)
    }

    // The gear's pixels: left, top, right, bottom of its bounds.
    private fun gearBox(rig: PanelRig): IntArray? = rig.gear()?.boundsInRoot?.let { intArrayOf(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }

    private fun run(case: Case, opening: Boolean, scrolled: Boolean = false) {
        val edge = case.edge
        val rig = PanelRig(compose)
        val way = if (opening) "opening" else "closing"
        val label = "${edge.name}, $way${if (scrolled) ", list scrolled" else ""}"
        // At rest: where the panel's first control sits, the header's height, the closed screen's scrim.
        rig.show(edge, edge.panel)
        val name = rig.firstControl() ?: run { failures += "$label: no first control at rest"; return }
        val rest = rig.rest(edge, name) ?: run { failures += "$label: '$name' not found at rest"; return }
        val headerPx = rig.header()?.second ?: run { failures += "$label: no header at rest"; return }
        val travel = rig.travel(edge, headerPx)
        val top = headerPx.toInt()
        val density = compose.activity.resources.displayMetrics.density
        val openPicture = capture()
        rig.show(edge, Panel.NONE)
        val closedPicture = capture()
        // The scrim reads the dragged panel's progress alone: lighter closed than open, and in between in step with the panel.
        val lumas = mutableListOf(0f to sample(edge, closedPicture, top), 1f to sample(edge, openPicture, top))

        // The drag with the other panels built, one gesture through the fractions; its steps are kept to be played again on the panel alone.
        rig.show(edge, if (opening) Panel.NONE else edge.panel)
        if (scrolled) rig.scrollTo(8)
        rig.down(edge, opening)
        val steps = mutableListOf<Float>()
        val ordered = if (opening) fractions else fractions.reversed()
        val snapshots = ordered.map { f ->
            val before = steps.size
            val now = if (scrolled) {
                // A drag that began on a scrolled list scrolls it and leaves the panel where it is (Trebuchet decides at the touch's start,
                // HomeScreen's sheetStartAtTop): 40 steps of the finger a frame of it, the panel read still open.
                repeat(40) { rig.move(edge, -6f * density); steps.add(-6f * density) }
                rig.fraction(edge, name, rest, travel).also { if (rig.find(name) != null && it < 0.99f) failures += "$label: the panel left under a drag that began on a scrolled list ($it)" }
            } else rig.holdAt(edge, name, rest, travel, f, opening, steps).first
            val frame = Triple(f, now, steps.size)
            val pic = capture()
            val gear = gearBox(rig)
            if (rig.header() == null || gear == null) failures += "$label at $f (panel $now): the header is not shown with the panel out"
            if (steps.size == before && ordered.first() != f) failures += "$label at $f: the finger did not move"
            Triple(frame, pic, gear to names(rig))
        }
        rig.up()

        snapshots.forEach { (frame, pic, gearAndNames) ->
            val (f, now, upTo) = frame
            val where = "$label at $f (panel $now, ${"%.0f".format(upTo * 6f)} steps)"
            lumas += now to sample(edge, pic, top)
            // The same drag on the panel alone.
            rig.show(edge, if (opening) Panel.NONE else edge.panel, layout = case.alone)
            if (scrolled) rig.scrollTo(8)
            rig.down(edge, opening)
            steps.take(upTo).forEach { rig.move(edge, it) }
            val alone = capture()
            val aloneGear = gearBox(rig)
            val aloneNames = names(rig)
            rig.up()
            val different = differing(pic, alone, top)
            if (different > 0) failures += "$where: $different pixels under the header differ from the same drag with no other panel built"
            if (gearAndNames.first != null && aloneGear != null && differing(pic, alone, top, gearAndNames.first) != 0) {
                failures += "$where: the gear is not drawn as it is with the panel alone"
            }
            if (gearAndNames.second != aloneNames) failures += "$where: the controls differ (${gearAndNames.second.size} against ${aloneNames.size} with the panel alone)"
        }

        // The scrim follows the panel: the darker the further out, never lighter, and the panel's own place sets it.
        val sorted = lumas.sortedBy { it.first }
        println("$label: scrim luma by progress ${sorted.joinToString { "%.2f=%d".format(it.first, it.second) }}")
        sorted.zipWithNext().forEach { (a, b) ->
            if (b.second > a.second + 1) failures += "$label: the scrim lightens from ${a.first} to ${b.first} (${a.second} to ${b.second})"
        }
        if (sorted.last().second >= sorted.first().second) failures += "$label: the scrim does not darken as the panel comes out (${sorted.first().second} to ${sorted.last().second})"
        println("$label: ${density.toInt()}x, header $top px, first control '$name' ${sorted.size - 2} frames held")
    }

    private fun every(opening: Boolean, scrolled: Boolean = false, only: Set<String>? = null) {
        cases.filter { only == null || it.edge.name in only }.forEach { run(it, opening, scrolled) }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // The control: the same drag moved by 40 more pixels is a different screen, and the check says so (a check that finds nothing could be one that
    // sees nothing).
    @Test
    fun aPanelAFewPixelsFurtherIsCaught() {
        val case = cases.first { it.edge.name == "apps at the bottom" }
        val rig = PanelRig(compose)
        rig.show(case.edge, Panel.NONE)
        rig.down(case.edge, true)
        rig.move(case.edge, 300f)
        val first = capture()
        rig.up()
        rig.show(case.edge, Panel.NONE, layout = case.alone)
        rig.down(case.edge, true)
        rig.move(case.edge, 340f)
        val second = capture()
        rig.up()
        assertTrue(differing(first, second, 250) > 0)
    }

    @Test fun openingEachPanelOnItsOwnWhileTheOthersAreBuiltDrawsNothingElse() = every(opening = true)

    @Test fun closingEachPanelOnItsOwnWhileTheOthersAreBuiltDrawsNothingElse() = every(opening = false)

    // The bounds of what answers are read as BoundsAssertions' getBoundsInRoot reads them.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getBoundsInRoot
    @Test fun aDragOnAScrolledAppsListAtTheBottomKeepsThePanelAndMovesNoOther() = every(opening = false, scrolled = true, only = setOf("apps at the bottom"))

    @Test fun aDragOnAScrolledAppsListOnTheRightKeepsThePanelAndMovesNoOther() = every(opening = false, scrolled = true, only = setOf("apps on the right"))
}
