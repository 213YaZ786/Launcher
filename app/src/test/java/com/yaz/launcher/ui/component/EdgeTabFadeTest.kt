package com.yaz.launcher.ui.component

// The edge tab's window fades in and out as the platform fades a window (requests.md point 49): the style it takes names android:anim/fade_in and
// fade_out, the window carries it as its windowAnimations.
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/fade_in.xml
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/fade_out.xml
import android.app.Application
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
@OptIn(ExperimentalTestApi::class)
class EdgeTabFadeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theStyleNamesThePlatformsFades() {
        val attrs = intArrayOf(android.R.attr.windowEnterAnimation, android.R.attr.windowExitAnimation)
        val array = compose.activity.obtainStyledAttributes(R.style.EdgeTabWindowAnimation, attrs)
        try {
            assertEquals(android.R.anim.fade_in, array.getResourceId(0, 0))
            assertEquals(android.R.anim.fade_out, array.getResourceId(1, 0))
        } finally {
            array.recycle()
        }
    }

    @Test
    fun theTabsWindowCarriesIt() {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) { EdgeTab(true, 30, "Apps", true, {}) }
        }
        compose.waitForIdle()
        val owner = compose.onNode(isDialog()).fetchSemanticsNode().root as View
        val window = (owner.parent as? DialogWindowProvider)?.window
        assertNotNull(window)
        assertEquals(R.style.EdgeTabWindowAnimation, window!!.attributes.windowAnimations)
    }
}
