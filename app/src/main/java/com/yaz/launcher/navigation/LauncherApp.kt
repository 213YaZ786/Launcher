package com.yaz.launcher.navigation

// Ported from Store (YAZ/Store at HEAD, navigation/StoreApp.kt), itself from Files and Calculator (https://github.com/213YaZ786/Calculator, navigation/CalculatorApp.kt):
// the NavHost and PlainBack (the base kit's). One route for now, Home; the panels come with the next lot.
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.flow.first
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yaz.launcher.BuildConfig
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.activities.ActivitiesScreen
import com.yaz.launcher.feature.hidden.HiddenAppsScreen
import com.yaz.launcher.feature.home.HomeScreen
import com.yaz.launcher.feature.settings.SettingsScreen
import com.yaz.launcher.feature.setup.GuideScreen
import com.yaz.launcher.ui.component.StartRevealOverlay
import com.yaz.launcher.ui.component.StartRevealState
import com.yaz.launcher.ui.component.UpdatePrompt
import com.yaz.launcher.ui.component.startRevealHole
import org.koin.compose.koinInject

/** Long enough to be read as motion, short enough not to be waited on (SMS's navigation/SmsApp.kt, NAV_MS). */
private const val NAV_MS = 260

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val GUIDE = "guide"
    const val HIDDEN = "hidden"
    const val ACTIVITIES = "activities/{package}"

    // A route with an argument, the package name encoded in the path (https://developer.android.com/guide/navigation/design#nav-with-args).
    fun activities(packageName: String) = "activities/" + Uri.encode(packageName)
}

