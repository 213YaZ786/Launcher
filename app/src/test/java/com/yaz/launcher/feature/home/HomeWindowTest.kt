package com.yaz.launcher.feature.home

// What a screen reader and a keyboard meet on the home (requests.md point 22), read on the activity's own window and on the semantics tree, with the
// setup of HomeBackGestureTest in this folder (Compose's testing API, createAndroidComposeRule, performTouchInput,
// https://developer.android.com/develop/ui/compose/testing). The model: Launcher.onStateSetEnd sends TYPE_WINDOW_STATE_CHANGED from the decor view and
// sets the title to LauncherState.getTitle; KeyboardShortcutsDelegate handles Ctrl+A, Escape and Menu
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onStateSetEnd,
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java).
import android.app.Application
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.HomeKeys
import com.yaz.launcher.KeyboardShortcutsDelegate
import com.yaz.launcher.LocalHomeKeys
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class HomeWindowTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val keys = HomeKeys()
    private val delegate = KeyboardShortcutsDelegate(keys)

    // The events the decor view sends once accessibility is on (View.sendAccessibilityEvent reaches the AccessibilityManager).
    private val manager get() = shadowOf(compose.activity.getSystemService(AccessibilityManager::class.java))

    // The home with Apps on the swipe up and Recents on the swipe left, as the other tests of this folder have it.
    private fun show(initial: Panel = Panel.NONE, layout: PanelLayout = PanelLayout(left = PanelKind.NONE, right = PanelKind.RECENTS, bottom = PanelKind.APPS)) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.title = "Home screen"
        manager.setEnabled(true)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalHomeKeys provides keys) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = initial, layout = layout)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
    }

    private fun swipeUp() {
        compose.onAllNodes(isRoot())[0].performTouchInput { swipe(Offset(centerX, height * 0.6f), Offset(centerX, height * 0.15f), 300) }
        settle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    // The decor view's own events, those of the activity's class: the edge tabs' dialog windows send theirs as they come and go. The event goes
    // before the title is set, as Launcher.onStateSetEnd orders them, so its text is the title of the state it leaves.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onStateSetEnd
    private fun windowStateChanges() = manager.sentAccessibilityEvents.count {
        it.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && it.className?.toString() == compose.activity.javaClass.name
    }

    private fun ctrl(code: Int) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, KeyEvent.META_CTRL_ON)

    private fun plain(code: Int) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0)

    private fun <T> onUi(block: () -> T): T {
        var result: T? = null
        compose.runOnUiThread { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    // Launcher.onStateSetEnd: the window state event and setTitle(state.getTitle()) once a state settled; LauncherState.getTitle's words.
    @Test
    fun theTitleIsThePanelsNameOnceItSettlesOpenAndHomeAgainWhenItCloses() {
        show()
        assertEquals("Home screen", compose.activity.title.toString())
        swipeUp()
        assertEquals("Apps", compose.activity.title.toString())
        back()
        assertEquals("Home screen", compose.activity.title.toString())
    }

    @Test
    fun theTitleOfARecentsPanelIsRecents() {
        show(layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.RECENTS))
        swipeUp()
        assertEquals("Recents", compose.activity.title.toString())
    }

    @Test
    fun theWindowStateEventIsSentAtEachChangeAndNotBefore() {
        show()
        val before = windowStateChanges()
        swipeUp()
        assertEquals(before + 1, windowStateChanges())
        back()
        assertEquals(before + 2, windowStateChanges())
    }

    @Test
    fun theHomeNodeIsDescribedHomeScreenAtRestOnly() {
        show()
        compose.onNodeWithContentDescription("Home screen").assertExists()
        swipeUp()
        compose.onNodeWithContentDescription("Home screen").assertDoesNotExist()
    }

    // The scrim, a whole window click that closes the panel, has no name: it is out of the semantics tree (Back and the home's actions close it).
    @Test
    fun theScrimIsNotInTheSemanticsTreeWithAPanelOpen() {
        show(Panel.BOTTOM)
        val root = compose.onAllNodes(isRoot())[0].fetchSemanticsNode().size
        compose.onAllNodes(hasClickAction() and SemanticsMatcher("fills the window") { it.size == root }).assertCountEquals(0)
    }

    // KeyboardShortcutsDelegate.onKeyShortcut: Ctrl+A goes to ALL_APPS from NORMAL only.
    @Test
    fun ctrlAOpensTheAppsPanelFromHomeOnly() {
        show()
        compose.onNodeWithText("Calculator").assertDoesNotExist()
        assertEquals(true, onUi { delegate.onKeyShortcut(KeyEvent.KEYCODE_A, ctrl(KeyEvent.KEYCODE_A)) })
        settle()
        compose.onNodeWithText("Calculator").assertExists()
        assertNull(onUi { delegate.onKeyShortcut(KeyEvent.KEYCODE_A, ctrl(KeyEvent.KEYCODE_A)) })
    }

    @Test
    fun aWithoutControlAndOtherControlKeysDoNothing() {
        show()
        assertNull(onUi { delegate.onKeyShortcut(KeyEvent.KEYCODE_A, plain(KeyEvent.KEYCODE_A)) })
        assertNull(onUi { delegate.onKeyShortcut(KeyEvent.KEYCODE_W, ctrl(KeyEvent.KEYCODE_W)) })
        compose.onNodeWithText("Calculator").assertDoesNotExist()
    }

    // KeyboardShortcutsDelegate.onKeyDown: Escape closes the top floating view, else the open panel, one at a time; with a modifier it is ignored.
    @Test
    fun escapeClosesTheMenuFirstThenThePanel() {
        show()
        compose.onAllNodes(isRoot())[0].performTouchInput { longClick(Offset(centerX, height * 0.4f)) }
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        assertEquals(true, onUi { delegate.onKeyDown(KeyEvent.KEYCODE_ESCAPE, plain(KeyEvent.KEYCODE_ESCAPE)) })
        settle()
        compose.onNodeWithText("Wallpaper").assertDoesNotExist()
        assertNull(onUi { delegate.onKeyDown(KeyEvent.KEYCODE_ESCAPE, plain(KeyEvent.KEYCODE_ESCAPE)) })
        swipeUp()
        compose.onNodeWithText("Calculator").assertExists()
        assertNull(onUi { delegate.onKeyDown(KeyEvent.KEYCODE_ESCAPE, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE, 0, KeyEvent.META_SHIFT_ON)) })
        assertEquals(true, onUi { delegate.onKeyDown(KeyEvent.KEYCODE_ESCAPE, plain(KeyEvent.KEYCODE_ESCAPE)) })
        settle()
        compose.onNodeWithText("Calculator").assertDoesNotExist()
        assertEquals("Home screen", compose.activity.title.toString())
    }

    @Test
    fun escapeClosesARecentsPanelToo() {
        show(layout = PanelLayout(left = PanelKind.NONE, right = PanelKind.NONE, bottom = PanelKind.RECENTS))
        swipeUp()
        assertEquals("Recents", compose.activity.title.toString())
        assertEquals(true, onUi { delegate.onKeyDown(KeyEvent.KEYCODE_ESCAPE, plain(KeyEvent.KEYCODE_ESCAPE)) })
        settle()
        assertEquals("Home screen", compose.activity.title.toString())
    }

    // KeyboardShortcutsDelegate.onKeyUp: Menu opens the options about the middle of the screen, from the NORMAL state only; the key is taken either way.
    @Test
    fun menuOpensTheWallpaperMenuAtTheCentre() {
        show()
        assertEquals(true, onUi { delegate.onKeyUp(KeyEvent.KEYCODE_MENU, plain(KeyEvent.KEYCODE_MENU)) })
        compose.waitUntilAtLeastOneExists(hasText("Wallpaper"), 5_000)
        compose.onNodeWithText("Settings").assertExists()
    }

    @Test
    fun menuWithAPanelOpenOpensNothing() {
        show(Panel.BOTTOM)
        assertEquals(true, onUi { delegate.onKeyUp(KeyEvent.KEYCODE_MENU, plain(KeyEvent.KEYCODE_MENU)) })
        settle()
        compose.onNodeWithText("Wallpaper").assertDoesNotExist()
    }

    @Test
    fun noHomeNoKeys() {
        val lone = KeyboardShortcutsDelegate(HomeKeys())
        assertNull(lone.onKeyShortcut(KeyEvent.KEYCODE_A, ctrl(KeyEvent.KEYCODE_A)))
        assertNull(lone.onKeyDown(KeyEvent.KEYCODE_ESCAPE, plain(KeyEvent.KEYCODE_ESCAPE)))
        assertNull(lone.onKeyUp(KeyEvent.KEYCODE_MENU, plain(KeyEvent.KEYCODE_MENU)))
        assertTrue(keys.target == null)
    }
}
