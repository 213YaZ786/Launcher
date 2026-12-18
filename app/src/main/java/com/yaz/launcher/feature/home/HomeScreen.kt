package com.yaz.launcher.feature.home

// Compared: Pixel Launcher (long press on the wallpaper gives Wallpaper & style and Home settings), iOS (long press edits, no settings menu), Kvaesitso (one row per swipe), Niagara (one fixed drawer swipe); winners: Pixel Launcher and Trebuchet for the menu and the profiles, Kvaesitso for the layout.
// The home screen: the wallpaper, small glass tabs on the edges that have a panel, and up to three panels, one per swipe (Settings, Layout).
// - The window is transparent over the wallpaper, as Trebuchet's workspace is (windowShowWallpaper, see Theme.Launcher and
//   https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/res/values/styles.xml).
// - The panels follow the finger with Compose's anchored draggable, the official recipe
//   (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling, "Anchored draggable"): one horizontal state
//   with three anchors (left panel, closed, right panel; an anchor only where that edge has a panel) on the whole window, one vertical state
//   (closed, open; only when the bottom has a panel), the anchors set in Modifier.layout, the panels placed by the state's offset, `animateTo` for
//   the taps on the tabs. A panel open takes Back, as the Pixel Launcher's drawer does (Modules' PlainBack keeps predictive back off).
// - Each edge shows the panel its swipe is set to (PanelLayout): Apps or Recents. A side panel starts from its screen edge (square corners
//   there); the bottom one is screen wide.
// - The tabs are small glass tabs flush against the edges that have a panel, each in a transparent tap target with the panel's name as description,
//   so a gesture is never the only way in; they sink under the finger as the suite's buttons do (Store's Pop.kt). The bottom has none.
// - A long press on the wallpaper, no panel open, gives Wallpaper and Settings in the panes kit's PillMenu, the options Trebuchet's
//   OptionsPopupView.showDefaultOptions lists on a long press of the workspace
//   (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/OptionsPopupView.java).
// - The wallpaper blurs behind the panels as they open (WindowBlur.kt, https://source.android.com/docs/core/display/window-blurs).
// - The stateful part answers the panels with AppActions and AppShortcuts (Trebuchet's ActivityContext.startActivitySafely and
//   PopupPopulator, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/popup/PopupPopulator.java).
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.yaz.launcher.ui.component.readableOver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.yaz.launcher.LocalWallpaperColors
import com.yaz.launcher.ui.component.LABEL_CONTRAST
import com.yaz.launcher.ui.component.calculateContrast
import androidx.compose.ui.graphics.drawscope.translate
import com.yaz.launcher.LocalWallpaperColorHints
import com.yaz.launcher.supportsDarkText
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.yaz.launcher.HomeKeyTarget
import com.yaz.launcher.LocalHomeKeys
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.LayoutDirection
import android.app.WallpaperManager
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import com.yaz.launcher.data.glance.launchPackage
import com.yaz.launcher.data.settings.DateMode
import com.yaz.launcher.data.settings.SwipeDown
import com.yaz.launcher.ui.component.findActivity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.launcher.R
import com.yaz.launcher.Routes
import com.yaz.launcher.SettingsActivity
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.AppActivities
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.AppShortcuts
import com.yaz.launcher.data.apps.LaunchSource
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.store.StoreMarks
import com.yaz.launcher.data.settings.IconShape
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.feature.hidden.LineageUtils
import com.yaz.launcher.feature.hidden.LocalLineageUtils
import com.yaz.launcher.feature.settings.SettingsIcons
import com.yaz.launcher.ui.component.EdgeTab
import com.yaz.launcher.ui.component.Haptics
import com.yaz.launcher.ui.component.PillItem
import com.yaz.launcher.ui.component.PillMenu
import com.yaz.launcher.ui.component.PillMotion
import com.yaz.launcher.ui.component.PillPlacement
import com.yaz.launcher.ui.component.ShadeInterpolation
import com.yaz.launcher.ui.component.navigationBarBottom
import com.yaz.launcher.ui.component.rememberPillMenu
import com.yaz.launcher.ui.component.rememberWindowBlur
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.component.sinkClickable
import com.yaz.launcher.ui.component.statusBarTop
import com.yaz.launcher.ui.icon.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.koin.compose.koinInject

// ActivityAllAppsContainerView.AdapterHolder.MAIN and WORK, the tab Launcher.onNewIntent asks showAllAppsWithSelectedTabFromIntent for: the
// apps, or the work apps (here the work profile's tile of the Apps panel).
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java#L1564-L1567)
object AdapterHolder {
    const val MAIN = 0
    const val WORK = 1
}

// Launcher.startActivitySafely: "if (!hasBeenResumed())" the start is deferred, "Workaround an issue where the WM launch animation is clobbered when
// finishing the recents animation into launcher. Defer launching the activity until Launcher is next resumed": addEventCallback(EVENT_RESUMED, ...)
// runs it once at the next onResume (BaseActivity: mEventCallbacks[EVENT_RESUMED].executeAllAndClear()). The lifecycle's RESUMED state is
// ACTIVITY_STATE_RESUMED, ON_RESUME is onResume.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#startActivitySafely
// not ported: the RunnableList result (onEndCallback: nothing here waits for the launch animation's end), BubbleTextView.setStayPressed (the cells
// keep no press state after a start), mOnDeferredActivityLaunchCallback (Quickstep's recents animation hook: none here), the super call's
// ActivityContext.startActivitySafely (AppActions.startActivitySafely, run by each start given)
internal class DeferredStarts(private val lifecycle: Lifecycle) : LifecycleEventObserver {

    // mEventCallbacks[EVENT_RESUMED]
    private val mEventCallbacks = mutableListOf<() -> Unit>()

    /** BaseActivity.hasBeenResumed. */
    fun hasBeenResumed(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    /** Launcher.startActivitySafely: [start] runs now, or once at the next resume when the home has not been resumed. */
    fun startActivitySafely(start: () -> Unit) {
        if (!hasBeenResumed()) {
            addEventCallback(start)
            return
        }
        start()
    }

    private fun addEventCallback(callback: () -> Unit) {
        mEventCallbacks.add(callback)
    }

    // BaseActivity.onResume: mEventCallbacks[EVENT_RESUMED].executeAllAndClear()
    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_RESUME) {
            val callbacks = mEventCallbacks.toList()
            mEventCallbacks.clear()
            callbacks.forEach { it() }
        }
    }
}

/**
 * The home screen with its model: the guide first, then the wallpaper and the panels. Settings and an app's Activities open in SettingsActivity.
 * [appsTab] is an intent's ask for the Apps panel on a tab (Launcher.showAllAppsFromIntent), null when none, answered once by [onAppsTabShown].
 */
@Composable
fun HomeScreen(
    homeSignal: Int = 0,
    homeAnimated: Boolean = true,
    screenOffSignal: Int = 0,
    appsTab: Int? = null,
    onAppsTabShown: () -> Unit = {}
) {
    val model: LauncherModel = koinInject()
    val store: SettingsStore = koinInject()
    val state by model.state.collectAsState()
    val dots by model.dots.collectAsState()
    val dotCounts by model.dotCounts.collectAsState()
    val updates by model.updates.collectAsState()
    val deepShortcuts by model.deepShortcuts.collectAsState()
    val settings by store.settings.collectAsState()
    val context = LocalContext.current
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-lint/src/main/java/androidx/compose/ui/lint/LocalContextResourcesConfigurationReadDetector.kt#LocalContextGetResourceValueCall
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // The guide, at the first start, is drawn over this screen by LauncherApp (Home opens from its Start button); again from Settings, About
    // (its own route). Until it is done, Home shows nothing under it.
    if (!settings.setupDone) {
        // An ask for the apps has nothing to show before the guide is done: it is dropped, not kept for later.
        if (appsTab != null) LaunchedEffect(appsTab) { onAppsTabShown() }
        return
    }
    // Launcher.startActivitySafely: every start of an activity goes through it, and while the activity has not been resumed (hasBeenResumed) waits for
    // addEventCallback(EVENT_RESUMED, ...): DeferredStarts, whose callbacks the lifecycle's ON_RESUME runs.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#startActivitySafely
    val lifecycleOwner = LocalLifecycleOwner.current
    val starts = remember(lifecycleOwner) { DeferredStarts(lifecycleOwner.lifecycle) }
    DisposableEffect(starts) {
        lifecycleOwner.lifecycle.addObserver(starts)
        onDispose { lifecycleOwner.lifecycle.removeObserver(starts) }
    }
    // ItemClickHandler's db.isPackageProtected: the protected set of SettingsStore, read when the tap comes (onClickAppShortcut's db).
    val lineageUtils = LocalLineageUtils.current
    val actions = remember(model, store, context, starts, lineageUtils) {
        HomeActions(
            // startActivitySafely of Launcher: the start waits for the resume when the home has not been resumed.
            launch = { entry ->
                starts.startActivitySafely { onClickAppShortcut(null, entry, context, haptics, store.current.protectedApps, lineageUtils, starts::startActivitySafely) }
            },
            launchFrom = { entry, source ->
                starts.startActivitySafely { onClickAppShortcut(source, entry, context, haptics, store.current.protectedApps, lineageUtils, starts::startActivitySafely) }
            },
            appInfo = { entry, source ->
                starts.startActivitySafely { if (!AppActions.appInfo(context, ComponentName(entry.packageName, entry.className), entry.user, source)) haptics.reject() }
            },
            // The toast activity_not_found of ActivityContext.startActivitySafely is AppActions.uninstall's, the reject haptic is beside it.
            uninstall = { entry ->
                starts.startActivitySafely { if (!AppActions.uninstall(context, ComponentName(entry.packageName, entry.className), entry.user)) haptics.reject() }
            },
            getButtonType = { entry -> withContext(Dispatchers.IO) { AppActions.getButtonType(context, entry) } },
            // The menu's frame asks on the main thread, as SecondaryDropTarget.setupItemInfo and SystemShortcut.UNINSTALL_APP do.
            setupItemInfo = { entry -> AppActions.getButtonType(context, entry) },
            uninstallApp = { entry -> AppActions.UNINSTALL_APP(context, entry) != null },
            shortcuts = { entry ->
                withContext(Dispatchers.IO) {
                    // Android hands the shortcuts to the default home app only: elsewhere none, without an error.
                    if (AppShortcuts.hasHostPermission(context)) {
                        AppShortcuts.query(context, ComponentName(entry.packageName, entry.className), entry.user)
                    } else {
                        emptyList()
                    }
                }
            },
            // ItemClickHandler.onClickAppShortcut's disabled toasts, then the start (AppShortcuts.onClickAppShortcut), through startActivitySafely.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#L354-L376
            // A shortcut of a protected app asks the lock screen first, as the app's own start does (startActivitySafelyAuth).
            startShortcut = { shortcut, source ->
                val start = { starts.startActivitySafely { if (!AppShortcuts.onClickAppShortcut(context, shortcut, source)) haptics.reject() } }
                if (shortcut.`package` in store.current.protectedApps) {
                    lineageUtils.showLockScreen(context, resources.getString(R.string.hidden_title)) { start() }
                } else {
                    start()
                }
            },
            removeFromRecents = { entry -> model.removeFromRecents(entry.packageName) },
            // ActivityContext.startActivitySafely's toast activity_not_found when Store cannot start, the reject haptic beside it.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/ActivityContext.java#L455-L460
            openStore = {
                starts.startActivitySafely {
                    if (!StoreMarks.open(context)) {
                        Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                        haptics.reject()
                    }
                }
            },
            // The installer's page of the app, Store's root when it has none.
            openAppMarket = { entry ->
                starts.startActivitySafely {
                    if (!AppActions.updateInStore(context, entry.packageName, entry.user) { StoreMarks.open(context) }) {
                        Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                        haptics.reject()
                    }
                }
            },
            allowUsage = {
                // The app's own page of Android's usage access (Android 10 and later), else the list.
                val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + context.packageName))
                runCatching { context.startActivity(own) }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                }
            },
            openSettings = { startSettings(context) },
            // Trebuchet's OptionsPopupView.startWallpaperPicker: not started when the user may not set a wallpaper, its toast msg_disabled_by_admin
            // (AppActions.openWallpaper shows it, and activity_not_found when the start fails), the reject haptic beside it.
            openWallpaper = { starts.startActivitySafely { if (!AppActions.openWallpaper(context)) haptics.reject() } },
            // Trebuchet's WorkProfileManager.setWorkProfileEnabled and UserProfileManager.setQuietModeSafely: the tile goes to STATE_TRANSITION, then
            // quiet mode is asked; only the default home app may pause or lock a profile (a SecurityException asks for the home role, from the activity).
            setQuiet = { profile, quiet ->
                scope.launch {
                    val accepted = model.setWorkProfileEnabled(profile, enabled = !quiet, context = context.findActivity() ?: context)
                    if (accepted != true) haptics.reject()
                }
            },
            // PrivateSpaceSettingsButton.onClick and the Install apps button: an intent sender started from the activity.
            // Through startActivitySafely in the model: a start that fails shows its toast activity_not_found (AppActions', the reject haptic beside it).
            openPrivateSpaceSettings = {
                starts.startActivitySafely { if (!AppActions.onClickPrivateSpaceSettings(context.findActivity() ?: context)) haptics.reject() }
            },
            // The Install apps button, the same way: AppActions' toast activity_not_found, the reject haptic beside it.
            installToPrivateSpace = { profile ->
                starts.startActivitySafely { if (!AppActions.onClickPrivateSpaceInstall(context.findActivity() ?: context, profile.user)) haptics.reject() }
            },
            refresh = model::refresh,
            hide = { entry -> model.hide(entry.packageName) },
            // A page of Settings opened at once, as SettingsActivity.onPreferenceStartScreen puts the page as the args' root and starts
            // startPreference with them; the package beside it.
            openActivities = { entry ->
                val args = Bundle()
                args.putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.ACTIVITIES)
                args.putString(Routes.PACKAGE, entry.packageName)
                SettingsActivity.startPreference(context, args)
            },
            // The same startPreference for the Hidden apps page, the root a page of Settings may name (ROOTS), from the Apps panel's empty view.
            openHidden = {
                val args = Bundle()
                args.putString(SettingsActivity.EXTRA_FRAGMENT_ROOT_KEY, Routes.HIDDEN)
                SettingsActivity.startPreference(context, args)
            },
            // A pinned activity that cannot start says so as startActivitySafely does ("Toast.makeText(context, R.string.activity_not_found, ...)",
            // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#L456-L461).
            // An activity of a protected app asks the lock screen first, as the app's own start does (startActivitySafelyAuth).
            launchPinned = { pin, source ->
                val start = {
                    starts.startActivitySafely {
                        if (!AppActivities.launch(context, ComponentName(pin.packageName, pin.className), source)) {
                            Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                            haptics.reject()
                        }
                    }
                }
                if (pin.packageName in store.current.protectedApps) {
                    lineageUtils.showLockScreen(context, resources.getString(R.string.hidden_title)) { start() }
                } else {
                    start()
                }
            },
            unpin = { pin -> store.update { it.copy(pinned = it.pinned - pin) } },
            // The header's taps (the clock, the battery) start SystemUI's own intents: no toast of the model's there, the reject haptic only.
            openPackage = { packageName -> starts.startActivitySafely { if (!launchPackage(context, packageName)) haptics.reject() } },
            openNotifications = { if (!expandNotificationShade(context)) haptics.reject() }
        )
    }
    // The status bar is hidden while the home screen is shown and the setting is on (the guide, Settings and the other screens show it:
    // this leaves the composition with the home route). Android's immersive recipe for the status bar only, the navigation bar stays
    // (https://developer.android.com/develop/ui/views/layout/immersive): a swipe from the top edge shows it for a moment.
    val view = LocalView.current
    val hideBar = settings.hideStatusBar && settings.setupDone
    DisposableEffect(hideBar, view) {
        val window = view.context.findActivity()?.window
        if (window != null && hideBar) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            if (window != null && hideBar) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.statusBars())
        }
    }
    // The pinned activities with their app's icon; one whose app is gone is not shown (it comes back with the app).
    val pinned = remember(state, settings.pinned) {
        val every = state.apps + state.others + state.hidden
        settings.pinned.mapNotNull { pin ->
            every.firstOrNull { it.packageName == pin.packageName && it.userSerial == pin.userSerial }?.let { PinnedRow(pin, it) }
        }
    }
    // A swipe left brings a panel in from the right edge, a swipe right from the left edge, a swipe up from the bottom.
    val layout = PanelLayout(left = settings.swipeRight, right = settings.swipeLeft, bottom = settings.swipeUp)
    HomeContent(
        state, settings.themeMode, actions, panelOpacity = settings.panelOpacity, iconShape = settings.iconShape, themedIcons = settings.themedIcons,
        edgeTabs = settings.edgeTabs, marks = AppMarks(dots, updates, dotCounts, deepShortcuts), pinned = pinned, layout = layout, homeSignal = homeSignal, homeAnimated = homeAnimated,
        screenOffSignal = screenOffSignal, swipeDown = settings.swipeDown, dateMode = settings.dateMode,
        appsTab = appsTab, onAppsTabShown = onAppsTabShown
    )
}

