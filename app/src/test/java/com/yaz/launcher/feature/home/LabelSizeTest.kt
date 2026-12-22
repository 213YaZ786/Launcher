package com.yaz.launcher.feature.home

// No text under 14 sp in the Apps and Recents panels (Suite U1, requests.md point 5), at each of Settings' text sizes: the panels drawn over the
// edge names (one letter, an Arabic name, a very long single word), every text laid out read back through its GetTextLayoutResult semantics
// action. That action hands back the layout with the style the text was given, not the size TextAutoSize chose
// (https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/modifiers/TextAnnotatedStringNode.kt#L660-L700),
// so the size drawn is read from the glyphs: the advance of the first glyph of the text and of each span (the header's seconds) beside the
// same glyph measured at 14 sp with what follows it on its line (Compose's TextMeasurer, the text's own density, fonts and direction). A glyph
// narrower than at 14 sp is drawn under 14 sp. The names under the icons also keep to two lines. At the 200 % font (requests.md point 10), on the
// 360 dp and the 411 dp phone, no word of a name is broken across two lines while it fits the line at 14 sp. Compose's testing API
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.feature.hidden.HiddenAppsContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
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
import com.yaz.launcher.ui.component.lineBreakParts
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

    // The names of point 10 first, so the Apps panel draws them in the columns that show and the Recents panel holds them all: words that fit a
    // line at 14 sp under the 200 % font only once shrunk or on fewer columns, the long word that never fits, an Arabic name of four words.
    private val wordNames = listOf("Weather", "Contacts", "Keyboard", "Translate", longWord, "المصحف الشريف برواية حفص")
    private val words: LauncherState = Fixtures.full.let { full ->
        val apps = full.apps.mapIndexed { i, app -> app.copy(label = wordNames.getOrElse(i) { app.label }) }
        full.copy(apps = apps, recents = apps.take(wordNames.size))
    }

    // Both panels at the 200 % font on the 360 dp and the 411 dp phone, at each of Settings' text sizes; the font scale put back after, as the
    // screenshot test's captureMultiDevice puts it back after its edge pictures. Compose's testing API, as check below.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun noWordBrokenThatFitsAt14spAtFont200() {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            listOf("w360dp-h760dp-xhdpi", "w411dp-h914dp-420dpi").forEach { qualifiers ->
                TEXT_SCALES.forEach { textScale ->
                    listOf(Panel.RIGHT, Panel.BOTTOM).forEach { panel -> checkWords(qualifiers, panel, textScale) }
                }
            }
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // A word that does not fit a line at 14 sp even on 3 columns is hyphenated whatever the columns: alone among short names, at 100 % on the
    // 411 dp phone, it leaves Recents its 84 dp cells, (411 - 2 × 8) / 84 = 4 columns (the long word in the second place of the first row).
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun aWordThatNeverFitsKeepsTheColumns() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val state = Fixtures.full.let { full ->
            val apps = full.apps.mapIndexed { i, app -> if (i == 1) app.copy(label = longWord) else app }
            full.copy(apps = apps, recents = apps.take(9))
        }
        var fontScale = 0f
        compose.activity.setContent {
            fontScale = LocalDensity.current.fontScale
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(state, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals("the font scale", 1f, fontScale, 0.001f)
        val drawn = openTexts(state.recents.map { it.label }.toSet())
        assertTrue("the long word is drawn", drawn.any { (_, result) -> result.layoutInput.text.text == longWord })
        assertEquals("the columns (${rows(drawn)})", 4, firstRow(drawn))
    }

    // The texts of the open panel among [names], each with its node's top in the root (a row's names share their top), read back as check reads them.
    // https://developer.android.com/develop/ui/compose/testing
    private fun openTexts(names: Set<String>): List<Pair<Float, TextLayoutResult>> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                if (inOpenPanel(node)) results.map { node.boundsInRoot.top to it } else emptyList()
            }
            .filter { (_, result) -> result.layoutInput.text.text in names }

    // The names of the first row, those at the topmost top: the columns, when the names fill a row. [rows] prints each name and its top.
    // https://developer.android.com/develop/ui/compose/testing
    private fun firstRow(drawn: List<Pair<Float, TextLayoutResult>>): Int = drawn.minOf { (top, _) -> top }.let { top -> drawn.count { (rowTop, _) -> rowTop == top } }

    private fun rows(drawn: List<Pair<Float, TextLayoutResult>>): String = drawn.joinToString { (top, result) -> "${result.layoutInput.text.text} $top" }

    // One panel open at the 200 % font, as the screenshot test's edge pictures set it (the font scale, then the qualifiers), its texts read back as
    // check reads them: each of the names drawn, none under 14 sp at the start of any of its words, and each word (lineBreakParts, the parts the
    // label measures) on one line whenever it fits the line, the text's constraints' maxWidth, at 14 sp in the text's own style. In Recents, on more
    // than 3 columns, no word that does not fit its line would fit a 3-column line: the row's width (each cell its line and two CELL_SIDE) shared by 3,
    // less the two CELL_SIDE, a pixel spared for the rounding of the cells.
    // https://developer.android.com/develop/ui/compose/testing
    private fun checkWords(qualifiers: String, panel: Panel, textScale: Float) {
        RuntimeEnvironment.setFontScale(2f)
        RuntimeEnvironment.setQualifiers(qualifiers)
        var fontScale = 0f
        compose.activity.setContent {
            fontScale = LocalDensity.current.fontScale
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false, textScale = textScale) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(words, ThemeMode.SYSTEM, HomeActions(), initial = panel)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val where = "$panel at $qualifiers, text size $textScale"
        assertEquals("the font scale at $where", 2f, fontScale, 0.001f)
        val drawn = openTexts(wordNames.toSet())
        assertEquals("the names drawn in $where", wordNames.toSet(), drawn.map { (_, result) -> result.layoutInput.text.text }.toSet())
        // Each word wider than its line at 14 sp: its width and the line's, in pixels.
        val tooWide = mutableListOf<Pair<Int, Int>>()
        drawn.forEach { (_, result) ->
            val input = result.layoutInput
            val text = input.text.text
            val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            var cursor = 0
            lineBreakParts(text).forEach { part ->
                val start = text.indexOf(part, cursor)
                cursor = start + part.length
                assertTrue("\"$part\" of \"$text\" drawn under 14 sp in $where", !drawnUnder14sp(result, start))
                val width = measurer.measure(part, input.style.copy(fontSize = 14.sp), softWrap = false, maxLines = 1).size.width
                val fits = width <= input.constraints.maxWidth
                val broken = result.getLineForOffset(start) != result.getLineForOffset(cursor - 1)
                assertTrue("\"$part\" of \"$text\" broken though it fits at 14 sp in $where", !(fits && broken))
                if (!fits) tooWide += width to input.constraints.maxWidth
            }
        }
        val columns = firstRow(drawn)
        if (panel == Panel.BOTTOM && columns > 3) {
            val side = with(drawn.first().second.layoutInput.density) { CELL_SIDE.roundToPx() }
            tooWide.forEach { (width, line) ->
                val threeColumns = (line + side * 2) * columns / 3 - side * 2
                assertTrue("a word of $width px fits a 3-column line of $threeColumns px, $columns columns in $where (${rows(drawn)})", width > threeColumns - 1)
            }
        }
    }

    // A closed panel stays composed with its semantics cleared (HomeScreen's clearAndSetSemantics), yet the unmerged tree still holds its texts
    // (with merging off, a node's children keep those a clearing node replaced): the open panel's texts have no clearing node above them.
    // https://developer.android.com/develop/ui/compose/testing
    private fun inOpenPanel(node: SemanticsNode): Boolean = generateSequence(node.parent) { it.parent }.none { it.config.isClearingSemantics }

    // Point 64: in Apps opened from the bottom the columns grow with the label's size, so a name's word holds on one line. Compose's testing API, as checkWords.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun appsFromTheBottomHoldsEachNameOnOneLineAtFont200() {
        val three = listOf("Recorder", "Calculator", "Messages")
        val state = Fixtures.full.let { full -> full.copy(apps = full.apps.sortedByDescending { it.label in three }) }
        atFontScale(2f) {
            show { HomeContent(state, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM, layout = PanelLayout(bottom = PanelKind.APPS)) }
            val drawn = openTexts(three.toSet())
            assertEquals("the names drawn", three.toSet(), drawn.map { (_, result) -> result.layoutInput.text.text }.toSet())
            drawn.forEach { (_, result) -> assertEquals("the lines of \"${result.layoutInput.text.text}\"", 1, result.lineCount) }
        }
    }

    // At the 100 % font the bottom panel keeps its 4 columns on the 411 dp phone.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun appsFromTheBottomKeepsFourColumnsAtFont100() {
        atFontScale(1f) {
            show { HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM, layout = PanelLayout(bottom = PanelKind.APPS)) }
            // A row composed but not placed reads a top of 0: the placed texts alone.
            val drawn = openTexts(Fixtures.full.apps.map { it.label }.toSet()).filter { (top, _) -> top > 0f }
            assertEquals("the columns (${rows(drawn)})", 4, firstRow(drawn))
        }
    }

    // The bottom panel's columns do not depend on the names: a long one leaves the 4 of the 100 % font.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun aLongNameKeepsFourColumnsFromTheBottomAtFont100() {
        val state = Fixtures.full.let { full -> full.copy(apps = full.apps.mapIndexed { i, app -> if (i == 1) app.copy(label = "Authentificateur") else app }) }
        atFontScale(1f) {
            show { HomeContent(state, ThemeMode.SYSTEM, HomeActions(), initial = Panel.BOTTOM, layout = PanelLayout(bottom = PanelKind.APPS)) }
            // The placed texts alone, as above.
            val drawn = openTexts(state.apps.map { it.label }.toSet()).filter { (top, _) -> top > 0f }
            assertTrue("the long name is drawn", drawn.any { (_, result) -> result.layoutInput.text.text == "Authentificateur" })
            assertEquals("the columns (${rows(drawn)})", 4, firstRow(drawn))
        }
    }

    // The paused work card on a side panel is wide enough for its button's word.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun thePausedCardsButtonIsOnOneLineAtFont200() {
        atFontScale(2f) {
            show { HomeContent(Fixtures.withUnlockedPrivate, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT) }
            val drawn = openTexts(setOf("Unpause"))
            assertEquals("Unpause drawn", 1, drawn.size)
            assertEquals("the lines of Unpause", 1, drawn.single().second.lineCount)
        }
    }

    // A hidden apps row with Protect and Hide: no line of a long name ends inside a word, the switches under it.
    // https://developer.android.com/develop/ui/compose/testing
    @Test
    fun aHiddenAppsNameBreaksBetweenItsWordsAtFont200() {
        val name = "Authenticator for work accounts"
        atFontScale(2f) {
            show { HiddenAppsContent(Fixtures.full, emptySet(), hasSecureKeyguard = true, listener = NoTrustListener) }
            val result = openTexts(setOf(name)).single().second
            (0 until result.lineCount - 1).forEach { line ->
                assertTrue("line $line of \"$name\" ends inside a word", name[result.getLineEnd(line) - 1].isWhitespace())
            }
        }
    }

    // The font scale set for [test] on the 411 dp phone and put back after, as noWordBrokenThatFitsAt14spAtFont200 does.
    // https://developer.android.com/develop/ui/compose/testing
    private fun atFontScale(scale: Float, test: () -> Unit) {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(scale)
            RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
            test()
        } finally {
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // [content] under the app's theme, as checkWords draws it.
    // https://developer.android.com/develop/ui/compose/testing
    private fun show(content: @Composable () -> Unit) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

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
