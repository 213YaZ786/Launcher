package com.yaz.launcher

// Ported from Store (YAZ/Store at HEAD, MainActivity.kt), itself from Files and Calculator (https://github.com/213YaZ786/Calculator, MainActivity.kt).
// The model starts and stops with the activity's ON_START and ON_STOP (Lifecycle's observer,
// https://developer.android.com/topic/libraries/architecture/lifecycle#lc), so nothing listens while another app is in front.
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.app.WallpaperManager.FLAG_SYSTEM
import android.app.WallpaperManager.OnColorsChangedListener
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.lifecycle.lifecycleScope
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.home.RotationHelper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Window
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.Executors
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.feature.home.AdapterHolder
import com.yaz.launcher.navigation.LauncherApp
import com.yaz.launcher.ui.theme.AppSurface
import org.koin.android.ext.android.inject

/** Intent.ACTION_SHOW_WORK_APPS, hidden from the SDK: the intent the work profile's launcher shortcut sends the home app. */
private const val ACTION_SHOW_WORK_APPS = "android.intent.action.SHOW_WORK_APPS"

/** Launcher, the home screen; its settings are SettingsActivity's. */
class MainActivity : ComponentActivity() {

    private val model: LauncherModel by inject()
    private val store: SettingsStore by inject()

    // Launcher.mRotationHelper = new RotationHelper(this): the home's orientation (point 20).
    private val rotationHelper = RotationHelper(this) { store.current.allowRotation }

    // How many times Home was pressed while the app was running; a state, so the screens that read it react (Compose state,
    // https://developer.android.com/develop/ui/compose/state).
    private var homeSignal by mutableIntStateOf(0)

    // How many times the screen went off while the app existed (ScreenOnTracker); only the home screen reads it.
    private var screenOffSignal by mutableIntStateOf(0)

    // Whether the screens may animate the last Home press: Trebuchet's alreadyOnHome, false when the system brings the home to the front.
    internal var homeAnimated by mutableStateOf(true)
        private set

    // The apps asked for by an intent (ACTION_ALL_APPS, ACTION_SHOW_WORK_APPS) and not yet answered by the home screen: the request opens the
    // panel (the home screen clears it).
    private var appsTab by mutableStateOf<Int?>(null)