// ItemClickHandler.onClickAppShortcut and startAppShortcutOrInfoActivity, as they run for an app of the list
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/ItemClickHandler.java#L355-L399):
// [v] is the tapped cell, [launcher] the context; the toast of a failed start is ActivityContext.startActivitySafely's.
internal fun onClickAppShortcut(
    v: LaunchSource?,
    shortcut: AppEntry,
    launcher: Context,
    haptics: Haptics,
    db: Set<String> = emptySet(),
    lineageUtils: LineageUtils = LineageUtils(),
    startActivitySafely: (() -> Unit) -> Unit = { it() }
) {
    if (shortcut.isDisabled() && AppActions.handleDisabledItemClicked(shortcut, launcher)) {
        return
    }
    // Start activities
    startAppShortcutOrInfoActivity(v, shortcut, launcher, haptics, db, lineageUtils, startActivitySafely)
}

// An archived app (Android 15) takes this path too: lineage-23.0's ItemClickHandler has no branch of its own for it (its only archived test is on a
// workspace shortcut's promise icon, onClickAppShortcut), the app's tap starts its activity and LauncherApps.startMainActivity asks Android to restore it
// (LauncherApps.ArchiveCompatibilityParams.setEnableUnarchivalConfirmation: "the user is shown a confirmation dialog when they click an archived app"),
// so PackageInstaller.requestUnarchive is not called here (point 38).
// The protected branch of https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#startAppShortcutOrInfoActivity:
// `isProtected = cn != null && db.isPackageProtected(cn.getPackageName())` ([db] is the protected set), then `launcher.startActivitySafelyAuth(v, intent, item)`
// (Launcher.startActivitySafelyAuth: LineageUtils.showLockScreen with trust_apps_manager_name, then startActivitySafely) or `launcher.startActivitySafely(v, intent, item)`.
// A cancelled lock screen starts nothing.
// not ported: the intent checks, the WorkspaceItemInfo branches, FloatingIconView.fetchIcon and the rest of the function (point 45)
private fun startAppShortcutOrInfoActivity(
    v: LaunchSource?,
    item: AppEntry,
    launcher: Context,
    haptics: Haptics,
    db: Set<String>,
    lineageUtils: LineageUtils,
    startActivitySafely: (() -> Unit) -> Unit
) {
    val cn = ComponentName(item.packageName, item.className)
    val isProtected = cn.packageName in db
    val start = { if (!AppActions.startActivitySafely(launcher, cn, item.user, v)) haptics.reject() }

    if (isProtected) {
        lineageUtils.showLockScreen(launcher, launcher.getString(R.string.hidden_title)) { startActivitySafely(start) }
    } else {
        start()
    }
}

