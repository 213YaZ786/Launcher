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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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

/**
 * The pages, from the root [args] name (Settings when none), with the motion the app had between them: SMS's transitions on Material 3
 * Expressive's motion scheme, opening scales up from 0.94 and fades in, going back scales down and fades out. No back arrow on Settings, Hidden
 * apps and Activities: the system's Back (PlainBack after the NavHost, predictive back off) leaves them, and leaves the window from its first page.
 * not ported: instant (the home's signals, MainActivity's; this window has none)
 */
@Composable
fun SettingsApp(args: Bundle = Bundle()) {
    val nav = rememberNavController()
    val root = remember(args) { args.getString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY)?.takeIf { it in ROOTS } ?: Routes.SETTINGS }
    // Activities opened as the root takes its package from the args: the route's default argument.
    val packageName = remember(args) { args.getString(Routes.PACKAGE).orEmpty() }
    val motion = MaterialTheme.motionScheme
    NavHost(
        nav,
        startDestination = root,
        enterTransition = { scaleIn(initialScale = 0.94f, animationSpec = motion.defaultSpatialSpec()) + fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        exitTransition = { fadeOut(animationSpec = motion.defaultEffectsSpec()) },
        popEnterTransition = { fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        popExitTransition = { scaleOut(targetScale = 0.94f, animationSpec = motion.defaultSpatialSpec()) + fadeOut(animationSpec = motion.defaultEffectsSpec()) }
    ) {
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onGuide = { nav.navigate(Routes.GUIDE) },
                onHidden = { nav.navigate(Routes.HIDDEN) }
            )
        }
        composable(Routes.HIDDEN) {
            HiddenAppsScreen()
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