    // Store's MainActivity.onCreate.
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> model.start(this)
                Lifecycle.Event.ON_STOP -> model.stop(this)
                else -> Unit
            }
        })
        // Launcher.onCreate: getWindow().setSoftInputMode(LayoutParams.SOFT_INPUT_ADJUST_NOTHING), after mRotationHelper.initialize(); the manifest's
        // adjustPan is the starting value, the window keeps nothing shifted by a keyboard (the home has no field).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onCreate
        // not ported: the rest of onCreate (workspace, drag layer, overlays, widget host, plugins: none of them exist here)
        mOldConfig.setTo(resources.configuration)
        mOldRotation = ContextCompat.getDisplayOrDefault(this).rotation
        rotationHelper.initialize()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        // Launcher.onCreate: setTitle(R.string.home_screen), the window's title at rest (TalkBack announces it); HomeContent sets it again as the
        // state changes (Launcher.onStateSetEnd).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onCreate
        setTitle(R.string.home_screen)
        // The preference changes in Settings, another activity: LauncherPrefs' listener, here the settings flow, followed while the activity exists.
        lifecycleScope.launch {
            store.settings.map { it.allowRotation }.distinctUntilChanged().collect { rotationHelper.onPrefChanged() }
        }
        screenOnTracker = ScreenOnTracker(this, ::onScreenOnChanged)
        // Launcher.getSystemUiController and Themes.getActivityThemeRes: the wallpaper's hints and the controller of the bars' icons, which the
        // home screen reads through composition locals.
        val hintsOfWallpaper = WallpaperColorHints(this)
        wallpaperColorHints = hintsOfWallpaper
        val systemUiController = SystemUiController(window, window.decorView)
        setContent {
            CompositionLocalProvider(
                LocalWallpaperColorHints provides hintsOfWallpaper.hints, LocalWallpaperColors provides hintsOfWallpaper.colors,
                LocalSystemUiController provides systemUiController,
                LocalHomeKeys provides homeKeys
            ) {
                AppSurface { LauncherApp(homeSignal, homeAnimated, screenOffSignal, appsTab) { appsTab = null } }
            }
        }
    }

    // Launcher.mKeyboardShortcutsDelegate = new KeyboardShortcutsDelegate(this): the home registers what the keys act on in [homeKeys].
    private val homeKeys = HomeKeys()
    private val mKeyboardShortcutsDelegate = KeyboardShortcutsDelegate(homeKeys)

    // Logic delegated to KeyboardShortcutsDelegate: "result != null ? result : super.onKeyShortcut(keyCode, event)" (and the same for the two below).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onKeyShortcut
    // not ported: onProvideKeyboardShortcuts (the shortcuts' help list: no Widgets shortcut and no accessibility actions to list)
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val result = mKeyboardShortcutsDelegate.onKeyShortcut(keyCode, event)
        return result ?: super.onKeyShortcut(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val result = mKeyboardShortcutsDelegate.onKeyDown(keyCode, event)
        return result ?: super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val result = mKeyboardShortcutsDelegate.onKeyUp(keyCode, event)
        return result ?: super.onKeyUp(keyCode, event)
    }

    // Launcher.mScreenOnListener = this::onScreenOnChanged, the tracker registered while the activity exists (onCreate to onDestroy).
    private var screenOnTracker: ScreenOnTracker? = null

    // WallpaperColorHints.get(context), closed with the activity (its listener lives from onCreate to onDestroy).
    private var wallpaperColorHints: WallpaperColorHints? = null

    // StatefulActivity's mOldConfig and mOldRotation.
    private val mOldConfig = Configuration()
    private var mOldRotation = 0

    // The configuration changes the manifest lists reach the activity here.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/statemanager/StatefulActivity.java#onConfigurationChanged
    override fun onConfigurationChanged(newConfig: Configuration) {
        handleConfigurationChanged(newConfig)
        super.onConfigurationChanged(newConfig)
    }

    // Handles configuration change when system calls onConfigurationChanged, or on other situations that configuration might change.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/statemanager/StatefulActivity.java#handleConfigurationChanged
    // The rotation is the display's (WindowManagerProxy.getRotation).
    private fun handleConfigurationChanged(newConfig: Configuration) {
        val diff = newConfig.diff(mOldConfig)
        val rotation = ContextCompat.getDisplayOrDefault(this).rotation
        if ((diff and (ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE)) != 0 || rotation != mOldRotation) {
            onHandleConfigurationChanged()
        }

        mOldConfig.setTo(newConfig)
        mOldRotation = rotation
    }

    // Logic for when device configuration changes (rotation, screen size change, multi-window, etc.): the RotationHelper reads the display again
    // (Launcher.onHandleConfigurationChanged's other work, the device profile, the workspace and the popups, has no counterpart here).
    private fun onHandleConfigurationChanged() {
        rotationHelper.onDisplayInfoChanged()
    }

    override fun onDestroy() {
        rotationHelper.destroy()
        screenOnTracker?.close()
        screenOnTracker = null
        wallpaperColorHints?.close()
        wallpaperColorHints = null
        super.onDestroy()
    }

    // Launcher.onScreenOnChanged, the model's mScreenOffReceiver: "Reset AllApps to its initial state": when the screen goes off, goToState(NORMAL)
    // on the Launcher activity only (its Settings is another activity, untouched). The panels go to rest at once, nobody sees them close; the open
    // menus are left (it closes no floating view): a count of its own, read by HomeScreen only (LauncherApp passes it through and never reads it)
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onScreenOnChanged).
    // not ported: mPendingRequestArgs (no multi-step drop) and onUiChangedWhileSleeping (no widget or workspace state to settle)
    private fun onScreenOnChanged(isOn: Boolean) {
        if (!isOn) {
            screenOffSignal++
        }
    }

    // StatefulActivity.isStarted: between onStart and onStop.
    private fun isStarted(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    // StatefulActivity.shouldAnimateStateChange: "return !isForceInvisible() && isStarted()".
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/statemanager/StatefulActivity.java#shouldAnimateStateChange
    // not ported: isForceInvisible (the model hides the home while its recents animation runs; nothing here does)
    private fun shouldAnimateStateChange(): Boolean = isStarted()

    // The Home button or gesture brings an ACTION_MAIN + CATEGORY_HOME intent to the running home (singleTask). The model's Launcher.onNewIntent
    // does the same on ACTION_MAIN: it closes every open floating view (closeAllOpenViewsExcept(this, isStarted(), TYPE_LISTENER)) and goes back to
    // the NORMAL state, the bare home (goToState(NORMAL, mStateManager.shouldAnimateStateChange())). Here the count goes up and HomeScreen closes its
    // panel and its menus; Settings, another activity, stays in its own task. 23.0's rule for that animation is isStarted, not the window's focus
    // (22.2's alreadyOnHome): a menu open (its dialog has the focus) still sees the panel close animated, and a Home brought from another app, the
    // activity not yet started, is instant, the system animating the way home itself.
    // alreadyOnHome = hasWindowFocus() && (intent.getFlags() & FLAG_ACTIVITY_BROUGHT_TO_FRONT) != FLAG_ACTIVITY_BROUGHT_TO_FRONT stays the rule of the
    // two more intents the same method takes: ACTION_ALL_APPS shows the apps (showAllAppsFromIntent(alreadyOnHome)) and ACTION_SHOW_WORK_APPS
    // shows them on the work tab (showAllAppsWithSelectedTabFromIntent(alreadyOnHome, WORK)); both close what is open first and animate only
    // when already on home. Here the tab is the work profile's tile, scrolled to by the Apps panel.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onNewIntent
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val alreadyOnHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) != Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT
        // boolean isActionMain = Intent.ACTION_MAIN.equals(intent.getAction()): any ACTION_MAIN is the Home press, no category tested.
        // not ported: shouldMoveToDefaultScreen and mWorkspace.moveToDefaultScreen (no workspace pages), ACTIVITY_TRACKER.handleNewIntent (no
        // other activity tracker), mAppsView.reset (the Apps panel is left where it is: closed panels stay composed), handleSplitAnimationGoingToHome,
        // mOverlayManager.hideOverlay and handleGestureContract (no split, overlay or gesture contract here), INTENT_ACTION_ALL_APPS_TOGGLE and
        // toggleAllApps (no typed search)
        val isActionMain = Intent.ACTION_MAIN == intent.action
        if (isActionMain) {
            homeAnimated = shouldAnimateStateChange()
            homeSignal++
        } else if (intent.action == Intent.ACTION_ALL_APPS) {
            homeAnimated = alreadyOnHome
            appsTab = AdapterHolder.MAIN
        } else if (intent.action == ACTION_SHOW_WORK_APPS) {
            homeAnimated = alreadyOnHome
            appsTab = AdapterHolder.WORK
        }
    }
}