// The gear of the panels' header and the wallpaper's menu: Settings in its own window, SettingsActivity, found by its APPLICATION_PREFERENCES
// filter in this package, in a task of its own and fresh (SettingsActivity.startPreference says why NEW_TASK and CLEAR_TASK). The home is left
// as it is under it: an open panel is found again on Back.
// Ported from startSettings of
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/OptionsPopupView.java#startSettings
// not ported: TestLogging.recordEvent (Launcher3's test protocol), Launcher.getLauncher (the context is the home's activity)
internal fun startSettings(launcher: Context): Boolean {
    launcher.startActivity(
        Intent(Intent.ACTION_APPLICATION_PREFERENCES)
            .setPackage(launcher.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    )
    return true
}

/** Stateless, so a test draws it with fixed data; [initial] is the edge whose panel is open at the start. */
@Composable
fun HomeContent(
    state: LauncherState,
    theme: ThemeMode,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    initial: Panel = Panel.NONE,
    /** How strongly the screen is dimmed behind the panels, in percent. */
    panelOpacity: Int = 54,
    /** The shape of the app icons, and whether they are themed. */
    iconShape: IconShape = IconShape.CIRCLE,
    themedIcons: Boolean = false,
    /** How strongly the tabs on the screen edges blur the wallpaper, in percent. */
    edgeTabs: Int = 30,
    /** The notification dots and the updates waiting in Store, drawn over the icons. */
    marks: AppMarks = AppMarks(),
    /** The activities pinned at the head of the Apps panel. */
    pinned: List<PinnedRow> = emptyList(),
    /** Which panel each edge holds. */
    layout: PanelLayout = PanelLayout(),
    /** Goes up each time Home is pressed while the app runs: the open panel closes (Trebuchet's Launcher.onNewIntent closes its floating views). */
    homeSignal: Int = 0,
    /** False when the home was not started when Home was pressed: the panels then close at once (StatefulActivity.shouldAnimateStateChange). */
    homeAnimated: Boolean = true,
    /** Goes up each time the screen goes off: the panels close at once and the menus stay (Launcher.onScreenOnChanged); the routes stay. */
    screenOffSignal: Int = 0,
    /** What a swipe down on the wallpaper does. */
    swipeDown: SwipeDown = SwipeDown.NOTHING,
    /** The calendar of the header shown over the open panels. */
    dateMode: DateMode = DateMode.BOTH,
    /** An intent's ask for the Apps panel on a tab (Launcher.showAllAppsFromIntent), null when none, answered once by [onAppsTabShown]. */
    appsTab: Int? = null,
    onAppsTabShown: () -> Unit = {},
    /** The haptics of the openings (a test counts through its own). */
    haptics: Haptics = rememberHaptics(),
    /** The stretch of the Apps panel pulled past its open end (a test reads them). */
    pulls: AllAppsPulls = remember { AllAppsPulls() },
    /** Where the wallpaper's tap goes in place of WallpaperManager.sendWallpaperCommand (a test reads it): the command and the screen place. */
    sendWallpaperCommand: ((command: String, x: Int, y: Int) -> Unit)? = null,
    /** The bars the window has (a test gives its own): where the scrims under the status and navigation bars are drawn. */
    insets: Insets? = null
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // The real direction of the screen, saved before the physical frame below sets it to left to right (Kvaesitso's MusicWidget saves nothing, it
    // needs no direction inside its provider): the content of each panel gets it back.
    val direction = LocalLayoutDirection.current
    // Trebuchet's release thresholds (see successProgress and flingVelocityPx in PanelDrag.kt): a fling is over 1 dp per ms; a tablet is
    // a smallest width of 600 dp (DeviceProfile.isTablet).
    val flingVelocity = flingVelocityPx(with(density) { 1.dp.toPx() })
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val hasLeft = layout.left != PanelKind.NONE
    val hasRight = layout.right != PanelKind.NONE
    val hasBottom = layout.bottom != PanelKind.NONE
    // A panel starts open only on an edge that has one.
    val side = remember {
        AnchoredDraggableState(
            when {
                initial == Panel.LEFT && hasLeft -> Side.LEFT
                initial == Panel.RIGHT && hasRight -> Side.RIGHT
                else -> Side.CLOSED
            }
        )
    }
    val sheet = remember { AnchoredDraggableState(if (initial == Panel.BOTTOM && hasBottom) Sheet.OPEN else Sheet.CLOSED) }
    // Goes up each time the Apps panel must show the work profile's tile (the work apps intent): the panel scrolls to it.
    var workScroll by remember { mutableIntStateOf(0) }
    // The header's measured height in px: the side panels and the Apps panel at the bottom start under it.
    var headerPx by remember { mutableIntStateOf(0) }
    // Read when a finger goes down (see onGestureDown below): the Apps grids were at the edge the panel closes towards. Whether it went down
    // outside the system's gesture band is not state: onControllerInterceptTouchEvent decides it once per gesture.
    var sheetStartAtTop by remember { mutableStateOf(true) }
    var sideStartAtEdge by remember { mutableStateOf(true) }
    // The apps grid's scroll, kept here: a side Apps panel follows the drag only while the grid is at its start (the right panel's grid runs
    // left to right, the left panel's is mirrored, so both close by a drag towards their edge at their first apps), and it starts again at the
    // start once the panel has closed. The bottom panel has its own vertical grid, closing by a drag down at its top (Trebuchet's
    // AllAppsSwipeController asks shouldContainerScroll first).
    val appsGrid = rememberLazyGridState()
    val bottomGrid = rememberLazyGridState()
    val gridAtStart by remember { derivedStateOf { !appsGrid.canScrollBackward } }
    val bottomGridAtTop by remember { derivedStateOf { !bottomGrid.canScrollBackward } }
    val sideAppsOpen = (side.settledValue == Side.LEFT && layout.left == PanelKind.APPS) ||
        (side.settledValue == Side.RIGHT && layout.right == PanelKind.APPS)
    val bottomAppsOpen = sheet.settledValue == Sheet.OPEN && layout.bottom == PanelKind.APPS
    LaunchedEffect(sideAppsOpen) { if (!sideAppsOpen) appsGrid.scrollToItem(0) }
    LaunchedEffect(bottomAppsOpen) { if (!bottomAppsOpen) bottomGrid.scrollToItem(0) }

    // A panel comes in and goes out (its tab, Back, Home, the scrim, the close before Settings) on the theme's defaultSpatialSpec, the
    // expressive scheme's default spatial spring the suite's panes pop on.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // Where a release ends: AbstractStateChangeTouchController.onDragEnd's rule, with the share of the travel that commits depending on whether
    // Apps is one end (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/AbstractStateChangeTouchController.java).
    val sideSuccess = remember(layout, tablet) {
        { from: Side, to: Side ->
            successProgress(
                tablet,
                fromApps = (from == Side.LEFT && layout.left == PanelKind.APPS) || (from == Side.RIGHT && layout.right == PanelKind.APPS),
                toApps = (to == Side.LEFT && layout.left == PanelKind.APPS) || (to == Side.RIGHT && layout.right == PanelKind.APPS)
            )
        }
    }
    val sheetSuccess = remember(layout, tablet) {
        { from: Sheet, to: Sheet ->
            successProgress(tablet, fromApps = from == Sheet.OPEN && layout.bottom == PanelKind.APPS, toApps = to == Sheet.OPEN && layout.bottom == PanelKind.APPS)
        }
    }
    // The release settles for BaseSwipeDetector.calculateDuration's duration (settleSpec in PanelDrag.kt); the spring stays for the taps on the
    // tabs, Back and the scrim, which have no finger velocity.
    val sideFling = remember(side, flingVelocity, sideSuccess) { releaseFlingBehavior(side, flingVelocity, sideSuccess) }
    val sheetFling = remember(sheet, flingVelocity, sheetSuccess) { releaseFlingBehavior(sheet, flingVelocity, sheetSuccess) }
    val close: () -> Unit = {
        scope.launch { side.animateTo(Side.CLOSED, spring) }
        scope.launch { sheet.animateTo(Sheet.CLOSED, spring) }
    }
    // Trebuchet's Launcher.onNewIntent: goToState(NORMAL, alreadyOnHome), the panel closes by a snap when it was not already on home
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java).
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            if (homeAnimated) close() else {
                side.snapTo(Side.CLOSED)
                sheet.snapTo(Sheet.CLOSED)
            }
        }
    }
    // Launcher.onScreenOnChanged: "if (!isOn ...) mStateManager.goToState(NORMAL)", at once: nobody sees the panel close
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#L2144-L2153).
    LaunchedEffect(screenOffSignal) {
        if (screenOffSignal > 0) {
            side.snapTo(Side.CLOSED)
            sheet.snapTo(Sheet.CLOSED)
        }
    }
    val anyOpen = side.targetValue != Side.CLOSED || sheet.targetValue != Sheet.CLOSED
    // Back on the home screen does nothing: Trebuchet's Launcher.onBackPressed hands Back to its callbacks, ends in the state handler and
    // never calls finish() (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java).
    // Handlers declared later win, so this one, always on, is declared first and the panel's below takes Back while a panel is open.
    // (androidx.activity OnBackPressedDispatcher: https://developer.android.com/guide/navigation/custom-back/handle-system-back)
    BackHandler(enabled = true) { }
    // Back closes the open panel.
    BackHandler(enabled = anyOpen, onBack = close)
    // The order is fixed while a panel opens or is open, as Trebuchet fixes the apps list at bind (AlphabeticalAppsList.updateItemFilter and
    // onAppsUpdated build the adapter items once per model change, never as the drawer moves,
    // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AlphabeticalAppsList.java):
    // the usage is read again, and the apps and Recents ranked anew, only once every panel is back at rest, closed.
    val refresh by rememberUpdatedState(actions.refresh)
    LaunchedEffect(side, sheet) {
        snapshotFlow {
            kotlin.math.abs(side.offsetOrZero()) < 0.5f && kotlin.math.abs(sheet.offsetOrZero()) < 0.5f &&
                side.targetValue == Side.CLOSED && sheet.targetValue == Sheet.CLOSED
        }.distinctUntilChanged().drop(1).filter { it }.collect { refresh() }
    }
    // AllAppsTransitionController.setStateWithAnimation: "This controls both haptics for tapping on QSB and going to all apps": one
    // performHapticFeedback(VIRTUAL_KEY) when a transition from the NORMAL state starts (a drag or a tab), none when it settles, and the edge tab's
    // own tick on its tap is off (Pop.kt's `tick`), so a tab buzzes once.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setStateWithAnimation
    // not ported: MSDLPlayerWrapper's tokens (Flags.msdlFeedback: SWIPE_THRESHOLD_INDICATOR for a drag, TAP_HIGH_EMPHASIS for a tap; the platform's
    // haptics stay the kit's), FLAG_IGNORE_VIEW_SETTING (the kit's Haptics respects the system setting), the condition on ALL_APPS (Recents buzzes as
    // Apps here, requests.md point 25)
    // The title and the window state event once a panel has settled open: StateTitles.getTitle, Launcher.onStateSetEnd.
    val titles = StateTitles(stringResource(R.string.home_screen), stringResource(R.string.entry_apps), stringResource(R.string.entry_recents))
    val opened = if (side.settledValue == Side.LEFT) layout.left else if (side.settledValue == Side.RIGHT) layout.right else if (sheet.settledValue == Sheet.OPEN) layout.bottom else PanelKind.NONE
    OnStateSetEnd(LocalView.current.context.findActivity(), titles.getTitle(opened))
    val performHapticFeedback by rememberUpdatedState(haptics)
    LaunchedEffect(side, sheet) {
        var isInNormal: Boolean? = null
        snapshotFlow {
            abs(side.offsetOrZero()) < 0.5f && abs(sheet.offsetOrZero()) < 0.5f && side.targetValue == Side.CLOSED && sheet.targetValue == Sheet.CLOSED
        }.distinctUntilChanged().collect { toNormal ->
            if (isInNormal == true && !toNormal) performHapticFeedback.tick()
            isInNormal = toNormal
        }
    }

    // A start leaves the panel as it is: ActivityContext.startActivitySafely never changes the state, so All apps stays open under the app and
    // is found again on the return; Home (homeSignal, Launcher.onNewIntent), Back and the scrim close it, and a failed start keeps it with its
    // Toast. Only the header's taps (SystemUI's shade, whose starts collapse it) shut the panel.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/ActivityContext.java#L418-L467
    val panelActions = remember(actions) {
        actions.copy(
            openPackage = { actions.openPackage(it); close() }
        )
    }

    // The wallpaper blurs as far as a panel is open: the largest of the three edges' fractions of their travel (Trebuchet's DepthController
    // drives the blur from its state progress, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/quickstep/src/com/android/launcher3/statehandlers/DepthController.java;
    // here the AnchoredDraggableState offsets are the progress). The same progress sets the scrim behind the panels, as the Quick Settings shade's
    // (SystemUI's ScrimController: a full-screen fill of surfaceDim, both by day and by night, whose alpha follows
    // ShadeInterpolation.getNotificationScrimAlpha(expansion),
    // https://github.com/LineageOS/android_frameworks_base/blob/lineage-22.2/packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimController.java,
    // updateThemeColors). While the system does not blur windows, the scrim is fully opaque, as ScrimController.getDefaultScrimAlpha gives
    // BUSY_SCRIM_ALPHA (1) without blur and TRANSPARENT_BOUNCER_SCRIM_ALPHA (0.54) with it
    // (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimController.java),
    // so the content stays readable without a pane.
    val leftProgress: () -> Float = {
        val offset = side.offsetOrZero()
        if (offset > 0f) fractionOf(offset, side.anchors.positionOf(Side.LEFT)) else 0f
    }
    val rightProgress: () -> Float = {
        val offset = side.offsetOrZero()
        if (offset < 0f) fractionOf(offset, side.anchors.positionOf(Side.RIGHT)) else 0f
    }
    val bottomProgress: () -> Float = { fractionOf(sheet.offsetOrZero(), sheet.anchors.positionOf(Sheet.OPEN)) }
    val progress: () -> Float = { maxOf(leftProgress(), rightProgress(), bottomProgress()) }
    // The bars' icons follow the wallpaper, and flip to the panel's theme as the panel nears its open end (ScrimView.updateSysUiColors,
    // AllAppsTransitionController.setProgress), not as it starts to open.
    // navBarScrimHeight: LauncherAllAppsContainerView.computeNavBarScrimHeight, insets.getTappableElementInsets().bottom: 0 in gesture navigation,
    // the bar's height with three buttons.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/LauncherAllAppsContainerView.java#computeNavBarScrimHeight
    HomeSystemBars(allAppsProgress = progress, navBarScrimHeight = insets?.bottom ?: WindowInsets.tappableElement.getBottom(density), isMainColorDark = MaterialTheme.colorScheme.background.luminance() < 0.5f)
    // SysUiScrim.onInsetsChanged, and the hide of its constructor: the wallpaper's dark text. The window's insets as the device has them: a phone
    // on its side has the vertical bar layout, a tablet (smallest width 600 dp) its taskbar.
    val mHideSysUiScrim = supportsDarkText(LocalWallpaperColorHints.current)
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val windowInsets = insets ?: Insets(
        top = WindowInsets.statusBars.getTop(density),
        bottom = WindowInsets.navigationBars.getBottom(density),
        isGestureMode = isGestureNav(context),
        isVerticalBarLayout = configuration.screenWidthDp > configuration.screenHeightDp && !tablet,
        isTaskbarPresent = tablet
    )
    val sysUiScrim = onInsetsChanged(windowInsets)
    val blurOn = rememberWindowBlur(progress)
    val chosen = panelOpacity.coerceIn(0, 100) / 100f
    val chosenDim = if (blurOn) chosen else maxOf(chosen, MIN_SCRIM_STRENGTH)
    val scrim = MaterialTheme.colorScheme.surfaceDim
    // Never under the chosen strength, as strong as the panels' text (onSurface) needs to reach LABEL_CONTRAST over the scrim on each of the
    // wallpaper's colours (point 47); the chosen strength alone while the colours are unknown.
    val wallpaperColors = LocalWallpaperColors.current
    val onSurfaceInk = MaterialTheme.colorScheme.onSurface
    val dim = remember(wallpaperColors, scrim, onSurfaceInk, chosenDim) { panelScrimStrength(scrim, onSurfaceInk, wallpaperColors, chosenDim) }
    // What lies under the header's accent colours: the scrim at that strength over each wallpaper colour (the scrim alone while they are unknown).
    val panelGrounds = remember(wallpaperColors, scrim, dim) { compositeGrounds(scrim, dim, wallpaperColors) }

    // The menu of a long press on the wallpaper: Wallpaper and Settings, as Trebuchet's OptionsPopupView.getOptions lists them, opened about the
    // touch as Launcher.showDefaultOptions(x, y) shows it: OptionsPopupView.show(this, getPopupTarget(x, y), getOptions(this), false), the
    // options beside the touch's square, no arrow (the kit's PillMenu placed beside, its target the press).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/views/OptionsPopupView.java#show
    val wallpaperMenu = rememberPillMenu()
    // Launcher.showAllAppsWithSelectedTabFromIntent(alreadyOnHome, tab), called by onNewIntent for ACTION_ALL_APPS (showAllAppsFromIntent, tab
    // MAIN) and ACTION_SHOW_WORK_APPS (tab WORK): AbstractFloatingView.closeAllOpenViews(this), getStateManager().goToState(ALL_APPS, alreadyOnHome),
    // mAppsView.switchToTab(tab), in that order. ALL_APPS is the panel that holds Apps (the right one first, then the left, then the bottom
    // one), the others closed, animated only when already on home; the WORK tab is the work profile's tile, scrolled to by the Apps panel.
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#showAllAppsFromIntent)
    LaunchedEffect(appsTab) {
        val tab = appsTab ?: return@LaunchedEffect
        wallpaperMenu.close()
        repeat(2) { withFrameNanos { } } // the anchors are set by the layout
        val allApps = listOf(Panel.RIGHT, Panel.LEFT, Panel.BOTTOM).firstOrNull { layout.at(it) == PanelKind.APPS }
        val alreadyOnHome = homeAnimated
        val toSide = if (allApps == Panel.LEFT) Side.LEFT else if (allApps == Panel.RIGHT) Side.RIGHT else Side.CLOSED
        val toSheet = if (allApps == Panel.BOTTOM) Sheet.OPEN else Sheet.CLOSED
        if (tab == AdapterHolder.WORK) workScroll++
        scope.launch { if (alreadyOnHome) side.animateTo(toSide, spring) else side.snapTo(toSide) }
        scope.launch { if (alreadyOnHome) sheet.animateTo(toSheet, spring) else sheet.snapTo(toSheet) }
        onAppsTabShown()
    }
    // Launcher.onNewIntent: closeAllOpenViewsExcept, the menu of a long press on the wallpaper closes when Home is pressed. The screen turning off
    // leaves it (Launcher.onScreenOnChanged goes to the NORMAL state and closes no floating view).
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) wallpaperMenu.close()
    }
    // Launcher.updateDisallowBack: the root excluded from the system's gestures while the state is NORMAL and no floating view is open
    // (AbstractFloatingView.getTopOpenView(this) == null); LauncherRootView.setDisallowBackGesture sets the exclusion rects to the root's bounds,
    // none otherwise. The window's decor view is the root here, as a home may exclude its whole window
    // (DisplayContent.needsGestureExclusionRestrictions is false for ACTIVITY_TYPE_HOME, so the 200 dp limit does not apply).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#updateDisallowBack
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/LauncherRootView.java#setDisallowBackGesture
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/services/core/java/com/android/server/wm/DisplayContent.java#needsGestureExclusionRestrictions
    // not ported: isSplitSelectionActive (no split selection), the desktop windowing early return (no desktop mode), setForceHideBackArrow (no
    // recents activity of the model's) and SEPARATE_RECENTS_ACTIVITY's return (one activity here)
    val dragLayer = remember { BaseDragLayer() }
    dragLayer.Register(wallpaperMenu)
    val decor = LocalView.current.rootView
    val rootViewOfHome = remember(decor) { LauncherRootView(decor) }
    DisposableEffect(rootViewOfHome) {
        // The decor view's layout is LauncherRootView.onLayout's.
        val relayout = View.OnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> rootViewOfHome.onLayout(l, t, r, b) }
        decor.addOnLayoutChangeListener(relayout)
        rootViewOfHome.onLayout(0, 0, decor.width, decor.height)
        onDispose {
            decor.removeOnLayoutChangeListener(relayout)
            rootViewOfHome.setDisallowBackGesture(false)
        }
    }
    val noOpenView = getTopOpenView(dragLayer) == null
    SideEffect { updateDisallowBack(rootViewOfHome, isNormal = !anyOpen, noOpenView = noOpenView) }
    val homeOptions = stringResource(R.string.home_options)
    // createAccessibilityNodeInfo's "Apps list" (R.string.all_apps_button_label) and its goToState: one per panel the layout has, the open
    // state the tabs animate to (the bottom one has no tab, the swipe up is its door).
    val appsListLabel = stringResource(R.string.all_apps_button_label)
    val recentsLabel = stringResource(R.string.entry_recents)
    val goToState: (Panel) -> Unit = { edge ->
        when (edge) {
            Panel.LEFT -> scope.launch { side.animateTo(Side.LEFT, spring) }
            Panel.RIGHT -> scope.launch { side.animateTo(Side.RIGHT, spring) }
            else -> scope.launch { sheet.animateTo(Sheet.OPEN, spring) }
        }
    }
    val allApps = listOf(Panel.RIGHT, Panel.LEFT, Panel.BOTTOM).filter { layout.at(it) != PanelKind.NONE }.map { edge ->
        val label = if (layout.at(edge) == PanelKind.APPS) appsListLabel else recentsLabel
        label to { goToState(edge) }
    }
    // OptionsPopupView.getOptions: Wallpaper (startWallpaperPicker), then All apps (enterAllApps), then Settings (startSettings). Ours lists each
    // panel the layout sets after Wallpaper, Apps then Recents (their names are the edge tabs'), enterAllApps opening the panel as its tab's tap does
    // (the edge that holds it, the right one first as showAllAppsFromIntent looks); Settings last.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/OptionsPopupView.java#getOptions
    // not ported: onWidgetsClicked and R.string.widget_button_text (WIDGETS_ENABLED is off: no widgets here), enterHomeGardening and
    // R.string.edit_home_screen (MULTI_SELECT_EDIT_MODE: no workspace to edit), the eventId of each OptionItem (no stats)
    val menuApps = stringResource(R.string.entry_apps)
    val options = ArrayList<PillItem>()
    options.add(PillItem(SettingsIcons.Palette, stringResource(R.string.menu_wallpaper), PillMotion.BOUNCE) { actions.openWallpaper() })
    for (kind in listOf(PanelKind.APPS, PanelKind.RECENTS)) {
        val edge = listOf(Panel.RIGHT, Panel.LEFT, Panel.BOTTOM).firstOrNull { layout.at(it) == kind } ?: continue
        val enterAllApps = { goToState(edge) }
        options.add(PillItem(if (kind == PanelKind.APPS) AppIcons.Apps else AppIcons.History, if (kind == PanelKind.APPS) menuApps else recentsLabel, PillMotion.BOUNCE, action = enterAllApps))
    }
    options.add(PillItem(AppIcons.Settings, stringResource(R.string.menu_settings), PillMotion.WIGGLE) { actions.openSettings() })
    val wallpaperItems: List<PillItem> = options
    val rootView = LocalView.current
    // The swipe down for the shade, null when off; the edge tabs' windows read it too (they are windows of their own).
    val shadeSwipe: (() -> Unit)? = if (swipeDown == SwipeDown.NOTIFICATIONS) actions.openNotifications else null

    // What KeyboardShortcutsDelegate asks of the Launcher (mLauncher.isInState, getStateManager().goToState, getAppsView().isInAllApps,
    // AbstractFloatingView.getTopOpenView, closeOpenViews, showDefaultOptions), answered by the home while it is composed ([HomeKeyTarget]).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyDown
    val mLauncher = LocalHomeKeys.current
    val currentLayout by rememberUpdatedState(layout)
    // The panel that is open or opening, whose kind says the state: ALL_APPS (Apps) or OVERVIEW (Recents).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyDown
    val openKind = if (side.targetValue == Side.LEFT) currentLayout.left else if (side.targetValue == Side.RIGHT) currentLayout.right
        else if (sheet.targetValue == Sheet.OPEN) currentLayout.bottom else PanelKind.NONE
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyUp
    val target = HomeKeyTarget(
        isInNormal = { !anyOpen },
        isInAllApps = { openKind == PanelKind.APPS },
        isInOverview = { openKind == PanelKind.RECENTS },
        // goToState(ALL_APPS): the tabs' own door to the Apps panel, TalkBack's "Apps list" action.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyShortcut
        goToAllApps = { allApps.firstOrNull { it.first == appsListLabel }?.also { it.second() } != null },
        goToNormal = close,
        // AbstractFloatingView.getTopOpenView(mLauncher).close(true), closeOpenViews() and showDefaultOptions(x, y) of KeyboardShortcutsDelegate.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/KeyboardShortcutsDelegate.java#onKeyDown
        closeTopOpenView = { getTopOpenView(dragLayer)?.takeIf { !it.leaving }?.also { it.close() } != null },
        closeOpenViews = { for (i in 0 until dragLayer.getChildCount()) dragLayer.getChildAt(i).close() },
        showDefaultOptions = { x, y -> wallpaperMenu.open(x, y) }
    )
    DisposableEffect(mLauncher, target) {
        mLauncher?.target = target
        onDispose { if (mLauncher?.target === target) mLauncher.target = null }
    }

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        LocalPanelGrounds provides panelGrounds,
        LocalIconStyle provides IconStyle(iconShape, themedIcons),
        LocalAppMarks provides marks,
        LocalHomeSignal provides homeSignal,
        LocalScreenOffSignal provides screenOffSignal,
        LocalDragLayer provides dragLayer
    ) {
    // The frame is physical: the panels move by translationX and AnchoredDraggable offsets, which are left to right whatever the language, and
    // the gestures read x from the left. So it is laid out left to right, as Kvaesitso's MusicWidget lays out the parts bound to a direction
    // (its progress bar and its player buttons, CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr)); a panel's edge, an
    // edge tab's side (CenterStart, CenterEnd) and the anchors then mean the left and the right. The content inside each panel, the header and the
    // menus get the real [direction] back, so text and the order of the apps read right to left.
    // (https://github.com/MM2-0/Kvaesitso/blob/main/app/ui/src/main/java/de/mm20/launcher2/ui/launcher/widgets/music/MusicWidget.kt#L172-L174)
    // (https://github.com/MM2-0/Kvaesitso/blob/main/app/ui/src/main/java/de/mm20/launcher2/ui/launcher/widgets/music/MusicWidget.kt#L323-L331)
    // not ported: MusicWidget (a music player), CustomActions, CustomActionIcon, NoData and formatTimestamp (the player's own parts).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val margin = 12.dp
        // The panels start under the header, which holds the system bars' and the cut-out's room itself; before it is measured, the safe top
        // (the status bar when shown, else the cut-out) and a margin.
        val safeTop = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
        // The header's height the panels take is AllAppsTransitionController's shift range: given by setShiftRange when the device profile is
        // made or changes (its constructor and onDeviceProfileChanged), never per frame of a transition, and read back by getShiftRange
        // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setShiftRange).
        // Here the header's measured height stands for the device profile: set while no panel is out, and at the header's first measure (the
        // constructor's call), then kept from a panel's first move until it is closed again. A row the header gains meanwhile (a missed call's
        // capsule) never moves a panel's top, its grid or the bottom panel's travel.
        val panelsOut by remember {
            derivedStateOf {
                abs(side.offsetOrZero()) > 0.5f || sheet.offsetOrZero() < -0.5f || side.targetValue != Side.CLOSED || sheet.targetValue != Sheet.CLOSED
            }
        }
        val transitionController = remember { HeaderShiftRange() }
        if (!panelsOut || transitionController.getShiftRange() == 0) transitionController.setShiftRange(headerPx)
        val shiftRange = transitionController.getShiftRange()
        val top = if (shiftRange > 0) with(density) { shiftRange.toDp() } else safeTop + margin
        val bottom = navigationBarBottom() + margin
        // The side panels start from their screen edge (no margin on that side, the other keeps one on a phone); their travel is their width,
        // which takes them fully off the screen. The bottom panel keeps its bottom margin; Apps and Recents both take the height from under
        // the header to the navigation bar's margin, as the Pixel Launcher's drawer fills the screen, and the screen's width.
        val sideWidth = (maxWidth - margin).coerceAtMost(420.dp)
        val sideTravel = with(density) { sideWidth.toPx() }
        // One icon size for the screen, DeviceProfile.updateAllAppsIconSize's allAppsIconSizePx (below): the side Apps panel's, its pane less
        // setInsets' margins, whichever panels the layout has; the side and bottom Apps panels and Recents all take it.
        val allAppsInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val allAppsIconSizePx = with(density) {
            updateAllAppsIconSize(sideWidth.roundToPx(), allAppsInsets.getLeft(density, direction), allAppsInsets.getRight(density, direction))
        }
        val appsHeight = (maxHeight - top - bottom).coerceAtLeast(0.dp)
        // ActivityAllAppsContainerView.setInsets: the container takes no bottom padding (setPadding(left, top, right, 0)) and reaches the screen's
        // bottom; the window's bottom inset is the list's own padding (applyAdapterSideAndBottomPaddings, done in AppsPanel). So the bottom Apps
        // panel is as high as the screen under the header, with no bottom margin; Recents keeps appsHeight above.
        // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java#setInsets)
        // setInsets' left and right margins (mlp.leftMargin = insets.left, mlp.rightMargin = insets.right) are AppsPanel's and RecentsPanel's,
        // each keeping its content clear of the side bars and the cut-out.
        // not ported: grid.allAppsLeftRightMargin and the top padding (the header holds the top), InsettableFrameLayout.dispatchInsets (no child
        // view to inset).
        val bottomAppsHeight = (maxHeight - top).coerceAtLeast(0.dp)
        val leftVisible by remember { derivedStateOf { side.offsetOrZero() > 0.5f } }
        val rightVisible by remember { derivedStateOf { side.offsetOrZero() < -0.5f } }
        val bottomVisible by remember { derivedStateOf { sheet.offsetOrZero() < -0.5f } }
        // The bottom panel's travel is the screen under that same shift range, so it does not change while a panel is out either: given new
        // anchors while the finger drags it, Modifier.anchoredDraggable's state cannot snap and keeps a target of the old anchors for good
        // (AnchoredDraggableState.updateAnchors sets dragTarget, which only an animateTo clears, https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/AnchoredDraggable.kt):
        // isAnimationRunning then stays true, so the next touch starts a drag at once (a tap on an icon is lost, a long press on the wallpaper
        // never comes) and targetValue says Closed on an open panel.
        val bottomTravel = with(density) { (maxHeight - top).toPx() }
        // A side panel with the Apps grid open takes the drag only at the grid's edge on the closing side (the grid takes the swipe elsewhere).
        // The grid's place is the one it had when the finger went down (sideStartAtEdge, set below), not the live one, as Trebuchet's
        // AllAppsSwipeController decides at the touch's start: a drag that began in the middle of the grid never closes the panel.
        val sideDrag = when (side.targetValue) {
            Side.LEFT -> layout.left != PanelKind.APPS || sideStartAtEdge
            Side.RIGHT -> layout.right != PanelKind.APPS || sideStartAtEdge
            Side.CLOSED -> true
        }
        // The same for the bottom panel: its vertical grid takes the swipe except at its top.
        val sheetDrag = when (sheet.targetValue) {
            Sheet.OPEN -> layout.bottom != PanelKind.APPS || sheetStartAtTop
            Sheet.CLOSED -> true
        }
        // The bottom edge stays Android's: the home and quick-switch gestures start in the navigation bar and the mandatory system gesture inset,
        // so a drag that went down there never moves the sheet (the guide's "Conflicts with home or quick-switch gestures",
        // https://developer.android.com/develop/ui/views/touch-and-input/gestures/gesturenav, which reads the mandatory system gesture insets).
        val navigationBarInsets = WindowInsets.navigationBars
        val bottomBand = WindowInsets.mandatorySystemGestures.union(navigationBarInsets)

        Box(
            Modifier
                .fillMaxSize()
                // The anchors are set when the layout is measured, from the panels' sizes (the recipe's Modifier.layout way).
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    // The target is kept when the anchors move (Material 3's ModalBottomSheet passes its target the same way), or a panel
                    // whose size changes would fall back to the anchor nearest its old place.
                    side.updateAnchors(
                        DraggableAnchors {
                            if (hasLeft) Side.LEFT at sideTravel
                            Side.CLOSED at 0f
                            if (hasRight) Side.RIGHT at -sideTravel
                        },
                        side.targetValue
                    )
                    sheet.updateAnchors(
                        DraggableAnchors {
                            Sheet.CLOSED at 0f
                            if (hasBottom) Sheet.OPEN at -bottomTravel
                        },
                        sheet.targetValue
                    )
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                // A swipe down opens the notification shade when no panel is open or opening (it watches the touches and consumes none).
                .onSwipeDown(
                    enabled = swipeDown == SwipeDown.NOTIFICATIONS,
                    idle = {
                        side.offsetOrZero() == 0f && sheet.offsetOrZero() == 0f &&
                            side.targetValue == Side.CLOSED && sheet.targetValue == Sheet.CLOSED && !wallpaperMenu.shown
                    },
                    // StatusBarTouchController.canInterceptTouch: not from the navigation bar (dp.getInsets().bottom).
                    bottomInset = { navigationBarInsets.getBottom(density).toFloat() },
                    onSwipeDown = actions.openNotifications
                )
                .allAppsOvershoot(sheet, Sheet.OPEN, vertical = true, pull = pulls.bottom, enabled = hasBottom && layout.bottom == PanelKind.APPS)
                .allAppsOvershoot(side, Side.LEFT, vertical = false, pull = pulls.left, enabled = hasLeft && layout.left == PanelKind.APPS)
                .allAppsOvershoot(side, Side.RIGHT, vertical = false, pull = pulls.right, enabled = hasRight && layout.right == PanelKind.APPS)
                // What is decided when a finger goes down, before the drags see it: whether it went down in the system's gesture band (refused once
                // per gesture, as Trebuchet's AbstractStateChangeTouchController does at ACTION_DOWN, mNoIntercept = !canInterceptTouch(ev); the
                // draggables below keep their `enabled` to the panels' state, so a gesture that follows another at once finds them ready for its
                // down), and where the Apps grids were (nothing consumed).
                // A drag along neither axis starts no panel (SingleAxisSwipeDetector.shouldScrollStart), while nothing is open.
                .singleAxisSwipeGate { side.targetValue == Side.CLOSED && sheet.targetValue == Sheet.CLOSED }
                .onControllerInterceptTouchEvent { position, size, mDir, towardPositive ->
                    // AllAppsSwipeController.canInterceptTouch: the vertical panel is refused in the bottom band. The side band is no longer refused:
                    // the whole window is excluded from the system's Back gesture while nothing is open (the exclusion rects, as
                    // Launcher.updateDisallowBack), so a swipe from the side edge reaches the panels (requests.md point 21).
                    if (mDir == Direction.VERTICAL && position.y >= size.height - bottomBand.getBottom(density)) {
                        false
                    } else if (side.targetValue != Side.CLOSED || sheet.targetValue != Sheet.CLOSED) {
                        // PortraitStatesTouchController.getTargetState, a panel open: the way back to the home. Kept to both ways on an open
                        // panel: its own content takes the swipes along its axis, and Compose has no separate view hierarchy to give them to.
                        true
                    } else {
                        // From the home, only towards a panel: up for the bottom one, right for the left one, left for the right one (positive is
                        // up and right); a swipe down, or towards a side with no panel, leads nowhere (the shade is StatusBarTouchController's).
                        when (mDir) {
                            Direction.VERTICAL -> towardPositive && hasBottom
                            Direction.HORIZONTAL -> if (towardPositive) hasLeft else hasRight
                        }
                    }
                }
                .onGestureDown { _, _ ->
                    sheetStartAtTop = bottomGridAtTop
                    sideStartAtEdge = gridAtStart
                }
                // A swipe left or right brings in the panel of that edge, a swipe up the bottom one. Only one panel at a time.
                .anchoredDraggable(side, Orientation.Horizontal, enabled = sheet.targetValue == Sheet.CLOSED && sideDrag, flingBehavior = sideFling)
                .anchoredDraggable(sheet, Orientation.Vertical, enabled = side.targetValue == Side.CLOSED && sheetDrag, flingBehavior = sheetFling)
        ) {
            // The system bars' scrims, over the wallpaper and under everything else (the workspace's own layer in the model); gone as a panel opens.
            Box(Modifier.fillMaxSize().draw(mHideSysUiScrim, sysUiScrim) { 1f - progress() })
            // The scrim, over the wallpaper and under the panels, drawn with the progress read in the draw phase; a tap on it closes the open panel.
            // With no panel open it is the wallpaper itself: a long press opens the Wallpaper and Settings menu (Compose's detectTapGestures,
            // https://developer.android.com/develop/ui/compose/touch-input/pointer-input/tap-and-press, which leaves a drag to the panels'
            // draggable; the semantics action gives TalkBack the same long press).
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(scrim, alpha = (dim * ShadeInterpolation.getNotificationScrimAlpha(progress())).coerceIn(0f, 1f)) }
                    .then(
                        if (anyOpen) {
                            // The scrim has no name for TalkBack: Back and the panel's own actions close it (requests.md point 22), so its click is
                            // cleared from the semantics tree (the clearing modifier is outside, so it clears the click inside it).
                            Modifier.clearAndSetSemantics { }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
                        } else {
                            Modifier
                                .then(wallpaperMenu.tracker)
                                // WorkspaceTouchListener, set on the workspace by Workspace (the wallpaper's touches):
                                // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/WorkspaceTouchListener.java#onTouch
                                // canHandleLongPress: AbstractFloatingView.getTopOpenView(mLauncher) == null && mLauncher.isInState(NORMAL).
                                // edgeMarginPx: DeviceProfile's R.dimen.dynamic_grid_edge_margin, 10.77dp.
                                // Workspace.onWallpaperTap sends the tap to the wallpaper at its place on the screen, so a live wallpaper reacts:
                                // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Workspace.java#onWallpaperTap
                                .workspaceTouchListener(
                                    canHandleLongPress = { !wallpaperMenu.shown && side.targetValue == Side.CLOSED && sheet.targetValue == Sheet.CLOSED },
                                    insets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
                                    edgeMarginPx = with(density) { 10.77.dp.toPx() },
                                    direction = direction,
                                    showDefaultOptions = { x, y -> wallpaperMenu.open(x, y) },
                                    onWallpaperTap = { position, secondary ->
                                        val position0 = IntArray(2).also { rootView.getLocationOnScreen(it) }
                                        val command = if (secondary) WallpaperManager.COMMAND_SECONDARY_TAP else WallpaperManager.COMMAND_TAP
                                        val x = position0[0] + position.x.toInt()
                                        val y = position0[1] + position.y.toInt()
                                        if (sendWallpaperCommand != null) sendWallpaperCommand(command, x, y) else runCatching {
                                            WallpaperManager.getInstance(rootView.context).sendWallpaperCommand(rootView.windowToken, command, x, y, 0, null)
                                        }
                                    }
                                )
                                // The node's actions only while no panel is open (AccessibilityActionsView is important for accessibility in NORMAL only).
                                // A long press with no touch opens the options about the middle, as KeyboardShortcutsDelegate's showDefaultOptions(-1, -1).
                                .semantics {
                                    // The home's node is "Home screen" (LauncherState.getTitle's words), its actions below.
                                    contentDescription = titles.getTitle(PanelKind.NONE)
                                    onLongClick(label = homeOptions) { wallpaperMenu.open(-1f, -1f); true }
                                    customActions = createAccessibilityNodeInfo(allApps, wallpaperItems)
                                }
                        }
                    )
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) { PillMenu(wallpaperMenu, wallpaperItems, placement = PillPlacement.BESIDE) }
            }

            // The header, over the scrim and under the panels, in place of the status bar: it shows as far as a panel is open, with the panels'
            // content alpha, and is hidden from accessibility otherwise (it is always composed so that its height is known; it reads nothing
            // and answers no tap while no panel is open).
            val headerShown = leftVisible || rightVisible || bottomVisible || anyOpen
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PanelHeader(
                    shown = headerShown,
                    dateMode = dateMode,
                    onOpen = panelActions.openPackage,
                    onSettings = panelActions.openSettings,
                    // Shut after a launch from the header, as panelActions wraps openPackage; Settings leaves the panel open under it.
                    onLaunched = { close() },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .onSizeChanged { headerPx = it.height }
                        .graphicsLayer { alpha = ShadeInterpolation.getContentAlpha(progress()) }
                        .then(if (headerShown) Modifier else Modifier.clearAndSetSemantics { })
                )
            }

            // The panels stay composed all the time, as Trebuchet keeps its apps view in the hierarchy and only moves it
            // (AllAppsTransitionController.setProgress sets getAppsViewProgressTranslationY to progress * shiftRange, and its MultiValueAlpha with
            // setUpdateVisibility hides the view at alpha 0,
            // https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AllAppsTransitionController.java),
            // so a swipe never composes a panel. Closed, a panel sits fully off the screen (its travel is its size, so no touch reaches it),
            // draws nothing (alpha 0 from the shade's content alpha) and is hidden from accessibility services.
            if (hasLeft) {
                SidePanel(
                    layout.left, Panel.LEFT, state, pinned, panelActions, appsGrid, sideWidth, top, bottom,
                    allAppsIconSizePx = allAppsIconSizePx,
                    direction = direction,
                    progress = leftProgress, travelX = { -sideTravel + side.offsetOrZero() },
                    close = remember(side, flingVelocity, sideSuccess) { side.closeWithScroll(Side.LEFT, flingVelocity, sideSuccess) { gridAtStart } },
                    open = leftVisible || side.targetValue == Side.LEFT,
                    workScroll = workScroll,
                    pull = pulls.left
                )
            }
            if (hasRight) {
                SidePanel(
                    layout.right, Panel.RIGHT, state, pinned, panelActions, appsGrid, sideWidth, top, bottom,
                    allAppsIconSizePx = allAppsIconSizePx,
                    direction = direction,
                    progress = rightProgress, travelX = { sideTravel + side.offsetOrZero() },
                    close = remember(side, flingVelocity, sideSuccess) { side.closeWithScroll(Side.RIGHT, flingVelocity, sideSuccess) { gridAtStart } },
                    open = rightVisible || side.targetValue == Side.RIGHT,
                    workScroll = workScroll,
                    pull = pulls.right
                )
            }
            val bottomOpen = bottomVisible || sheet.targetValue == Sheet.OPEN
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
            when (layout.bottom) {
                // Recents at the bottom is a full page too, the same size and travel as Apps.
                PanelKind.RECENTS -> RecentsPanel(
                    state,
                    panelActions,
                    allAppsIconSizePx,
                    progress = bottomProgress,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottom)
                        .fillMaxWidth()
                        .height(appsHeight)
                        .graphicsLayer { translationY = bottomTravel + sheet.offsetOrZero() }
                        .then(if (bottomOpen) Modifier else Modifier.clearAndSetSemantics { })
                )
                // Apps at the bottom is screen wide and as high as the screen under the header, its travel the same.
                PanelKind.APPS -> AppsPanel(
                    state, pinned, panelActions, bottomGrid, allAppsIconSizePx,
                    edge = Panel.BOTTOM,
                    progress = bottomProgress,
                    close = remember(sheet, flingVelocity, sheetSuccess) { sheet.closeWithScrollDown(flingVelocity, sheetSuccess) { bottomGridAtTop } },
                    workScroll = workScroll,
                    // No bottom padding (ActivityAllAppsContainerView#setInsets): the panel ends at the screen's bottom; the travel is unchanged, the
                    // panel's top still at the header and its height now reaching the screen's bottom, so bottomTravel takes it fully off.
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(bottomAppsHeight)
                        .graphicsLayer { translationY = bottomTravel + sheet.offsetOrZero() }
                        .allAppsStretch(pulls.bottom, vertical = true, origin = TransformOrigin(0.5f, 1f))
                        .then(if (bottomOpen) Modifier else Modifier.clearAndSetSemantics { })
                )
                PanelKind.NONE -> Unit
            }
            }

            // The tabs on the side edges that have a panel, hidden while a panel is open; the tab opens its panel. The bottom has none: the swipe up.
            // They fade in and out with their window (EdgeTabWindowAnimation: the platform's fade_in and fade_out, EdgeTabWindow.kt); the 48 dp
            // target around the tab animates nothing (requests.md point 49).
            if (hasLeft && !anyOpen) {
                Box(Modifier.align(Alignment.CenterStart)) {
                    EdgeEntry(panelName(layout.left), left = true, direction = direction, visibility = edgeTabs, windowShown = !anyOpen, onSwipeDown = shadeSwipe) {
                        scope.launch { side.animateTo(Side.LEFT, spring) }
                    }
                }
            }
            if (hasRight && !anyOpen) {
                Box(Modifier.align(Alignment.CenterEnd)) {
                    EdgeEntry(panelName(layout.right), left = false, direction = direction, visibility = edgeTabs, windowShown = !anyOpen, onSwipeDown = shadeSwipe) {
                        scope.launch { side.animateTo(Side.RIGHT, spring) }
                    }
                }
            }
        }
    }
    }
    }
}

