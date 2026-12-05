package com.yaz.launcher.feature.home

// No text under 14 sp in the Apps and Recents panels (Suite U1, requests.md point 5), at each of Settings' text sizes: the panels drawn over the
// edge names (one letter, an Arabic name, a very long single word), every text laid out read back through its GetTextLayoutResult semantics
// action. That action hands back the layout with the style the text was given, not the size TextAutoSize chose
// (https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/modifiers/TextAnnotatedStringNode.kt#L660-L700),
// so the size drawn is read from the glyphs: the advance of the first glyph of the text and of each span (the header's seconds) beside the
// same glyph measured at 14 sp with what follows it on its line (Compose's TextMeasurer, the text's own density, fonts and direction). A glyph
// narrower than at 14 sp is drawn under 14 sp. The names under the icons also keep to two lines. Compose's testing API
// (https://developer.android.com/develop/ui/compose/testing, createAndroidComposeRule, onAllNodes with useUnmergedTree) and the setup of
// HideInPanelTest.
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import com.yaz.launcher.ui.theme.TEXT_SCALES
import org.junit.Assert.assertEquals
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
class LabelSizeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val longWord = "Donaudampfschifffahrtsgesellschaft"

    // The forty apps with the names that try a layout, the first nine of them as recents.
    private val names: LauncherState = Fixtures.full.let { full ->
        val apps = full.apps.mapIndexed { i, app ->
            when (i) {
                1 -> app.copy(label = "X")
                4 -> app.copy(label = "المصحف الشريف برواية حفص")
                7 -> app.copy(label = longWord)
                else -> app
            }
        }
        full.copy(apps = apps, recents = apps.take(9))
    }

    @Test
    fun appsPanelNoTextUnder14sp() = TEXT_SCALES.forEach { check(Panel.RIGHT, it) }

    @Test
    fun recentsPanelNoTextUnder14sp() = TEXT_SCALES.forEach { check(Panel.BOTTOM, it) }

    // The check itself: a text given 12 sp, and the old label's way (given 14 sp, TextAutoSize down to 9 sp in a box too narrow for the long
    // word), are both found drawn under 14 sp; the same word given 14 sp and left to wrap is not. TextAutoSize.StepBased as androidx declares it,
    // https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
    @Test
    fun theCheckFindsTextUnder14sp() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            Column {
                BasicText("Calculator", style = TextStyle(fontSize = 12.sp))
                BasicText(
                    longWord,
                    style = TextStyle(fontSize = 14.sp),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                    modifier = Modifier.width(120.dp)
                )
                BasicText("Calculator $longWord", style = TextStyle(fontSize = 14.sp), modifier = Modifier.width(120.dp))
            }
        }
        compose.waitForIdle()
        val drawn = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                results.single()
            }
        assertEquals(listOf(true, true, false), drawn.map { drawnUnder14sp(it, 0) })
    }

    // One panel open at one text size: every text given 14 sp or more and drawn at 14 sp or more, every app name on two lines at most, the
    // long word among them.
    private fun check(panel: Panel, textScale: Float) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false, textScale = textScale) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(names, ThemeMode.SYSTEM, HomeActions(), initial = panel)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val labels = names.apps.map { it.label }.toSet()
        val laidOut = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                results
            }
        assertTrue("no text laid out in $panel", laidOut.isNotEmpty())
        assertTrue("the long word is not drawn in $panel at $textScale", laidOut.any { it.layoutInput.text.text == longWord })
        laidOut.forEach { result ->
            val text = result.layoutInput.text
            if (text.text.isBlank() || result.lineCount == 0) return@forEach
            val given = result.layoutInput.style.fontSize
            assertTrue("\"${text.text}\" given ${given.value} sp in $panel at $textScale", given.isSp && given.value >= 14f)
            assertTrue("\"${text.text}\" drawn under 14 sp in $panel at $textScale", !drawnUnder14sp(result, 0))
            text.spanStyles.forEach { span ->
                assertTrue("a span of \"${text.text}\" drawn under 14 sp in $panel at $textScale", !drawnUnder14sp(result, span.start))
            }
            if (text.text in labels) assertTrue("\"${text.text}\" on ${result.lineCount} lines", result.lineCount <= 2)
        }
    }

    // The glyph at [offset] narrower than the same glyph at 14 sp, measured with what follows it on its line (its shaping, for Arabic).
    private fun drawnUnder14sp(result: TextLayoutResult, offset: Int): Boolean {
        val input = result.layoutInput
        if (offset >= input.text.length) return false
        val end = result.getLineEnd(result.getLineForOffset(offset), visibleEnd = true)
        if (end <= offset || input.text.text[offset].isWhitespace()) return false
        val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        val at14 = measurer.measure(input.text.text.substring(offset, end), input.style.copy(fontSize = 14.sp), softWrap = false, maxLines = 1)
        return result.getBoundingBox(offset).width < at14.getBoundingBox(0).width - 0.01f
    }
}