// Store's StoreApp (YAZ/Store at HEAD, navigation/StoreApp.kt): Home, Settings and the guide shown again from Settings' About.
// [homeSignal] goes up each time Home is pressed while the app runs (MainActivity.onNewIntent, Trebuchet's Launcher.onNewIntent
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java): every route above Home
// is left, as popBackStack(route, inclusive = false) does (https://developer.android.com/guide/navigation/backstack#pop), the animation being the pop's.
@Composable
fun LauncherApp(
    homeSignal: Int = 0,
    homeAnimated: Boolean = true,
    screenOffSignal: Int = 0,
    // Goes up each time an intent asks for the apps (ACTION_ALL_APPS, ACTION_SHOW_WORK_APPS): Launcher.showAllAppsFromIntent closeAllOpenViews
    // first, so the routes above Home are left as for a Home press; [appsTab] is the ask itself (an AdapterHolder tab), answered by the home screen.
    appsSignal: Int = 0,
    appsTab: Int? = null,
    // Goes up each time an intent asks for the settings (ACTION_APPLICATION_PREFERENCES, the gear of Android's Default apps): Settings opens.
    settingsSignal: Int = 0,
    onAppsTabShown: () -> Unit = {}
) {
    val nav = rememberNavController()
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val current by nav.currentBackStackEntryAsState()
    // True while a pop to Home must show no transition: Trebuchet's goToState(NORMAL, alreadyOnHome), instant when the home was brought to the front.
    // The NavHost's transition lambdas read it (https://developer.android.com/guide/navigation/use-graph/animate-transitions).
    var instant by remember { mutableStateOf(false) }
    LaunchedEffect(homeSignal, appsSignal) {
        if (homeSignal > 0 || appsSignal > 0) {
            instant = !homeAnimated
            nav.popBackStack(Routes.HOME, inclusive = false)
            // Cleared once the pop has settled: Home is the current route and two frames have been drawn.
            snapshotFlow { current?.destination?.route }.first { it == Routes.HOME }
            withFrameNanos { }
            withFrameNanos { }
            instant = false
        }
    }

    // Trebuchet opens its SettingsActivity for APPLICATION_PREFERENCES; here the route, from Home: what is open above Home (Hidden apps, the guide) is left
    // first, and Settings already in front stays as it is.
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/AndroidManifest-common.xml)
    LaunchedEffect(settingsSignal) {
        if (settingsSignal > 0 && nav.currentDestination?.route != Routes.SETTINGS) {
            nav.popBackStack(Routes.HOME, inclusive = false)
            nav.navigate(Routes.SETTINGS)
        }
    }

    // SMS's transitions, "the same motion as the other apps" (YAZ/SMS at HEAD, navigation/SmsApp.kt, the NavHost's four lambdas and NAV_MS = 260):
    // opening scales up from 0.94 and fades in, going back scales down and fades out. None while [instant].
    // The timing is the theme's (Material 3 Expressive's motion scheme) in place of the fixed 260 ms tween: the scale on its default spatial spring,
    // the fades on its default effects spring. Read here, since the NavHost's transition lambdas are not composable.
    val motion = MaterialTheme.motionScheme
    NavHost(
        nav,
        startDestination = Routes.HOME,
        enterTransition = { if (instant) EnterTransition.None else scaleIn(initialScale = 0.94f, animationSpec = motion.defaultSpatialSpec()) + fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        exitTransition = { if (instant) ExitTransition.None else fadeOut(animationSpec = motion.defaultEffectsSpec()) },
        popEnterTransition = { if (instant) EnterTransition.None else fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        popExitTransition = { if (instant) ExitTransition.None else scaleOut(targetScale = 0.94f, animationSpec = motion.defaultSpatialSpec()) + fadeOut(animationSpec = motion.defaultEffectsSpec()) }
    ) {
        composable(Routes.HOME) {
            // The guide opens by itself at the first start, over Home, and stays drawn while Home opens from the Start button outward.
            // Reopened from Settings, About, it is its own route (below), where Done just goes back.
            // Ported from MainTabs of
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L362-L372
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L426-L453
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L549-L570
            // not ported: PredictiveBackHandler (predictive back stays off; GuideScreen's own BackHandler closes the guide)
            // not ported: go and openAccounts (the tab Frontr opens after its guide; Launcher has Home alone)
            // not ported: accounts (Frontr opens its guide only for someone who follows nobody; Launcher's guide waits for setupDone alone)
            // not ported: BuildConfig.DEBUG in UpdatePrompt's test (Launcher's debug build keeps its update check, as before)
            // not ported: Readable (Frontr's reading width; GuideContent keeps its 720 dp block itself)
            // not ported: glassGround on the Surface (GuideContent draws its own ground, the home being the wallpaper)
            // Saveable, so turning the device keeps it open.
            var showWelcome by rememberSaveable { mutableStateOf(!store.current.setupDone) }

            // The guide stays drawn while Home opens from the Start button outward. Not saved: a turn of the screen ends it.
            val startReveal = remember { StartRevealState() }
            var revealing by remember { mutableStateOf(false) }
            LaunchedEffect(revealing) {
                if (revealing) startReveal.startRipple { revealing = false }
            }

            // [origin] is the Start button's centre, null when the guide closes any other way (back).
            fun closeWelcome(origin: Offset? = null) {
                showWelcome = false
                if (!store.current.setupDone) store.update { it.copy(setupDone = true) }
                if (origin != null && origin != Offset.Unspecified) {
                    startReveal.origin = origin
                    startReveal.currentPlayTime = 0f
                    revealing = true
                }
            }

            Box(Modifier.fillMaxSize()) {
                HomeScreen(
                    homeSignal = homeSignal,
                    homeAnimated = homeAnimated,
                    screenOffSignal = screenOffSignal,
                    appsTab = appsTab,
                    onAppsTabShown = onAppsTabShown,
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                    onActivities = { nav.navigate(Routes.activities(it)) }
                )
                // The update kit's check, once per launch of the process (Calculator's CalculatorApp.kt); never over the guide.
                if (!showWelcome) UpdatePrompt(settings.updates, BuildConfig.VERSION_NAME)

                // Above Home. A Surface also stops touches from reaching the screen underneath. While the reveal runs, a hole opens in it.
                if (showWelcome || revealing) {
                    Surface(
                        Modifier
                            .fillMaxSize()
                            .then(if (revealing) Modifier.startRevealHole(startReveal) else Modifier),
                        color = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground
                    ) {
                        GuideScreen(
                            onFinish = { closeWelcome() },
                            onStart = { origin -> closeWelcome(origin) }
                        )
                    }
                }
                // The sparkle ripple over the guide and Home, gone with the reveal.
                if (revealing) StartRevealOverlay(startReveal)
            }
        }
        composable(Routes.SETTINGS) {
            // No back arrow on Settings, Hidden apps and Activities: the system's Back (PlainBack below) and Home leave them.
            SettingsScreen(
                onGuide = { nav.navigate(Routes.GUIDE) },
                onHidden = { nav.navigate(Routes.HIDDEN) }
            )
        }
        composable(Routes.HIDDEN) {
            HiddenAppsScreen()
        }
        // The package is the route's argument, a string Navigation decodes (https://developer.android.com/guide/navigation/design#nav-with-args).
        composable(Routes.ACTIVITIES, arguments = listOf(navArgument("package") { type = NavType.StringType })) { entry ->
            ActivitiesScreen(entry.arguments?.getString("package").orEmpty())
        }
        composable(Routes.GUIDE) {
            GuideScreen(onFinish = { nav.popBackStack() })
        }
    }
    PlainBack(nav)
}