// A panel on the left or right edge, the one its kind says: Apps (three columns, closing with the grid's leftover drag) or Recents (the side's
// width, centred vertically). It comes in from its edge by [travelX], the state's offset. The sides follow Trebuchet's drawer, which fills the
// height (AllAppsContainerView, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java).
@Composable
private fun BoxScope.SidePanel(
    kind: PanelKind,
    edge: Panel,
    state: LauncherState,
    pinned: List<PinnedRow>,
    actions: HomeActions,
    grid: LazyGridState,
    width: Dp,
    top: Dp,
    bottom: Dp,
    /** The screen's one icon size in px, HomeContent's updateAllAppsIconSize. */
    allAppsIconSizePx: Int,
    /** The real direction of the screen, given back to the panel's content inside the left to right frame. */
    direction: LayoutDirection,
    progress: () -> Float,
    travelX: () -> Float,
    close: androidx.compose.ui.input.nestedscroll.NestedScrollConnection,
    open: Boolean,
    workScroll: Int,
    /** The stretch of the Apps panel pulled past its open end. */
    pull: AllAppsPull
) {
    val left = edge == Panel.LEFT
    // Closed, the panel stays composed off the screen and is hidden from accessibility services.
    val semantics = if (open) Modifier else Modifier.clearAndSetSemantics { }
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
    when (kind) {
        PanelKind.APPS -> AppsPanel(
            state, pinned, actions, grid, allAppsIconSizePx,
            edge = edge,
            progress = progress,
            modifier = Modifier
                .align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = top, bottom = bottom)
                .width(width)
                .fillMaxHeight()
                .graphicsLayer { translationX = travelX() }
                .allAppsStretch(pull, vertical = false, origin = TransformOrigin(if (left) 0f else 1f, 0.5f))
                .then(semantics),
            close = close,
            workScroll = workScroll
        )
        PanelKind.RECENTS -> RecentsPanel(
            state, actions, allAppsIconSizePx,
            progress = progress,
            modifier = Modifier
                .align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = top, bottom = bottom)
                .width(width)
                .fillMaxHeight()
                .graphicsLayer { translationX = travelX() }
                .then(semantics)
        )
        PanelKind.NONE -> Unit
    }
    }
}