/**
 * What the home's keys act on: Launcher's isInState, getStateManager().goToState, getAppsView().isInAllApps, AbstractFloatingView and
 * showDefaultOptions, given by HomeContent while it is composed ([HomeKeys.target] null before: the keys do nothing, as with the guide on top).
 */
class HomeKeyTarget(
    /** Launcher.isInState(NORMAL): no panel open or opening. */
    val isInNormal: () -> Boolean,
    /** getAppsView().isInAllApps(): the Apps panel is open or opening. */
    val isInAllApps: () -> Boolean,
    /** isInState(OVERVIEW): the Recents panel is open or opening. */
    val isInOverview: () -> Boolean,
    /** getStateManager().goToState(ALL_APPS): false when no panel holds the apps. */
    val goToAllApps: () -> Boolean,
    /** getStateManager().goToState(NORMAL, true). */
    val goToNormal: () -> Unit,
    /** AbstractFloatingView.getTopOpenView(this).close(true): false when no floating view is open. */
    val closeTopOpenView: () -> Boolean,
    /** Launcher.closeOpenViews(). */
    val closeOpenViews: () -> Unit,
    /** Launcher.showDefaultOptions(x, y). */
    val showDefaultOptions: (Float, Float) -> Unit
)

/** The holder the activity and HomeContent share. */
class HomeKeys {
    var target: HomeKeyTarget? = null
}

/** The activity's [HomeKeys], where HomeContent registers; none in a preview. */
val LocalHomeKeys = staticCompositionLocalOf<HomeKeys?> { null }

/**
 * KeyboardShortcutsDelegate: the keys of the home, each returning null when it does not handle the key (the activity then calls super).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyShortcut
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyDown
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyUp
 * not ported: onProvideKeyboardShortcuts (see MainActivity.onKeyShortcut), the Ctrl+W case of onKeyShortcut (no widgets), its default case
 * (getSupportedActions: no BaseAccessibilityDelegate actions with a key code), the Overview split select and modal task branches of onKeyDown
 * (neither state exists), onKeyUp's mDragController.isDragging and getWorkspace().isSwitchingState (no icon drag, no workspace)
 */
class KeyboardShortcutsDelegate(private val keys: HomeKeys) {

