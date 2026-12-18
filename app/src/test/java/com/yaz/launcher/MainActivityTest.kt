package com.yaz.launcher

// The home activity's window, orientation and Home press, read on the activity itself, one test per attribute (requests.md points 19, 20 and 23).
// The activity is built as Robolectric's own tests build one (Robolectric.buildActivity, create, start, resume,
// https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/android/controller/ActivityControllerTest.java),
// Koin started with the app's module as in Koin's Android test documentation (https://insert-koin.io/docs/reference/koin-test/testing). The model's
// rules read: Launcher.onCreate sets SOFT_INPUT_ADJUST_NOTHING; RotationHelper.notifyChange asks SCREEN_ORIENTATION_NOSENSOR unless the setting is on
// or the display is a tablet (UNSPECIFIED); Launcher.onNewIntent animates with StatefulActivity.shouldAnimateStateChange, isStarted.
import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.di.appModule
import com.yaz.launcher.feature.home.RotationHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class MainActivityTest {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(RuntimeEnvironment.getApplication())
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val store: SettingsStore get() = GlobalContext.get().get()

    private fun home(qualifiers: String): ActivityController<MainActivity> {
        RuntimeEnvironment.setQualifiers(qualifiers)
        // Not made visible: the guide's mark animates for ever, and a window attached keeps Choreographer's frames coming, which never lets the
        // test's looper go idle. The activity is created, started and resumed, its window attributes and requests are all that is read.
        return Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
    }

    private val phone = "w411dp-h914dp-420dpi"
    private val tablet = "w800dp-h1280dp-240dpi"

    // The second filter, MAIN with INFO: getLaunchIntentForPackage (Store's Open) finds the home, and no launcher lists it (CATEGORY_LAUNCHER).
    // ApplicationPackageManager.getLaunchIntentForPackage reads CATEGORY_INFO first, then CATEGORY_LAUNCHER:
    // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/app/ApplicationPackageManager.java
    @Test
    fun theHomeIsFoundByItsPackageAndListedByNoLauncher() {
        val context = RuntimeEnvironment.getApplication()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertEquals(MainActivity::class.java.name, launch?.component?.className)
        assertTrue(launch!!.hasCategory(Intent.CATEGORY_INFO))
        val listed = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0
        )
        assertTrue(listed.isEmpty())
    }

    // Launcher.onCreate: getWindow().setSoftInputMode(LayoutParams.SOFT_INPUT_ADJUST_NOTHING).
    @Test
    fun theWindowAdjustsNothingForTheKeyboard() {
        val activity = home(phone).get()
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            activity.window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
    }

    // A phone with the setting off: RotationHelper asks SCREEN_ORIENTATION_NOSENSOR. The setting is written off: its default reads
    // DisplayMetrics.DENSITY_DEVICE_STABLE, the device's own density, which Robolectric fixes at 160 for every qualifier, so a phone would read as a tablet.
    @Test
    fun aPhoneStaysUprightWhileRotationIsOff() {
        store.update { it.copy(allowRotation = false) }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR, home(phone).get().requestedOrientation)
    }

    // getAllowRotationDefaultValue's arithmetic: the smallest side in dp at the stable density against 600 dp
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#getAllowRotationDefaultValue).
    @Test
    fun theDefaultIsOffUnder600DpAndOnFrom() {
        assertTrue(RotationHelper.dpiFromPx(1080f, 420) < RotationHelper.MIN_TABLET_WIDTH)
        assertTrue(RotationHelper.dpiFromPx(1920f, 240) >= RotationHelper.MIN_TABLET_WIDTH)
    }

    // The setting on, chosen in Settings while the home exists: UNSPECIFIED, at once, and NOSENSOR again when it is turned off.
    @Test
    fun aPhoneTurnsWhenRotationIsOnAndUprightAgainWhenOff() {
        val activity = home(phone).get()
        store.update { it.copy(allowRotation = true) }
        ShadowLooper.idleMainLooper()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
        store.update { it.copy(allowRotation = false) }
        ShadowLooper.idleMainLooper()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR, activity.requestedOrientation)
    }

    // The setting chosen before the home starts.
    @Test
    fun aPhoneStartsTurningWhenRotationWasAlreadyOn() {
        store.update { it.copy(allowRotation = true) }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, home(phone).get().requestedOrientation)
    }

    // A tablet turns whatever the setting says (mIgnoreAutoRotateSettings).
    @Test
    fun aTabletTurnsWhateverTheSettingSays() {
        store.update { it.copy(allowRotation = false) }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, home(tablet).get().requestedOrientation)
    }

    // Launcher.onNewIntent: goToState(NORMAL, shouldAnimateStateChange()), isStarted: the home started and its dialog's focus apart, Home animates.
    @Test
    fun homePressedWhileStartedAnimatesWhateverHoldsTheFocus() {
        val controller = home(phone)
        val activity = controller.get()
        // A menu is open: its dialog has the window focus, the activity's window has not (22.2 snapped here); no window is attached in this test.
        assertFalse(activity.hasWindowFocus())
        controller.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        assertTrue(activity.homeAnimated)
    }

    // Home brought from another app: the activity is stopped when the intent arrives, the panels snap shut (the system animates the way home).
    @Test
    fun homePressedFromAnotherAppSnaps() {
        val controller = home(phone)
        controller.pause().stop()
        val activity = controller.get()
        controller.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        assertFalse(activity.homeAnimated)
    }
}