/**
 * AllAppsTransitionController's shift range alone, in px: mShiftRange, read by getShiftRange and given by setShiftRange, which "updates the total
 * scroll range but does not update the UI" (the panels read it at their next composition).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setShiftRange
 */
private class HeaderShiftRange {
    private var mShiftRange = 0

    fun getShiftRange(): Int = mShiftRange

    fun setShiftRange(shiftRange: Int) {
        mShiftRange = shiftRange
    }
}

/**
 * DeviceProfile.updateAllAppsIconSize, its fixed grid (mIsScalableGrid false): one size for every icon of all apps, allAppsIconSizePx =
 * Math.max(1, pxFromDp(invIconSizeDp, mMetrics, scale)), set once per device profile; BubbleTextView takes it as defaultIconSize for
 * DISPLAY_ALL_APPS and DISPLAY_PREDICTION_ROW alike. Here invIconSizeDp is the side Apps panel's icon as AppsPanel had it: the pane ([widthPx])
 * less setInsets' left and right margins ([insetsLeft], [insetsRight], AppsPanel.kt's setInsets), shared by its [numShownAllAppsColumns]
 * (AppsPanel's COLUMNS), 60 % of a column, 44 to 72 dp. HomeContent computes it once from the side panel's width, whichever panels the layout
 * has, and gives it to the side and bottom Apps panels and to Recents.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/DeviceProfile.java#updateAllAppsIconSize
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#L268-L274
 * not ported: allAppsBorderSpacePx (the cells have no space between them: CELL_SIDE pads each cell inside)
 * not ported: allAppsCellHeightPx and cellContentHeight (each panel measures its row on its names, rememberLabelHeight)
 * not ported: allAppsIconTextSizePx and pxFromSp (the names are cellLabel, Material's bodyMedium, sized by CellLabel's own auto size)
 * not ported: allAppsIconDrawablePaddingPx and getNormalizedIconDrawablePadding (the gap under the icon is LABEL_GAP)
 * not ported: inv's allAppsIconSize, allAppsIconTextSize, allAppsCellSize and allAppsBorderSpaces with mTypeIndex (the scalable grid's tables per
 * device type: the size here follows the side pane's width, not a table)
 * not ported: scale (Settings' Text size scales the names only; the icon keeps its size)
 * not ported: extraWidthRequired and numBorders (a border space given back to a cell too narrow: there is none to give)
 */
