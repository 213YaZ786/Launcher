package com.yaz.launcher

// Settings in a window of its own, as Trebuchet's settings activity: Settings, Hidden apps, Activities and the guide reopened from About, in an
// opaque window over the home (requests.md point 12: drawn as a route of the home's translucent window, Settings let the closing panel, its
// blur and the edge tabs show through it). Ported from
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/settings/SettingsActivity.java#onCreate
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/settings/SettingsActivity.java#startPreference
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/MainActivity.kt#onCreate
// the model's start and stop of https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/MainActivity.kt#L74-L80
// the routes, the NavHost's motion and its Settings routes, moved from
// https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/navigation/LauncherApp.kt#L53-L62
// https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/navigation/LauncherApp.kt#L110-L122
// https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/navigation/LauncherApp.kt#L189-L207
// not ported: onPreferenceStartFragment, onPreferenceStartScreen, onOptionsItemSelected, LauncherSettingsFragment (Trebuchet's preference UI; Settings here is the kit's SettingsTiles page)
// not ported: receive (Frontr's links; Settings takes none)
// not ported: activities (the package travels in the args, Trebuchet's EXTRA_FRAGMENT_ARGS), HOME (the home stays MainActivity's)
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.feature.activities.ActivitiesScreen
import com.yaz.launcher.feature.hidden.HiddenAppsScreen
import com.yaz.launcher.feature.settings.SettingsScreen
import com.yaz.launcher.feature.setup.GuideScreen
import com.yaz.launcher.navigation.PlainBack
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.glassGround
import com.yaz.launcher.ui.theme.AppSurface
import org.koin.android.ext.android.inject

object Routes {
    const val SETTINGS = "settings"
    const val GUIDE = "guide"
    const val HIDDEN = "hidden"
    // The package of Activities, the route's argument.
    const val PACKAGE = "package"
    const val ACTIVITIES = "activities/{package}"
}

// The pages a root may name; any other opens Settings.
private val ROOTS = setOf(Routes.SETTINGS, Routes.HIDDEN, Routes.ACTIVITIES, Routes.GUIDE)

/** Launcher's settings: its pages in a window of their own over the home. */
class SettingsActivity : ComponentActivity() {

    private val model: LauncherModel by inject()

    // Frontr's MainActivity.onCreate (enableEdgeToEdge first, then the app's theme and glass, AppSurface here, with the page's ground at the
    // window's root) around Trebuchet's SettingsActivity.onCreate (the content with its root and args, edge to edge).
    // not ported: setActionBar and setDisplayHomeAsUpEnabled (no action bar and no back arrow: each page's title is its own, the system's Back leaves)
    // not ported: EXTRA_FRAGMENT_HIGHLIGHT_KEY (no search to highlight a setting from)
    // not ported: the savedInstanceState test (the NavHost restores its own pages, as the fragment manager restores its fragment there)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // As the home: the model follows this window's ON_START and ON_STOP too (LauncherModel.start counts its owners), so Hidden apps shows an
        // app unhidden at once while the home is stopped behind it.
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> model.start(this)
                Lifecycle.Event.ON_STOP -> model.stop(this)
                else -> Unit
            }
        })
        val args = fragmentArgs(intent)
        setContent {
            AppSurface { SettingsWindow { SettingsApp(args) } }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }

    companion object {
        // Trebuchet's extras: the page's args, and the root page (PreferenceFragmentCompat.ARG_PREFERENCE_ROOT's value).
        const val EXTRA_FRAGMENT_ARGS = ":settings:fragment_args"
        const val EXTRA_FRAGMENT_ROOT_KEY = "androidx.preference.PreferenceFragmentCompat.PREFERENCE_ROOT"

        // SettingsActivity.startPreference: a page opened in a new SettingsActivity with its args, here from the home (Activities, from an app's
        // long press). Its flags are OptionsPopupView.startSettings', which starts Settings from the home: NEW_TASK puts Settings in a task of its
        // own, never on the home's (taskAffinity "", clearTaskOnLaunch), and CLEAR_TASK clears a Settings task left behind, so it opens on its page.
        // not ported: isStateSaved and the DialogFragment branch (no fragments), the fragment and key parameters (one NavHost reads its root from args)
        fun startPreference(launcher: Context, args: Bundle): Boolean {
            launcher.startActivity(
                Intent(launcher, SettingsActivity::class.java)
                    .putExtra(EXTRA_FRAGMENT_ARGS, args)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            return true
        }
    }
}

/**
 * SettingsActivity.onCreate's reading of the intent: the args of the page, with the root page put in them. The door other apps have,
 * APPLICATION_PREFERENCES (the gear beside the home app in Android's Default apps), opens Settings itself whatever it carries; with
 * intentMatchingFlags="enforceIntentFilter" no other app reaches this activity without that action.
 */
internal fun fragmentArgs(intent: Intent): Bundle {
    if (intent.action == Intent.ACTION_APPLICATION_PREFERENCES) return Bundle()
    var args = intent.getBundleExtra(SettingsActivity.EXTRA_FRAGMENT_ARGS)
    if (args == null) {
        args = Bundle()
    }
    val root = intent.getStringExtra(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY)
    if (!TextUtils.isEmpty(root)) {
        args.putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, root)
    }
    return args
}

/**
 * The root of the settings window: the page's ground with its ambient light under everything (Frontr's MainActivity.onCreate), so no page
 * shows what lies behind the window while it moves. The home's window paints none: it is the wallpaper.
 */
