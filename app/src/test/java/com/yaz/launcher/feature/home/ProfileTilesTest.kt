package com.yaz.launcher.feature.home

// The work and private tiles of the Apps panel and an archived app's cell, through the screen: Compose's testing API
// (https://developer.android.com/develop/ui/compose/testing, createAndroidComposeRule, onNodeWithText, performClick), the setup of HideInPanelTest.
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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.apps.ProfileKind
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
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
class ProfileTilesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(state: LauncherState, actions: HomeActions = HomeActions()) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(state, ThemeMode.SYSTEM, actions, initial = Panel.RIGHT)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // WorkPausedCard: the title, the body and the button "Unpause" (work_apps_enable_btn_text) are on the card, and its click turns the work apps on
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/WorkPausedCard.java).
    @Test
    fun theCardOfPausedWorkAppsSaysItsWordsAndItsButtonUnpauses() {
        val asked = mutableListOf<Pair<ProfileKind, Boolean>>()
        show(Fixtures.withUnlockedPrivate, HomeActions(setQuiet = { profile, quiet -> asked += profile.kind to quiet }))

        compose.onNodeWithText("Work apps are paused").assertExists()
        compose.onNodeWithText("Your work apps can’t send you notifications, use your battery, or access your location").assertExists()
        compose.onNodeWithText("Unpause").performClick()
        assertEquals(listOf(ProfileKind.WORK to false), asked)
    }

    // PrivateProfileManager.updateView: the unlocked header's pill says "Lock" and is described "Private, unlocked."; the locked header is the title
    // "Private" described "Private, locked.", a tap on either asks the other state.
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/PrivateProfileManager.java#L370-L430)
    @Test
    fun thePrivateHeaderSaysLockWhenUnlockedAndAsksToLock() {
        val asked = mutableListOf<Pair<ProfileKind, Boolean>>()
        show(Fixtures.withUnlockedPrivate, HomeActions(setQuiet = { profile, quiet -> asked += profile.kind to quiet }))

        compose.onNodeWithContentDescription("Private, unlocked.").assertExists()
        compose.onNodeWithText("Lock").performClick()
        assertEquals(listOf(ProfileKind.PRIVATE to true), asked)
    }

    @Test
    fun theLockedPrivateHeaderIsThePrivateTitleAndAsksToUnlock() {
        val asked = mutableListOf<Pair<ProfileKind, Boolean>>()
        show(Fixtures.withLockedPrivate, HomeActions(setQuiet = { profile, quiet -> asked += profile.kind to quiet }))

        compose.onNodeWithText("Lock").assertDoesNotExist()
        compose.onNodeWithContentDescription("Private, locked.").assertExists()
        compose.onNodeWithText("Private").performClick()
        assertEquals(listOf(ProfileKind.PRIVATE to false), asked)
    }

    // AlphabeticalAppsList.addPrivateSpaceApps: "Add Install Apps Button first", then the apps: the header, the Install cell, then Vault and Private notes
    // (the grid fills a column top to bottom, then the next).
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AlphabeticalAppsList.java#L387-L392)
    @Test
    fun theInstallCellComesBeforeThePrivateApps() {
        show(Fixtures.withInstallCell)

        fun position(text: String) = compose.onNodeWithText(text).getBoundsInRoot().let { it.left.value * 10_000 + it.top.value }
        assertTrue(position("Lock") < position("Install"))
        assertTrue(position("Install") < position("Vault"))
        assertTrue(position("Vault") < position("Private notes"))
        compose.onNodeWithContentDescription("Install apps to Private Space").assertExists()
    }

    // AlphabeticalAppsList.addPrivateSpaceItems: `!mPrivateApps.isEmpty()` adds the header: an unlocked space with no app has none (nor the Install cell);
    // a locked one, whose apps are not listed here, keeps its header.
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AlphabeticalAppsList.java#L364-L385)
    @Test
    fun theHeaderIsThereWhenThePrivateSpaceHasAppsOrIsLocked() {
        val noPrivateApps = Fixtures.withInstallCell.copy(others = Fixtures.withInstallCell.others.filter { it.profile != ProfileKind.PRIVATE })
        show(noPrivateApps)

        compose.onNodeWithContentDescription("Private, unlocked.").assertDoesNotExist()
        compose.onNodeWithText("Install").assertDoesNotExist()
        compose.onNodeWithText("Work apps are paused").assertExists()
    }

    @Test
    fun aLockedPrivateSpaceKeepsItsHeaderWithoutListedApps() {
        show(Fixtures.withLockedPrivate)

        compose.onNodeWithContentDescription("Private, locked.").assertExists()
    }

    // BubbleTextView.applyLabel: an inactive archive's name starts with the cloud; onInitializeAccessibilityNodeInfo gives its click the label
    // "download and restore". Its tap is the normal start (ItemClickHandler.startAppShortcutOrInfoActivity): lineage-23.0 has no other branch for it, and
    // LauncherApps.startMainActivity asks Android to restore the app.
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/BubbleTextView.java#L646-L670)
    @Test
    fun anArchivedAppShowsItsMarkAndItsTapStartsItLikeAnyApp() {
        val launched = mutableListOf<String>()
        show(Fixtures.withArchived, HomeActions(launchFrom = { entry, _ -> launched += entry.packageName }))

        compose.onAllNodesWithTag(ARCHIVED_TAG).assertCountEquals(1)
        compose.onNodeWithTag(ARCHIVED_TAG).assert(
            SemanticsMatcher("click is labelled download and restore") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "download and restore"
            }
        )
        compose.onNodeWithTag(ARCHIVED_TAG).performClick()
        assertEquals(listOf("com.example.app0"), launched)
    }

    @Test
    fun anInstalledAppHasNoArchiveMark() {
        show(Fixtures.full)

        compose.onAllNodesWithTag(ARCHIVED_TAG).assertCountEquals(0)
    }
}