internal fun Density.updateAllAppsIconSize(widthPx: Int, insetsLeft: Int, insetsRight: Int, numShownAllAppsColumns: Int = COLUMNS): Int {
    // setInsets: mlp.leftMargin = insets.left; mlp.rightMargin = insets.right.
    val availableWidthPx = widthPx - insetsLeft - insetsRight
    val cellWidth = availableWidthPx.toDp() / numShownAllAppsColumns
    val invIconSizeDp = (cellWidth * 0.6f).coerceIn(44.dp, 72.dp)
    return max(1, invIconSizeDp.roundToPx())
}

/**
 * updateAllAppsIconSize where a cell no longer fits the icon (its scalable grid's last case, allAppsBorderSpacePx.x already 0 here):
 * allAppsIconSizePx = Math.min(allAppsIconSizePx, allAppsCellWidthPx). A panel's allAppsCellWidthPx is its column less CELL_SIDE on each side,
 * the room the cell's padding leaves the icon: the side Apps panel's always fits it, a narrow column of Recents or of the bottom panel may not.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/DeviceProfile.java#updateAllAppsIconSize
 */
internal fun allAppsIconSizeInCell(allAppsIconSizePx: Int, allAppsCellWidthPx: Int): Int {
    if (allAppsCellWidthPx < allAppsIconSizePx) {
        return min(allAppsIconSizePx, allAppsCellWidthPx)
    }
    return allAppsIconSizePx
}

/**
 * LauncherState.getTitle: the title of a state, R.string.home_screen for every state of the model's; here the panel's name for a panel settled
 * open (Apps, Recents), the home's otherwise.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/LauncherState.java#getTitle
 */
internal class StateTitles(private val home: String, private val apps: String, private val recents: String) {
    fun getTitle(state: PanelKind): String = when (state) {
        PanelKind.NONE -> home
        PanelKind.APPS -> apps
        PanelKind.RECENTS -> recents
    }
}

/**
 * Launcher.onStateSetEnd, the part a screen reader hears: "dispatch window state changed" (getWindow().getDecorView().sendAccessibilityEvent(
 * TYPE_WINDOW_STATE_CHANGED)), then "Set screen title for Talkback" (setTitle(state.getTitle())), in that order.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onStateSetEnd
 * not ported: getAppWidgetHolder().setStateIsNormal, setClipChildren, finishAutoCancelActionMode, removeActivityFlags, sendStateEventToTest, the
 * NORMAL state's install queue and rotation request (RotationHelper's), the Apps reset and its exit log (no widgets, workspace, action mode, test
 * protocol, install queue or stats here)
 */
internal fun onStateSetEnd(launcher: android.app.Activity?, state: String) {
    // dispatch window state changed
    launcher?.window?.decorView?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
    // Set screen title for Talkback
    launcher?.title = state
}

/**
 * Runs [onStateSetEnd] each time the settled [state] changes, never for the one the home started in (Launcher.onCreate set its title,
 * setTitle(R.string.home_screen)): [mPrevLauncherState] is the state it last ended on.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onStateSetEnd
 */
