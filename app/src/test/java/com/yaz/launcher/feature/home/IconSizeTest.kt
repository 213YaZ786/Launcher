package com.yaz.launcher.feature.home

// One icon size for the screen (requests.md point 15; Trebuchet's DeviceProfile.updateAllAppsIconSize gives allAppsIconSizePx once per device
// profile and BubbleTextView takes it for all apps and the prediction row alike): the side Apps panel, the bottom Apps panel and Recents at the
// bottom and on the side, each drawn open through HomeContent on the phone and the tablet, the icons' sizes read back from the semantics tree.
// An app icon's pane (a Material Surface) and its picture are nodes with a Shape right under their cell's node, the node that holds the cell's
// long press ("Shortcut Menu" in Apps, "Options" in Recents); the name under them has none. Compose's testing API (https://developer.android.com/develop/ui/compose/testing,
// onAllNodes with useUnmergedTree), the setup of HideInPanelTest, the open panel told apart as LabelSizeTest's inOpenPanel does.
import android.app.Application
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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class IconSizeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // The screenshot test's phone and tablet (Now in Android's DefaultTestDevices).
    private val devices = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    // Each panel open alone: its name, the edge it opens from, the layout that puts it there.
    private val panels = listOf(
        Triple("side Apps", Panel.RIGHT, PanelLayout()),
        Triple("bottom Apps", Panel.BOTTOM, PanelLayout(bottom = PanelKind.APPS)),
        Triple("bottom Recents", Panel.BOTTOM, PanelLayout()),
        Triple("side Recents", Panel.LEFT, PanelLayout(left = PanelKind.RECENTS))
    )

    // The long press labels of an app's cell: Apps' (R.string.action_deep_shortcut) and Recents' (R.string.menu_options).
    private val cellMenus = setOf("Shortcut Menu", "Options")

    @Test
    fun oneIconSizeInEveryPanel() = devices.forEach { (device, qualifiers) ->
        val sizes = panels.associate { (name, edge, layout) -> name to iconSizes(qualifiers, edge, layout) }
        sizes.forEach { (name, found) -> assertEquals("one icon size in $name on the $device: $found", 1, found.size) }
        assertEquals("one icon size across the panels on the $device: $sizes", 1, sizes.values.flatten().toSet().size)
    }

    // The sizes of the icons of the open panel, in pixels.
    private fun iconSizes(qualifiers: String, edge: Panel, layout: PanelLayout): Set<IntSize> {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = edge, layout = layout)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val cell = SemanticsMatcher("an app's cell") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label in cellMenus }
        // The icon's own node (the press's layer, IconPress.icon) sits between the cell and the pane: any ancestor, not the parent alone.
        return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Shape) and hasAnyAncestor(cell), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { inOpenPanel(it) }
            .map { it.size }
            .toSet()
    }

    // A closed panel stays composed with its semantics cleared, its nodes still in the unmerged tree: the open panel's have no clearing node above
    // them (LabelSizeTest's inOpenPanel).
    private fun inOpenPanel(node: SemanticsNode): Boolean = generateSequence(node.parent) { it.parent }.none { it.config.isClearingSemantics }
}