@Composable
fun SettingsWindow(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().glassGround(LocalGlass.current, MaterialTheme.colorScheme.background)) {
        content()
    }
}

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/interpolator/fast_out_extra_slow_in.xml
// pathInterpolator, pathData "M 0,0 C 0.05, 0, 0.133333, 0.06, 0.166666, 0.4 C 0.208333, 0.82, 0.25, 1, 1, 1"
internal val fast_out_extra_slow_in: Easing = PathEasing(
    Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
        cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
    }
)

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_open_enter.xml
// not ported: extend (the platform's edge extension of a window animation, no Compose counterpart)
internal const val activity_open_enter_fromXDelta = 96
internal const val activity_open_enter_toXDelta = 0
internal val activity_open_enter_alpha = tween<Float>(durationMillis = 83, delayMillis = 50, easing = LinearEasing) // fromAlpha 0, toAlpha 1.0, startOffset 50, duration 83
internal val activity_open_enter_translate = tween<IntOffset>(durationMillis = 450, easing = fast_out_extra_slow_in)

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/interpolator/standard_accelerate.xml
// controlX1 0.3, controlY1 0, controlX2 1, controlY2 1 (the cubic-bezier of the exit's alpha, 1.0 to 1.0)
internal val standard_accelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_open_exit.xml
// not ported: extend (the platform's edge extension of a window animation, no Compose counterpart)
internal const val activity_open_exit_fromXDelta = 0
internal const val activity_open_exit_toXDelta = -96
internal val activity_open_exit_alpha = tween<Float>(durationMillis = 450, delayMillis = 0, easing = standard_accelerate) // fromAlpha 1.0, toAlpha 1.0, startOffset 0
internal val activity_open_exit_translate = tween<IntOffset>(durationMillis = 450, easing = fast_out_extra_slow_in)

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_close_enter.xml
// not ported: extend (the platform's edge extension of a window animation, no Compose counterpart)
internal const val activity_close_enter_fromXDelta = -96
internal const val activity_close_enter_toXDelta = 0
internal val activity_close_enter_alpha = tween<Float>(durationMillis = 450, delayMillis = 0, easing = LinearEasing) // fromAlpha 1.0, toAlpha 1.0, startOffset 0
internal val activity_close_enter_translate = tween<IntOffset>(durationMillis = 450, easing = fast_out_extra_slow_in)

// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_close_exit.xml
// not ported: extend (the platform's edge extension of a window animation, no Compose counterpart)
internal const val activity_close_exit_fromXDelta = 0
internal const val activity_close_exit_toXDelta = 96
internal val activity_close_exit_alpha = tween<Float>(durationMillis = 83, delayMillis = 35, easing = LinearEasing) // fromAlpha 1.0, toAlpha 0.0, startOffset 35, duration 83
internal val activity_close_exit_translate = tween<IntOffset>(durationMillis = 450, easing = fast_out_extra_slow_in)

/**
 * The pages, from the root [args] name (Settings when none), with the platform's activity transitions between them (point 43). No back arrow on Settings, Hidden
 * apps and Activities: the system's Back (PlainBack after the NavHost, predictive back off) leaves them, and leaves the window from its first page.
 * not ported: instant (the home's signals, MainActivity's; this window has none)
 */
@Composable
fun SettingsApp(args: Bundle = Bundle()) {
    val nav = rememberNavController()
    val root = remember(args) { args.getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY)?.takeIf { it in ROOTS } ?: Routes.SETTINGS }
    // Activities opened as the root takes its package from the args: the route's default argument.
    val packageName = remember(args) { args.getString(Routes.PACKAGE).orEmpty() }
    // The XML's dp read at this screen's density, as https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_open_enter.xml
    // writes its fromXDelta (96dp). The platform does not mirror a translate in right-to-left, so neither do these offsets.
    // The system removing animations (ANIMATOR_DURATION_SCALE 0) is honoured by Compose's own clock: no code.
    val density = LocalDensity.current
    NavHost(
        nav,
        startDestination = root,
        enterTransition = {
            slideInHorizontally(activity_open_enter_translate) { with(density) { activity_open_enter_fromXDelta.dp.roundToPx() } } +
                fadeIn(activity_open_enter_alpha, initialAlpha = 0f)
        },
        exitTransition = {
            slideOutHorizontally(activity_open_exit_translate) { with(density) { activity_open_exit_toXDelta.dp.roundToPx() } } +
                fadeOut(activity_open_exit_alpha, targetAlpha = 1.0f)
        },
        popEnterTransition = {
            slideInHorizontally(activity_close_enter_translate) { with(density) { activity_close_enter_fromXDelta.dp.roundToPx() } } +
                fadeIn(activity_close_enter_alpha, initialAlpha = 1.0f)
        },
        popExitTransition = {
            slideOutHorizontally(activity_close_exit_translate) { with(density) { activity_close_exit_toXDelta.dp.roundToPx() } } +
                fadeOut(activity_close_exit_alpha, targetAlpha = 0.0f)
        }
    ) {
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onGuide = { nav.navigate(Routes.GUIDE) },
                onHidden = { nav.navigate(Routes.HIDDEN) }
            )
        }
        composable(Routes.HIDDEN) {
            // A cancelled lock screen leaves the page, back to Settings.
            HiddenAppsScreen(onLeave = { nav.popBackStack() })
        }
        // The package is the route's argument, a string Navigation decodes.
        composable(Routes.ACTIVITIES, arguments = listOf(navArgument(Routes.PACKAGE) { type = NavType.StringType; defaultValue = packageName })) { entry ->
            ActivitiesScreen(entry.arguments?.getString(Routes.PACKAGE).orEmpty())
        }
        // Reopened from Settings, About: Done goes back to Settings.
        composable(Routes.GUIDE) {
            GuideScreen(onFinish = { nav.popBackStack() })
        }
    }
    PlainBack(nav)
}