@Composable
internal fun OnStateSetEnd(launcher: android.app.Activity?, state: String) {
    var mPrevLauncherState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (state != mPrevLauncherState) {
            mPrevLauncherState = state
            onStateSetEnd(launcher, state)
        }
    }
}

/** The name of a panel, the description of its edge tab. */
@Composable
private fun panelName(kind: PanelKind): String = stringResource(if (kind == PanelKind.RECENTS) R.string.entry_recents else R.string.entry_apps)

/**
 * The least strength of the scrim while the system does not blur windows: SystemUI's BUSY_SCRIM_ALPHA, 1
 * (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimController.java).
 */
private const val MIN_SCRIM_STRENGTH = 1f

private const val MIN_ALPHA_SEARCH_MAX_ITERATIONS = 10
private const val MIN_ALPHA_SEARCH_PRECISION = 1

/**
 * Composites two potentially translucent colours over each other (ARGB ints), SRC_OVER, as androidx's ColorUtils does.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#compositeColors
 * not ported: calculateContrast (in app/src/main/java/com/yaz/launcher/ui/component/ZoneSurface.kt#calculateContrast)
 * not ported: calculateLuminance (platform: Compose's Color.luminance gives it)
 * not ported: circularInterpolate, colorToHSL, colorToLAB, colorToXYZ, constrain, distanceEuclidean, HSLToColor, pivotXyzComponent, getTempDouble3Array (platform: colour spaces the scrim never reads)
 */
