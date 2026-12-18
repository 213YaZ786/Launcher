package com.yaz.launcher.feature.home

// Every cut edge fades (requests.md point 48): where content lies beyond an edge, its pixel is fainter than the same content away from
// the edge; where nothing lies beyond, nothing fades. The side grid's strengths and FadedEdgeBox are the panel's own, the guide's are its
// own with the kit's softTopEdge and softBottomEdge, drawn over solid black on white so a pixel's lightness is the fade.
// Compose's testing API (https://developer.android.com/develop/ui/compose/testing), captureToImage, read as LoadingMarkRestTest reads it.
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.feature.setup.getBottomFadingEdgeStrength
import com.yaz.launcher.feature.setup.getTopFadingEdgeStrength
import com.yaz.launcher.ui.component.softBottomEdge
import com.yaz.launcher.ui.component.softTopEdge
import kotlinx.coroutines.runBlocking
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
class FadedEdgesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var grid: LazyGridState
    private lateinit var scroll: ScrollState

    // A grid of one row of 100 dp black cells, 12 of them, in a 300 dp box on white, as the side panel's grid is built.
    private fun showGrid(layoutDirection: LayoutDirection = LayoutDirection.Ltr, reversed: Boolean = false) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                grid = rememberLazyGridState()
                val lengthPx = with(LocalDensity.current) { FADING_EDGE_LENGTH.toPx() }
                // The physical left is the grid's start when the layout is reversed in right to left or not reversed in left to right.
                val startOnLeft = reversed == (layoutDirection == LayoutDirection.Rtl)
                Box(Modifier.testTag("box").size(300.dp, 100.dp).background(Color.White)) {
                    FadedEdgeBox(
                        Modifier.fillMaxSize(),
                        left = { if (startOnLeft) getLeftFadingEdgeStrength(grid, lengthPx) else getRightFadingEdgeStrength(grid, lengthPx) },
                        right = { if (startOnLeft) getRightFadingEdgeStrength(grid, lengthPx) else getLeftFadingEdgeStrength(grid, lengthPx) }
                    ) {
                        LazyHorizontalGrid(rows = GridCells.Fixed(1), state = grid, reverseLayout = reversed, modifier = Modifier.fillMaxSize()) {
                            items(12) { Box(Modifier.width(100.dp).fillMaxHeight().background(Color.Black)) }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun showGuide(top: Dp = 0.dp) {
        compose.activity.setContent {
            scroll = rememberScrollState()
            val lengthPx = with(LocalDensity.current) { FADING_EDGE_LENGTH.toPx() }
            Box(Modifier.testTag("box").size(100.dp, 300.dp).background(Color.White)) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .softTopEdge({ top }) { getTopFadingEdgeStrength(scroll, lengthPx) }
                        .softBottomEdge({ 0.dp }) { getBottomFadingEdgeStrength(scroll, lengthPx) }
                        .verticalScroll(scroll)
                ) {
                    Box(Modifier.size(100.dp, 1200.dp).background(Color.Black))
                }
            }
        }
        compose.waitForIdle()
    }

    // The red channel of a pixel of the box, 0 black to 255 white.
    private fun light(x: Int, y: Int): Int {
        val bitmap = compose.onNodeWithTag("box").captureToImage().asAndroidBitmap()
        return android.graphics.Color.red(bitmap.getPixel(x, y))
    }

    private fun boxWidth() = compose.onNodeWithTag("box").captureToImage().width
    private fun boxHeight() = compose.onNodeWithTag("box").captureToImage().height

    private fun scrollGridTo(index: Int) {
        runBlocking { grid.scrollToItem(index) }
        compose.waitForIdle()
    }

    @Test
    fun theGridAtItsStartFadesNothingAtItsStartAndSomethingAtItsEnd() {
        showGrid()
        assertTrue("start, nothing beyond", light(0, 50) < 10)
        assertTrue("end, apps beyond", light(boxWidth() - 1, 50) > 200)
        assertTrue("away from the edge", light(boxWidth() / 2, 50) < 10)
    }

    @Test
    fun theGridScrolledFadesBothEnds() {
        showGrid()
        scrollGridTo(3)
        assertTrue("start, apps before", light(0, 50) > 200)
        assertTrue("end, apps after", light(boxWidth() - 1, 50) > 200)
        assertTrue("away from the edge", light(boxWidth() / 2, 50) < 10)
    }

    @Test
    fun theGridAtItsEndFadesNothingAtItsEnd() {
        showGrid()
        scrollGridTo(11)
        assertTrue("start, apps before", light(0, 50) > 200)
        assertTrue("end, nothing beyond", light(boxWidth() - 1, 50) < 10)
    }

    @Test
    fun theStrengthGrowsWithTheScrollOverTheLength() {
        showGrid()
        val length = with(compose.density) { FADING_EDGE_LENGTH.toPx() }
        assertEquals(0f, getLeftFadingEdgeStrength(grid, length), 0f)
        runBlocking { grid.scrollBy(length / 2) }
        compose.waitForIdle()
        assertEquals(0.5f, getLeftFadingEdgeStrength(grid, length), 0.01f)
        runBlocking { grid.scrollBy(length) }
        compose.waitForIdle()
        assertEquals(1f, getLeftFadingEdgeStrength(grid, length), 0f)
    }

    @Test
    fun theFadedEndIsTheOneWithAppsBeyondWhateverTheDirection() {
        // Reversed (the left panel): its first apps lie at the right, nothing beyond there, apps beyond at the left.
        showGrid(reversed = true)
        assertTrue("reversed start at the right", light(boxWidth() - 1, 50) < 10)
        assertTrue("reversed end at the left", light(0, 50) > 200)
        // Right to left screen: the start is at the right.
        showGrid(layoutDirection = LayoutDirection.Rtl)
        assertTrue("rtl start at the right", light(boxWidth() - 1, 50) < 10)
        assertTrue("rtl end at the left", light(0, 50) > 200)
        // Reversed in right to left: the start is at the left again.
        showGrid(layoutDirection = LayoutDirection.Rtl, reversed = true)
        assertTrue("rtl reversed start at the left", light(0, 50) < 10)
        assertTrue("rtl reversed end at the right", light(boxWidth() - 1, 50) > 200)
    }

    @Test
    fun theGuideAtItsTopFadesNothingAtItsTopAndSomethingAtItsBottom() {
        showGuide()
        assertTrue("top, nothing above", light(50, 0) < 10)
        assertTrue("bottom, content below", light(50, boxHeight() - 1) > 200)
        assertTrue("away from the edges", light(50, boxHeight() / 2) < 10)
    }

    @Test
    fun theGuideScrolledFadesBothEdges() {
        showGuide()
        runBlocking { scroll.scrollTo(400) }
        compose.waitForIdle()
        assertTrue("top, content above", light(50, 0) > 200)
        assertTrue("bottom, content below", light(50, boxHeight() - 1) > 200)
        assertTrue("away from the edges", light(50, boxHeight() / 2) < 10)
    }

    @Test
    fun theGuideAtItsEndFadesNothingAtItsBottom() {
        showGuide()
        runBlocking { scroll.scrollTo(scroll.maxValue) }
        compose.waitForIdle()
        assertTrue("top, content above", light(50, 0) > 200)
        assertTrue("bottom, nothing below", light(50, boxHeight() - 1) < 10)
    }
}
