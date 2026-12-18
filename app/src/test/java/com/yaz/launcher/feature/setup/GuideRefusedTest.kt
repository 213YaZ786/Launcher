package com.yaz.launcher.feature.setup

// Requests.md point 34: the guide's home role request refused. Launcher.onActivityResult, REQUEST_HOME_ROLE: "if (resultCode != RESULT_OK)" the toast
// set_default_home_app with the app's name; a grant shows none.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onActivityResult
// Set up as GuideStartTest does (Koin's startKoin with the app's module, ShadowRoleManager, the request read with ShadowActivity's
// getNextStartedActivityForResult and answered with receiveResult), the toast read from ShadowToast.
import android.app.Activity
import android.app.Application
import android.app.role.RoleManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.R
import com.yaz.launcher.di.appModule
import com.yaz.launcher.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class GuideRefusedTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
        shadowOf(compose.activity.application.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_HOME)
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The guide's mark never rests: the clock is moved by hand.
    private fun answerStart(resultCode: Int) {
        compose.mainClock.autoAdvance = false
        compose.activity.setContent { AppTheme(darkTheme = false, dynamicColor = false) { GuideScreen(onFinish = {}) } }
        compose.mainClock.advanceTimeBy(500L)
        compose.onNodeWithContentDescription("Start").performClick()
        compose.mainClock.advanceTimeBy(500L)
        val request = shadowOf(compose.activity).nextStartedActivityForResult
        shadowOf(compose.activity).receiveResult(request.intent, resultCode, Intent())
        compose.mainClock.advanceTimeBy(500L)
    }

    @Test
    fun theHomeRoleRefusedInTheGuideShowsTheToast() {
        answerStart(Activity.RESULT_CANCELED)
        assertEquals(
            compose.activity.getString(R.string.set_default_home_app, compose.activity.getString(R.string.app_name)),
            ShadowToast.getTextOfLatestToast()
        )
    }

    @Test
    fun theHomeRoleGrantedInTheGuideShowsNoToast() {
        answerStart(Activity.RESULT_OK)
        assertNull(ShadowToast.getLatestToast())
    }
}
