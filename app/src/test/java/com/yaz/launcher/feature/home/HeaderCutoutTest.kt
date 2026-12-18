package com.yaz.launcher.feature.home

// Point 59: the header stands under a display cut-out, as ExpandedShadeHeader stands under the collapsed one, and nothing of it sits in the
// cut-out's band. CutoutAwareShadeHeader lays the collapsed header's halves beside the cut-out; the expanded header, which this one follows, is
// below it (its Column starts after the band):
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/ShadeHeader.kt#CutoutAwareShadeHeader
// The cut-out is given to the activity's decor view as HomeBandTouchTest gives its bands, with ViewCompat.dispatchApplyWindowInsets
// (https://developer.android.com/develop/ui/compose/system/insets), a DisplayCutoutCompat built from its safe insets and bounding rectangles
// (https://developer.android.com/reference/androidx/core/view/DisplayCutoutCompat).
import android.app.Application
import android.graphics.Rect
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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// The phone's width in pixels at 420 dpi (411 dp), the cut-out's height, a camera hole in the middle and one in the corner.
const val CUTOUT_HEIGHT = 96

/** The insets of a phone with a camera hole at the top, in the middle ([centre]) or in the start corner, the status bar hidden as on the home. */
fun cutoutInsets(centre: Boolean): WindowInsetsCompat {
    val width = 1079
    val hole = if (centre) Rect(width / 2 - 48, 0, width / 2 + 48, CUTOUT_HEIGHT) else Rect(24, 0, 24 + 96, CUTOUT_HEIGHT)
    val safeInsets = Rect(0, CUTOUT_HEIGHT, 0, 0)
    return WindowInsetsCompat.Builder()
        .setDisplayCutout(DisplayCutoutCompat(safeInsets, listOf(hole)))
        .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, CUTOUT_HEIGHT, 0, 0))
        .build()
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class HeaderCutoutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun headerTopWith(centre: Boolean): Float {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeContent(Fixtures.full, ThemeMode.SYSTEM, HomeActions(), initial = Panel.RIGHT)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, cutoutInsets(centre)) }
        compose.waitForIdle()
        // The header's gear is the first of the two "Settings" nodes (the Apps panel's last row is the other).
        return compose.onAllNodesWithContentDescription("Settings").onFirst().getUnclippedBoundsInRoot().top.value
    }

    private val cutoutBottom: Float get() = (CUTOUT_HEIGHT / RuntimeEnvironment.getApplication().resources.displayMetrics.density)

    @Test
    fun theHeaderIsUnderACentreCutout() {
        val top = headerTopWith(centre = true)
        assertTrue("header top $top, cut-out bottom $cutoutBottom", top >= cutoutBottom)
    }

    @Test
    fun theHeaderIsUnderACornerCutout() {
        val top = headerTopWith(centre = false)
        assertTrue("header top $top, cut-out bottom $cutoutBottom", top >= cutoutBottom)
    }
}
