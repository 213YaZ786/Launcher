package com.yaz.launcher.navigation

// Ported from Store (YAZ/Store at HEAD, navigation/StoreApp.kt), itself from Files and Calculator (https://github.com/213YaZ786/Calculator, navigation/CalculatorApp.kt):
// Home alone: Settings, Hidden apps, Activities and the guide reopened from Settings are SettingsActivity's, a window of their own, as
// Trebuchet's settings activity.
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.yaz.launcher.data.apps.DefaultHome
import com.yaz.launcher.BuildConfig
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.home.HomeScreen
import com.yaz.launcher.feature.setup.GuideScreen
import com.yaz.launcher.ui.component.StartRevealOverlay
import com.yaz.launcher.ui.component.StartRevealState
import com.yaz.launcher.ui.component.UpdatePrompt
import com.yaz.launcher.ui.component.startRevealHole
import org.koin.compose.koinInject

// Store's StoreApp (YAZ/Store at HEAD, navigation/StoreApp.kt): Home, with the guide over it at the first start.
// [homeSignal] goes up each time Home is pressed while the app runs (MainActivity.onNewIntent, Trebuchet's Launcher.onNewIntent
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#onNewIntent): the home
// screen closes its panel.
@Composable
fun LauncherApp(
    homeSignal: Int = 0,
    homeAnimated: Boolean = true,
    screenOffSignal: Int = 0,
    // An intent's ask for the apps (ACTION_ALL_APPS, ACTION_SHOW_WORK_APPS): the tab (an AdapterHolder tab), answered by the home screen.
    appsTab: Int? = null,
    onAppsTabShown: () -> Unit = {}
) {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()

    // The guide opens by itself at the first start, over Home, and stays drawn while Home opens from the Start button outward.
    // Reopened from Settings, About, it is a page of SettingsActivity, where Done just goes back.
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
    // Point 42: at each start while the home role is not held, the guide shows over Home with its Home tile left, as the first run's does; a refusal
    // of the role keeps Launcher.onActivityResult's toast (AppActions.onActivityResult, REQUEST_HOME_ROLE, set in the guide's own launcher).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onActivityResult
    // not ported: onActivityResult's pending result and the workspace load wait (in data/apps/AppActions.kt#onActivityResult)
    val context = LocalContext.current
    var showWelcome by rememberSaveable { mutableStateOf(!store.current.setupDone || !DefaultHome.held(context)) }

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
            onAppsTabShown = onAppsTabShown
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