    /** Handles combinations of keys like ctrl+s or ctrl+c and runs before onKeyDown. */
    fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean? {
        val home = keys.target ?: return null
        if (event.hasModifiers(KeyEvent.META_CTRL_ON)) {
            when (keyCode) {
                KeyEvent.KEYCODE_A -> if (home.isInNormal() && home.goToAllApps()) return true
            }
        }
        return null
    }

    /** Handles the key down event. */
    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean? {
        val home = keys.target ?: return null
        // Ignore escape if pressed in conjunction with any modifier keys.
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers()) {
            if (home.closeTopOpenView()) {
                // Close each floating view one at a time for each key press.
                return true
            } else if (home.isInAllApps()) {
                // Close all apps if there are no open floating views.
                home.goToNormal()
                return true
            } else if (home.isInOverview()) {
                // Close Overview and return to home.
                home.goToNormal()
                return true
            }
        }
        return null
    }

    /** Handles the key up event. */
    fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean? {
        val home = keys.target ?: return null
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (home.isInNormal()) {
                // Close any open floating views.
                home.closeOpenViews()

                // Setting the touch point to (-1, -1) will show the options popup in the center of the screen.
                home.showDefaultOptions(-1f, -1f)
            }
            return true
        }
        return null
    }
}

/**
 * ScreenOnTracker: tells when the screen goes on or off, with a runtime receiver registered for ACTION_SCREEN_ON and ACTION_SCREEN_OFF
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/ScreenOnTracker.java#L52-L95).
 * Differences: it lives with the activity (registered in the constructor, [close] in onDestroy), where Trebuchet's lives with the process; the
 * receiver runs on the main thread; ACTION_USER_PRESENT is left out (nothing here needs it); one listener, a function.
 */
private class ScreenOnTracker(private val mContext: Context, private val listener: (Boolean) -> Unit) {

    private var mIsScreenOn = true

    private val mReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = this@ScreenOnTracker.onReceive(intent)
    }

    init {
        // Assume that the screen is on to begin with. System broadcasts: a receiver that is not exported still gets them.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(mContext, mReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun close() {
        // unregisterReceiverSafely
        runCatching { mContext.unregisterReceiver(mReceiver) }
    }

    fun onReceive(intent: Intent) {
        val action = intent.action
        if (Intent.ACTION_SCREEN_ON == action) {
            mIsScreenOn = true
            dispatchScreenOnChanged()
        } else if (Intent.ACTION_SCREEN_OFF == action) {
            mIsScreenOn = false
            dispatchScreenOnChanged()
        }
    }

    private fun dispatchScreenOnChanged() = listener(mIsScreenOn)
}

/** The system wallpaper's colour hints (WallpaperColors.getColorHints), read by the home screen to choose its bars' icons. */
val LocalWallpaperColorHints = compositionLocalOf { 0 }

/** The system wallpaper's primary, secondary and tertiary colours (WallpaperColors), opaque; empty while they are unknown. Read by the panels' scrim. */
val LocalWallpaperColors = compositionLocalOf<List<Color>> { emptyList() }

/**
 * WallpaperColors' getPrimaryColor, getSecondaryColor and getTertiaryColor (the last two may be null) as opaque Compose colours; empty for null.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/app/WallpaperColors.java#getPrimaryColor
 */
fun getPrimaryColor(wallpaperColors: WallpaperColors?): List<Color> =
    if (wallpaperColors == null) emptyList()
    else listOfNotNull(wallpaperColors.primaryColor, wallpaperColors.secondaryColor, wallpaperColors.tertiaryColor)
        .map { Color(it.toArgb()).copy(alpha = 1f) }

/** The controller of the bars' icons of the activity's window, null where there is no activity (previews, tests). */
val LocalSystemUiController = staticCompositionLocalOf<SystemUiController?> { null }

/**
 * WallpaperColorHints: caches the system's wallpaper color hints (Apache-2.0)
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/WallpaperColorHints.kt#hints
 * The hints are read once, then follow WallpaperManager's colors listener (FLAG_SYSTEM only), registered on a helper thread with the main
 * thread's handler and removed on [close]. Differences: [hints] is a Compose state, which the screens read, where the original keeps a list
 * of OnColorHintListener; UI_HELPER_EXECUTOR is a single thread executor of the class; MainThreadInitializedObject is the activity's field.
 */
class WallpaperColorHints(private val context: Context) : AutoCloseable {
    var hints: Int by mutableIntStateOf(0)
        private set

    /** The wallpaper's primary, secondary and tertiary colours, updated by the same listener as [hints]. */
    var colors: List<Color> by mutableStateOf(emptyList())
        private set