internal fun compositeColors(foreground: Int, background: Int): Int {
    val bgAlpha = background ushr 24
    val fgAlpha = foreground ushr 24
    val a = compositeAlpha(fgAlpha, bgAlpha)

    val r = compositeComponent((foreground shr 16) and 0xFF, fgAlpha, (background shr 16) and 0xFF, bgAlpha, a)
    val g = compositeComponent((foreground shr 8) and 0xFF, fgAlpha, (background shr 8) and 0xFF, bgAlpha, a)
    val b = compositeComponent(foreground and 0xFF, fgAlpha, background and 0xFF, bgAlpha, a)

    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#compositeAlpha
private fun compositeAlpha(foregroundAlpha: Int, backgroundAlpha: Int): Int =
    0xFF - (((0xFF - backgroundAlpha) * (0xFF - foregroundAlpha)) / 0xFF)

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#compositeComponent
private fun compositeComponent(fgC: Int, fgA: Int, bgC: Int, bgA: Int, a: Int): Int {
    if (a == 0) return 0
    return ((0xFF * fgC * fgA) + (bgC * bgA * (0xFF - fgA))) / (a * 0xFF)
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#setAlphaComponent
private fun setAlphaComponent(color: Int, alpha: Int): Int {
    require(alpha in 0..255) { "alpha must be between 0 and 255." }
    return (color and 0x00ffffff) or (alpha shl 24)
}

internal val LocalPanelGrounds = compositionLocalOf<List<Color>> { emptyList() }

/**
 * What lies under the panels' header: the [scrim] at [alpha] (0 to 1) composited on each opaque colour of [background], the scrim alone while none is known.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#compositeColors
 * not ported: calculateContrast (in app/src/main/java/com/yaz/launcher/ui/component/ZoneSurface.kt#calculateContrast)
 * not ported: calculateLuminance (platform: Compose's Color.luminance gives it)
 * not ported: circularInterpolate, colorToHSL, colorToLAB, colorToXYZ, constrain, distanceEuclidean, HSLToColor, pivotXyzComponent, getTempDouble3Array (platform: colour spaces the scrim never reads)
 */
internal fun compositeGrounds(scrim: Color, alpha: Float, background: List<Color>): List<Color> {
    if (background.isEmpty()) return listOf(scrim.copy(alpha = 1f))
    val foreground = setAlphaComponent(scrim.toArgb(), Math.round(alpha.coerceIn(0f, 1f) * 255f))
    return background.map { Color(compositeColors(foreground, it.copy(alpha = 1f).toArgb())) }
}

/**
 * The least alpha, in [0, 255], of the [scrim] colour that leaves [content] at [minContrastRatio] over the scrim composited on the opaque
 * [wallpaper] colour, or -1 when even the opaque scrim does not; the binary search of androidx's ColorUtils.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#calculateMinimumAlpha
 * Adapted: the alpha moves on the background layer, the scrim under the text, where the original moves the foreground's (the contrast is the
 * content's over compositeColors(scrim at the alpha, wallpaper)); the lower bound is [lowest], the alpha of the strength the user chose
 * (known not to reach the ratio when the search is called), where the original starts at 0.
 * not ported: calculateContrast (in app/src/main/java/com/yaz/launcher/ui/component/ZoneSurface.kt#calculateContrast)
 * not ported: calculateLuminance (platform: Compose's Color.luminance gives it)
 * not ported: circularInterpolate, colorToHSL, colorToLAB, colorToXYZ, constrain, distanceEuclidean, HSLToColor, pivotXyzComponent, getTempDouble3Array (platform: colour spaces the scrim never reads)
 */
internal fun calculateMinimumAlpha(scrim: Color, content: Color, wallpaper: Color, minContrastRatio: Double, lowest: Int = 0): Int {
    val background = wallpaper.toArgb()
    require((background ushr 24) == 255) { "background can not be translucent: #" + Integer.toHexString(background) }

    // First lets check that a fully opaque scrim has sufficient contrast
    var testBackground = compositeColors(setAlphaComponent(scrim.toArgb(), 255), background)
    var testRatio = calculateContrast(content, Color(testBackground))
    if (testRatio < minContrastRatio) {
        // Fully opaque scrim does not have sufficient contrast, return error
        return -1
    }

    // Binary search to find a value with the minimum value which provides sufficient contrast
    var numIterations = 0
    var minAlpha = lowest
    var maxAlpha = 255

    while (numIterations <= MIN_ALPHA_SEARCH_MAX_ITERATIONS &&
        (maxAlpha - minAlpha) > MIN_ALPHA_SEARCH_PRECISION
    ) {
        val testAlpha = (minAlpha + maxAlpha) / 2

        testBackground = compositeColors(setAlphaComponent(scrim.toArgb(), testAlpha), background)
        testRatio = calculateContrast(content, Color(testBackground))

        if (testRatio < minContrastRatio) {
            minAlpha = testAlpha
        } else {
            maxAlpha = testAlpha
        }

        numIterations++
    }

    // Conservatively return the max of the range of possible alphas, which is known to pass.
    return maxAlpha
}

/**
 * The strength of the panels' scrim: [dim] (0 to 1) while [content] reaches [minContrastRatio] over the scrim at [dim] on every one of the
 * [wallpapers] colours, else the largest of the least alphas calculateMinimumAlpha finds for the colours it falls short on, as a fraction.
 * No wallpaper colour known: [dim]. A scrim that cannot reach it even opaque (-1) is drawn opaque, the best it gives.
 */
/**
 * readableOver on the panels' scrim, which lies over several wallpaper colours: the weakest one for [foreground] is the background, then
 * readableOver as it is: the [foreground] kept while it reaches [keep], else the better of it and [other], else [third] against that one.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ZoneSurface.kt#readableOver
 */
internal fun readableOverPanel(
    backgrounds: List<Color>,
    foreground: Color,
    other: Color,
    ratio: Double,
    third: Color? = null,
    keep: Double = LABEL_CONTRAST,
): Color {
    val background = backgrounds.minByOrNull { calculateContrast(foreground, it) } ?: return foreground
    return readableOver(background, foreground, other, ratio, third, keep)
}

internal fun panelScrimStrength(scrim: Color, content: Color, wallpapers: List<Color>, dim: Float, minContrastRatio: Double = LABEL_CONTRAST): Float {
    val dimAlpha = (dim.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
    var strongest = dim
    for (wallpaper in wallpapers) {
        val opaque = wallpaper.copy(alpha = 1f)
        // The scrim at the dim exactly, as the screen composites it.
        val atDim = compositeColors(setAlphaComponent(scrim.toArgb(), (dim.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)), opaque.toArgb())
        if (calculateContrast(content, Color(atDim)) >= minContrastRatio) continue
        val least = calculateMinimumAlpha(scrim, content, opaque, minContrastRatio, dimAlpha)
        strongest = maxOf(strongest, (if (least < 0) 255 else least) / 255f)
    }
    return strongest
}

// The part of the way to [end] that [offset] has covered, 0 to 1; 0 while the anchors are not set (NaN) or the end is the rest place.
// Trebuchet's DepthController derives the blur from the state's progress the same way:
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/quickstep/src/com/android/launcher3/statehandlers/DepthController.java
private fun fractionOf(offset: Float, end: Float): Float = if (end.isNaN() || end == 0f) 0f else (offset / end).coerceIn(0f, 1f)

// AccessibilityActionsView.createAccessibilityNodeInfo: the workspace's node carries the action "Apps list" (R.string.all_apps_button_label, performed
// by goToState(ALL_APPS)), then one action per OptionItem of OptionsPopupView.getOptions (item.label, performed by item.clickListener). Here the node
// is the wallpaper's (the scrim box that holds the long press): [allApps] holds one entry per panel the layout has, the label and what the tabs do
// to open it, then [getOptions] are our long press options, Wallpaper and Settings.
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/AccessibilityActionsView.java#createAccessibilityNodeInfo)
// not ported: performAccessibilityAction (Compose runs the lambda of the custom action that was chosen: goToState and item.clickListener are those
// lambdas, below), the constructors (a view's), onStateTransitionComplete (setImportantForAccessibility YES only in NORMAL: the actions are on the
// wallpaper's node only while no panel is open, see HomeContent), keyboardStateManager().setLaunchedFromA11y (no search field here), the stats
// log of item.eventId (no stats).
private typealias AccessibilityAction = CustomAccessibilityAction

private fun createAccessibilityNodeInfo(allApps: List<Pair<String, () -> Unit>>, getOptions: List<PillItem>): List<AccessibilityAction> {
    val info = mutableListOf<AccessibilityAction>()
    for ((label, goToState) in allApps) {
        info.add(AccessibilityAction(label) { goToState(); true })
    }
    for (item in getOptions) {
        info.add(AccessibilityAction(item.label) { item.action(); true })
    }
    return info
}

// WorkspaceTouchListener's long press states: STATE_PENDING_PARENT_INFORM is the one between the long press and the next event, which tells the
// workspace to drop its touch; then STATE_COMPLETED, and every later event is eaten.
private const val STATE_CANCELLED = 0
private const val STATE_REQUESTED = 1
private const val STATE_PENDING_PARENT_INFORM = 2
private const val STATE_COMPLETED = 3

// TouchUtil.isMouseRightClickDownOrMove: the event comes from the mouse and its secondary (right) button is down.
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/TouchUtil.java#isMouseRightClickDownOrMove)
private fun isMouseRightClickDownOrMove(ev: PointerEvent): Boolean =
    ev.changes.first().type == PointerType.Mouse && ev.buttons.isSecondaryPressed

// not ported: CheckLongPressHelper.isStylusButtonPressed (WorkspaceTouchListener of 23.0 opens its menu by a mouse's right click only, not a stylus
// button: requests.md point 24)

// The touch listener of the bare wallpaper, WorkspaceTouchListener.onTouch: a long press (the system's timeout, GestureDetector.onLongPress) shows the
// default options at the touch point, only inside the window less the system insets and the edge margin (mTempRect.inset(edgeMarginPx)); it is
// cancelled once the finger moves past the touch slop (GestureDetector removes its LONG_PRESS message there, the listener's own check at twice
// the slop never comes first), when a second finger goes down (cancelTaps), or when another gesture took the touch (mWorkspace.isHandlingTouch);
// a mouse right click (TouchUtil.isMouseRightClickDownOrMove) shows them at once, a stylus button does not (requests.md point 24).
// The up of a touch nobody took is Workspace.onWallpaperTap, also after the menu opened: COMMAND_TAP for the first finger, COMMAND_SECONDARY_TAP
// for another one (the callback sends it to the wallpaper). The shape of the gesture loop is detectTapGestures' (Compose's tap recipe, waitForLongPress and consumeUntilUp).
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/WorkspaceTouchListener.java#onTouch)
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Workspace.java#onWallpaperTap)
// (https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/TapGestureDetector.kt#detectTapGestures)
private fun Modifier.workspaceTouchListener(
    canHandleLongPress: () -> Boolean,
    insets: WindowInsets,
    edgeMarginPx: Float,
    direction: LayoutDirection,
    showDefaultOptions: (Float, Float) -> Unit,
    onWallpaperTap: (Offset, Boolean) -> Unit
): Modifier = pointerInput(Unit) {
    // Use twice the touch slop as we are looking for long press which is more likely to cause movement.
    val mTouchSlop = 2 * viewConfiguration.touchSlop
    awaitEachGesture {
        val ev = awaitFirstDown(requireUnconsumed = false)
        ev.consume()
        var mLongPressState = STATE_CANCELLED
        val mTouchDownPoint = ev.position
        fun cancelLongPress() {
            mLongPressState = STATE_CANCELLED
        }
        fun maybeShowMenu() {
            if (mLongPressState == STATE_REQUESTED) {
                if (canHandleLongPress()) {
                    mLongPressState = STATE_PENDING_PARENT_INFORM
                    showDefaultOptions(mTouchDownPoint.x, mTouchDownPoint.y)
                } else {
                    cancelLongPress()
                }
            }
        }
        // Check if we can handle long press, and if the event is not near the edges.
        var handleLongPress = canHandleLongPress()
        if (handleLongPress) {
            val mTempRect = Rect(
                insets.getLeft(this, direction).toFloat(), insets.getTop(this).toFloat(),
                (size.width - insets.getRight(this, direction)).toFloat(), (size.height - insets.getBottom(this)).toFloat()
            ).deflate(edgeMarginPx)
            handleLongPress = mTempRect.contains(mTouchDownPoint)
        }
        if (handleLongPress) {
            mLongPressState = STATE_REQUESTED
            // Mouse right button's ACTION_DOWN should immediately show menu
            if (isMouseRightClickDownOrMove(currentEvent)) maybeShowMenu()
        }
        // GestureDetector.onTouchEvent's own state: the LONG_PRESS message (armed at the down, removed when the finger leaves the tap region, when a
        // second finger goes down, or at the up) and the focus point of the fingers.
        // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/view/GestureDetector.java#onTouchEvent
        // not ported: onTouchEvent's double tap, fling, scroll, deep press, context click and velocity tracking (the listener keeps only the long
        // press and the tap region), the ambiguous gesture classification (no touch classifier here)
        val mTouchSlopSquare = viewConfiguration.touchSlop.toInt() * viewConfiguration.touchSlop.toInt()
        var mAlwaysInTapRegion = true
        var mHandlerHasLongPress = mLongPressState == STATE_REQUESTED
        var mDownFocusX = mTouchDownPoint.x
        var mDownFocusY = mTouchDownPoint.y
        // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/view/GestureDetector.java#cancelTaps
        fun cancelTaps() {
            mHandlerHasLongPress = false
            mAlwaysInTapRegion = false
        }
        var lastUptime = ev.uptimeMillis
        while (true) {
            val event = if (mHandlerHasLongPress) {
                withTimeoutOrNull(ev.uptimeMillis + viewConfiguration.longPressTimeoutMillis - lastUptime) { awaitPointerEvent() }
            } else {
                awaitPointerEvent()
            }
            if (event == null) {
                // GestureDetector.dispatchLongPress, then the listener's onLongPress
                mHandlerHasLongPress = false
                maybeShowMenu()
                continue
            }
            lastUptime = event.changes.first().uptimeMillis
            val action = event.changes.firstOrNull { it.id == ev.id } ?: break
            // Determine focal point: the fingers' mean, the one that goes up left out while another stays down.
            val pointerUp = event.changes.any { it.changedToUpIgnoreConsumed() } && event.changes.any { it.pressed }
            val skipIndex = if (pointerUp) event.changes.indexOfFirst { it.changedToUpIgnoreConsumed() } else -1
            var sumX = 0f
            var sumY = 0f
            val count = event.changes.size
            for (i in 0 until count) {
                if (skipIndex == i) continue
                sumX += event.changes[i].position.x
                sumY += event.changes[i].position.y
            }
            val div = if (pointerUp) count - 1 else count
            val focusX = sumX / div
            val focusY = sumY / div
            if (event.changes.any { it.id != ev.id && it.changedToDownIgnoreConsumed() }) {
                // case MotionEvent.ACTION_POINTER_DOWN: cancel long press and taps
                mDownFocusX = focusX
                mDownFocusY = focusY
                cancelTaps()
            } else if (pointerUp) {
                // case MotionEvent.ACTION_POINTER_UP:
                mDownFocusX = focusX
                mDownFocusY = focusY
            } else if (mAlwaysInTapRegion && event.changes.none { it.changedToUpIgnoreConsumed() }) {
                // case MotionEvent.ACTION_MOVE: the finger left the tap region once it is past the touch slop, and the LONG_PRESS message goes
                val deltaX = (focusX - mDownFocusX).toInt()
                val deltaY = (focusY - mDownFocusY).toInt()
                val distance = (deltaX * deltaX) + (deltaY * deltaY)
                if (distance > mTouchSlopSquare) cancelTaps()
            }
            // The other finger's lift is ACTION_POINTER_UP: Workspace.onWallpaperTap(ev), as the first finger's ACTION_UP below.
            event.changes.firstOrNull { it.id != ev.id && it.changedToUpIgnoreConsumed() }?.let { onWallpaperTap(it.position, true) }
            if (mLongPressState == STATE_PENDING_PARENT_INFORM || mLongPressState == STATE_COMPLETED) {
                // We have handled the touch, so nobody needs to know anything anymore; the wallpaper still gets its tap on the up, "if
                // (!mWorkspace.isHandlingTouch()) mWorkspace.onWallpaperTap(ev)" being outside the long press states.
                mLongPressState = STATE_COMPLETED
                val lifted = action.changedToUpIgnoreConsumed()
                event.changes.forEach { it.consume() }
                if (lifted) onWallpaperTap(action.position, false)
                if (!action.pressed) break
                continue
            }
            if (action.isConsumed) {
                cancelLongPress()
                break
            }
            if (mLongPressState == STATE_REQUESTED) {
                if ((action.position - mTouchDownPoint).getDistance() > mTouchSlop) cancelLongPress()
            }
            if (action.changedToUp()) {
                onWallpaperTap(action.position, false)
                break
            }
            if (!action.pressed) break
        }
    }
}

// An entry on the left or right edge: a transparent tap target 48 dp wide (the Core App Quality touch target, reaching inwards from the edge)
// with the entry's description, so TalkBack finds it. The tab itself, 12 dp by 64 dp, is a window of its own that blurs the wallpaper
// (ui/component/EdgeTabWindow.kt's EdgeTab, like Samsung Edge panels' handle), shown while no panel is open ([windowShown]).
// [left] is the physical edge (the frame is left to right): the tap target sits on it, and the tab's window, whose side is a start or an end of the
// real [direction] (Gravity.START), is given that direction and the side that lands on the same edge.
@Composable
private fun EdgeEntry(label: String, left: Boolean, direction: LayoutDirection, visibility: Int, windowShown: Boolean, onSwipeDown: (() -> Unit)?, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 48.dp, height = 96.dp)
            // No tick of its own: the panel that opens gives the one haptic (AllAppsTransitionController's, requests.md point 25).
            .sinkClickable(label, tick = false, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = if (left) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            EdgeTab(left == (direction == LayoutDirection.Ltr), visibility, label, windowShown, onClick, onSwipeDown)
        }
    }
}

private const val MAX_SYSUI_SCRIM_ALPHA = 255
private const val BOTTOM_MASK_HEIGHT_DP = 200
private const val TOP_MASK_HEIGHT_DP = 70

/**
 * What SysUiScrim reads of its container's insets: [top] the status bar's height in px, [bottom] the navigation bar's, [isGestureMode],
 * [isVerticalBarLayout] (a phone on its side) and [isTaskbarPresent] (a tablet). A test gives them its own.
 */
class Insets(
    val top: Int = 0,
    val bottom: Int = 0,
    val isGestureMode: Boolean = false,
    val isVerticalBarLayout: Boolean = false,
    val isTaskbarPresent: Boolean = false
)

private const val INVALID_RESOURCE_HANDLE = -1

/**
 * WindowManagerProxy.isGestureNav: the system's integer config_navBarInteractionMode is 2 (ResourceUtils.getIntegerByName reads the integer
 * of the "android" package by its name, [INVALID_RESOURCE_HANDLE] when it has none).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/window/WindowManagerProxy.java#L400-L403
 */
internal fun isGestureNav(context: Context): Boolean {
    val resources = context.resources
    val id = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
    return (if (id != 0) resources.getInteger(id) else INVALID_RESOURCE_HANDLE) == 2
}

/** Which of the two scrims SysUiScrim draws: mDrawTopScrim and mDrawBottomScrim. */
class SysUiScrim(val mDrawTopScrim: Boolean, val mDrawBottomScrim: Boolean)

/**
 * SysUiScrim.onInsetsChanged: the top scrim when the status bar has a height (insets.top > 0); the bottom one when the device is in 3 button
 * navigation, the taskbar is not present and the hotseat is horizontal (not a vertical bar layout). Here a hidden or absent navigation bar
 * (no inset) has none to scrim.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/graphics/SysUiScrim.java#onInsetsChanged
 */
internal fun onInsetsChanged(insets: Insets): SysUiScrim = SysUiScrim(
    mDrawTopScrim = insets.top > 0,
    mDrawBottomScrim = !insets.isVerticalBarLayout && !insets.isGestureMode && !insets.isTaskbarPresent && insets.bottom > 0
)

// The top mask's three stops (0x3DFFFFFF, 0x0AFFFFFF, 0x00FFFFFF at 0, 0.7, 1) painted in 0xFF222222, and the bottom one's two (0x00FFFFFF to
// 0x2FFFFFFF) in the paint's default black: only the mask's alpha counts, the paint's colour gives the rest.
private val mTopMaskBitmap = arrayOf(0f to Color(0x3D222222), 0.7f to Color(0x0A222222), 1f to Color(0x00222222))
private val mBottomMaskBitmap = arrayOf(0f to Color(0x00000000), 1f to Color(0x2F000000))

/**
 * SysUiScrim.draw: the top and bottom scrims, over the wallpaper, drawn unless the wallpaper has dark text ([mHideSysUiScrim], isWorkspaceDarkText)
 * and only while [mSysUiProgress] is over 0 (reapplySysUiAlpha: the paints' alpha is MAX_SYSUI_SCRIM_ALPHA times it). The top mask is
 * TOP_MASK_HEIGHT_DP (70 dp) high from the top, the bottom one BOTTOM_MASK_HEIGHT_DP (200 dp) from the bottom.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/graphics/SysUiScrim.java#draw
 * not ported: mScreenOnListener, mAnimateScrimOnNextDraw and mSysUiAnimMultiplier, the 600 ms fade after the screen was off (platform: no screen-on tracker reaches a composable draw)
 * not ported: createDitheredAlphaMask and ALPHA_MASK_BITMAP_WIDTH_DP, the 2 dp alpha bitmap (platform: Compose's gradient brush draws the same stops)
 * not ported: setSize, skipScrimAnimation and the attach listener (platform: the draw scope knows its size)
 */
internal fun Modifier.draw(mHideSysUiScrim: Boolean, scrim: SysUiScrim, mSysUiProgress: () -> Float): Modifier = drawBehind {
    if (!mHideSysUiScrim) {
        val value = mSysUiProgress()
        if (value <= 0f) return@drawBehind
        val mTopMaskHeight = TOP_MASK_HEIGHT_DP.dp.toPx()
        val mBottomMaskHeight = BOTTOM_MASK_HEIGHT_DP.dp.toPx()
        val factor = Math.round(MAX_SYSUI_SCRIM_ALPHA * minOf(value, 1f)) / MAX_SYSUI_SCRIM_ALPHA.toFloat()
        if (scrim.mDrawTopScrim) {
            drawRect(Brush.verticalGradient(*mTopMaskBitmap, endY = mTopMaskHeight), size = Size(size.width, mTopMaskHeight), alpha = factor)
        }
        if (scrim.mDrawBottomScrim) {
            translate(top = size.height - mBottomMaskHeight) {
                drawRect(Brush.verticalGradient(*mBottomMaskBitmap, endY = mBottomMaskHeight), size = Size(size.width, mBottomMaskHeight), alpha = factor)
            }
        }
    }
}
