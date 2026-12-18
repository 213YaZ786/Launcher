package com.yaz.launcher.data.settings

// Point 60: Apps always keeps a gesture, as the model's all apps is reachable from the home whatever is set (getTargetState goes from NORMAL to
// ALL_APPS and never removes it; OptionsPopupView.getOptions always lists all apps):
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/OptionsPopupView.java#getOptions
// Every gesture and kind from every state of the three gestures, then the swaps, then a stored file without Apps (Robolectric for the files directory,
// https://robolectric.org/), then the options each gesture's dialog offers.
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class PanelGestureTest {

    private val A = PanelKind.APPS
    private val R = PanelKind.RECENTS
    private val N = PanelKind.NONE

    private fun of(left: PanelKind, right: PanelKind, up: PanelKind) = Settings(swipeLeft = left, swipeRight = right, swipeUp = up)

    private fun Settings.triple() = Triple(swipeLeft, swipeRight, swipeUp)

    // Every state a panel can sit in: each panel on at most one gesture.
    private val states: List<Settings> = PanelKind.entries.flatMap { l ->
        PanelKind.entries.flatMap { r ->
            PanelKind.entries.mapNotNull { u ->
                val set = listOf(l, r, u).filter { it != N }
                if (set.size == set.toSet().size) of(l, r, u) else null
            }
        }
    }

    @Test
    fun appsKeepsAGestureForEveryGestureKindAndState() {
        for (state in states.filter { s -> Swipe.entries.any { s.panelOf(it) == A } }) {
            for (swipe in Swipe.entries) for (kind in PanelKind.entries) {
                val after = state.withPanel(swipe, kind)
                assertEquals("$state $swipe $kind", 1, Swipe.entries.count { after.panelOf(it) == A })
            }
        }
    }

    @Test
    fun nothingIsNeverSetOnTheGestureHoldingApps() {
        val state = of(A, N, R)
        assertEquals(state, state.withPanel(Swipe.LEFT, N))
        assertEquals(of(N, A, R).triple(), of(N, A, R).withPanel(Swipe.RIGHT, N).triple())
    }

    @Test
    fun recentsOnTheAppsGestureSwapsTheTwo() {
        // Apps takes the gesture Recents left.
        assertEquals(of(R, N, A).triple(), of(A, N, R).withPanel(Swipe.LEFT, R).triple())
        assertEquals(of(R, A, N).triple(), of(A, R, N).withPanel(Swipe.LEFT, R).triple())
        assertEquals(of(N, R, A).triple(), of(N, A, R).withPanel(Swipe.RIGHT, R).triple())
        // No Recents: the swipe up if free, else the first free one.
        assertEquals(of(R, N, A).triple(), of(A, N, N).withPanel(Swipe.LEFT, R).triple())
        assertEquals(of(N, R, A).triple(), of(N, A, N).withPanel(Swipe.RIGHT, R).triple())
        assertEquals(of(A, N, R).triple(), of(N, N, A).withPanel(Swipe.UP, R).triple())
        assertEquals(of(A, N, R).triple(), of(A, N, N).withPanel(Swipe.UP, A).withPanel(Swipe.UP, R).triple())
    }

    @Test
    fun appsChosenOnAnotherGestureLeavesTheFirst() {
        assertEquals(of(N, A, R).triple(), of(A, N, R).withPanel(Swipe.RIGHT, A).triple())
        // Apps on the gesture Recents holds: Recents has none left, as any panel a choice replaces.
        assertEquals(of(N, N, A).triple(), of(A, N, R).withPanel(Swipe.UP, A).triple())
    }

    @Test
    fun recentsOnAnotherGestureLeavesAppsAlone() {
        assertEquals(of(A, R, N).triple(), of(A, N, R).withPanel(Swipe.RIGHT, R).triple())
        assertEquals(of(A, N, N).triple(), of(A, N, R).withPanel(Swipe.UP, N).triple())
    }

    @Test
    fun aSettingsWithoutAppsGetsItOnTheSwipeUpIfFreeElseTheFirstFree() {
        assertEquals(of(N, N, A).triple(), of(N, N, N).getTargetState(null).triple())
        assertEquals(of(R, N, A).triple(), of(R, N, N).getTargetState(null).triple())
        assertEquals(of(A, N, R).triple(), of(N, N, R).getTargetState(null).triple())
        // A damaged file with Recents on every gesture: Apps takes the swipe up.
        assertEquals(of(R, R, A).triple(), of(R, R, R).getTargetState(null).triple())
        val kept = of(R, A, N)
        assertEquals(kept, kept.getTargetState(null))
    }

    @Test
    fun aStoredFileWithoutAppsIsReadBackWithApps() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = File(context.filesDir, "settings.json")
        file.delete()
        file.writeText("""{"swipeLeft":"NONE","swipeRight":"NONE","swipeUp":"NONE"}""")
        assertEquals(of(N, N, A).triple(), SettingsStore(context).current.triple())
        file.writeText("""{"swipeLeft":"NONE","swipeRight":"NONE","swipeUp":"RECENTS"}""")
        assertEquals(of(A, N, R).triple(), SettingsStore(context).current.triple())
        file.delete()
    }

    @Test
    fun theDialogOfTheAppsGestureOffersAppsAndRecentsTheOthersAlsoNothing() {
        val settings = of(A, N, R)
        assertEquals(listOf(A, R), settings.getOptions(Swipe.LEFT))
        assertEquals(listOf(A, R, N), settings.getOptions(Swipe.RIGHT))
        assertEquals(listOf(A, R, N), settings.getOptions(Swipe.UP))
        assertFalse(settings.getOptions(Swipe.LEFT).contains(N))
        assertTrue(of(N, A, R).getOptions(Swipe.RIGHT).none { it == N })
    }
}