    private val wallpaperManager
        get() = context.getSystemService(WallpaperManager::class.java)!!

    private val uiHelperExecutor = Executors.newSingleThreadExecutor()
    private val onColorsChangedListener = OnColorsChangedListener { colors, which -> onColorsChanged(colors, which) }

    init {
        val first = wallpaperManager.getWallpaperColors(FLAG_SYSTEM)
        hints = first?.colorHints ?: 0
        this.colors = getPrimaryColor(first)
        uiHelperExecutor.execute {
            wallpaperManager.addOnColorsChangedListener(onColorsChangedListener, Handler(Looper.getMainLooper()))
        }
    }

    // @MainThread
    private fun onColorsChanged(colors: WallpaperColors?, which: Int) {
        if ((which and FLAG_SYSTEM) != 0) {
            val newHints = colors?.colorHints ?: 0
            if (newHints != hints) {
                hints = newHints
            }
            val newColors = getPrimaryColor(colors)
            if (newColors != this.colors) {
                this.colors = newColors
            }
        }
    }

    override fun close() {
        uiHelperExecutor.execute {
            wallpaperManager.removeOnColorsChangedListener(onColorsChangedListener)
        }
        uiHelperExecutor.shutdown()
    }
}

/**
 * Themes.getActivityThemeRes(Context, int): the wallpaper decides "dark text": supportsDarkText = (wallpaperColorHints and
 * HINT_SUPPORTS_DARK_TEXT) != 0. The original picks one of six styles from it, the dark theme and HINT_SUPPORTS_DARK_THEME; here the app's
 * theme is its own (AppSurface), so only the dark text is kept: it chooses the icons of the bars over the bare home.
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/Themes.java#getActivityThemeRes
 */
fun supportsDarkText(wallpaperColorHints: Int): Boolean = (wallpaperColorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0

/**
 * SystemUiController: the icons of the status and navigation bars, set by states in increasing order of priority (Apache-2.0)
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/SystemUiController.java#updateUiState
 * Difference: the flags are applied with WindowInsetsControllerCompat.isAppearanceLightNavigationBars and isAppearanceLightStatusBars
 * (View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR and SYSTEM_UI_FLAG_LIGHT_STATUS_BAR, deprecated, are what the original sets on the view).
 * FLAG_LIGHT_* means a light bar, so dark icons.
 */
class SystemUiController(private val window: Window, private val view: View) {

    private val mStates = IntArray(5)

    fun updateUiState(uiState: Int, isLight: Boolean) {
        updateUiState(uiState, if (isLight) (FLAG_LIGHT_NAV or FLAG_LIGHT_STATUS) else (FLAG_DARK_NAV or FLAG_DARK_STATUS))
    }

    fun updateUiState(uiState: Int, flags: Int) {
        if (mStates[uiState] == flags) {
            return
        }
        mStates[uiState] = flags

        val controller = WindowCompat.getInsetsController(window, view)
        var lightNav = controller.isAppearanceLightNavigationBars
        var lightStatus = controller.isAppearanceLightStatusBars
        // Apply the state flags in priority order
        for (stateFlag in mStates) {
            if ((stateFlag and FLAG_LIGHT_NAV) != 0) {
                lightNav = true
            } else if ((stateFlag and FLAG_DARK_NAV) != 0) {
                lightNav = false
            }

            if ((stateFlag and FLAG_LIGHT_STATUS) != 0) {
                lightStatus = true
            } else if ((stateFlag and FLAG_DARK_STATUS) != 0) {
                lightStatus = false
            }
        }
        if (lightNav != controller.isAppearanceLightNavigationBars) controller.isAppearanceLightNavigationBars = lightNav
        if (lightStatus != controller.isAppearanceLightStatusBars) controller.isAppearanceLightStatusBars = lightStatus
    }

    companion object {
        // Various UI states in increasing order of priority
        const val UI_STATE_BASE_WINDOW = 0
        const val UI_STATE_SCRIM_VIEW = 1
        const val UI_STATE_WIDGET_BOTTOM_SHEET = 2
        const val UI_STATE_FULLSCREEN_TASK = 3
        const val UI_STATE_ALL_APPS = 4

        const val FLAG_LIGHT_NAV = 1 shl 0
        const val FLAG_DARK_NAV = 1 shl 1
        const val FLAG_LIGHT_STATUS = 1 shl 2
        const val FLAG_DARK_STATUS = 1 shl 3
    }
}
