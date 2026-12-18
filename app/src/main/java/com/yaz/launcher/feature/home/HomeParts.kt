package com.yaz.launcher.feature.home

// The pieces the panels share.
// - AppIcon: an app's icon in a pane of glass of the chosen shape (the pane as the base kit's GlassIcon, a ZoneSurface), the layers made into
//   bitmaps at the size shown as Store's AppIcon does (YAZ/Store at HEAD, feature/home/AppIcon.kt), cut to the shape, themed if asked.
// - HomeActions: what the panels ask of the screen; the stateful HomeScreen answers with AppActions and AppShortcuts.
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.yaz.launcher.LocalSystemUiController
import com.yaz.launcher.LocalWallpaperColorHints
import com.yaz.launcher.R
import com.yaz.launcher.SystemUiController
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.supportsDarkText
import com.yaz.launcher.data.apps.LaunchSource
import com.yaz.launcher.data.apps.ProfileInfo
import com.yaz.launcher.data.apps.ProfileKind
import com.yaz.launcher.data.settings.IconShape
import com.yaz.launcher.data.settings.PinnedActivity
import com.yaz.launcher.ui.component.PillMenuState
import com.yaz.launcher.ui.component.ZoneSurface
import com.yaz.launcher.ui.icon.IconCache
import com.yaz.launcher.ui.icon.IconKey
import com.yaz.launcher.ui.icon.toComposeShape

/** How the app icons are drawn: the shape the user chose, and whether the icons with a monochrome layer take the theme's colours. */
data class IconStyle(val shape: IconShape = IconShape.CIRCLE, val themed: Boolean = false)

/** Fed from the settings by HomeContent; the panels' [AppIcon] read it. */
val LocalIconStyle = compositionLocalOf { IconStyle() }

/**
 * The icon of [entry], [size] wide, in a pane of glass of the chosen shape. The two layers of the icon are cut to the shape (the
 * pictures are made at the size shown, kept by IconCache and built off the main thread); themed, the monochrome picture is tinted with onPrimaryContainer on a
 * primaryContainer ground, as Launcher3's ThemedIconDrawable draws it in its themed_icon_color over themed_icon_background_color
 * (https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/mono/ThemedIconDrawable.kt,
 * SRC_IN colour filters on the mono bitmap and the background); the Material You roles stand for the two fixed colours. An icon without
 * a monochrome layer is made one by MonochromeIconFactory ([renderMonochrome]). The profile's badge is drawn last, over the whole icon.
 * Over the pane, [LocalAppMarks] adds the notification dot (top end) and the mark of an update waiting in Store (top start), see AppMarks.kt.
 */
@Composable
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier, forceHideDot: Boolean = false) {
    val style = LocalIconStyle.current
    val shape = style.shape.toComposeShape()
    val colors = MaterialTheme.colorScheme
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val ground = colors.primaryContainer.toArgb()
    val tint = colors.onPrimaryContainer.toArgb()
    // The picture comes from IconCache (Trebuchet's IconCache idea, see IconRender.kt): a hit is read at once, in the same composition; else
    // it is built on the icon worker and the pane shows alone until it arrives, so scrolling a new column draws no bitmap on the main thread.
    // The previews and the screenshot tests (inspection mode) wait for no worker and build it in place.
    val inspection = LocalInspectionMode.current
    val key = IconKey(entry.listKey(), entry.icon, px, style.shape, style.themed, if (style.themed) ground else 0, if (style.themed) tint else 0)
    // The app keeps its last picture while the new one is built (key changed, listKey the same: a new shape, a new theme colour, an updated package):
    // Trebuchet's BubbleTextView keeps drawing its icon until applyIconAndLabel sets the new one
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java).
    // Only a first appearance (another app in the slot) shows the pane alone.
    val listKey = entry.listKey()
    var held by remember(listKey) { mutableStateOf(IconCache.get(key) ?: if (inspection) IconCache.build(key) else null) }
    LaunchedEffect(key) { held = IconCache.load(key) }
    val picture = IconCache.get(key) ?: held
    val badge = remember(entry.icon) { entry.icon.badge?.asImageBitmap() }
    val marks = LocalAppMarks.current
    // The marks sit over the pane, both on the shape's edge: the notification dot at the top end, the update mark at the top start.
    Box(modifier.size(size)) {
        // The pane alone: the picture is drawn over it, not inside it, because the pane's surface clips its content to the shape with a
        // hard edge, which would cut the anti-aliased one again.
        ZoneSurface(shape = shape, modifier = Modifier.size(size)) { }
        picture?.let { ready ->
            // FastBitmapDrawable.updateFilter: "mPaint.setColorFilter(mIsDisabled ? getDisabledColorFilter(mDisabledAlpha) : mColorFilter)", the badge
            // keeps the normal filter (mBadge.setColorFilter(getColorFilter())).
            Image(ready, contentDescription = null, modifier = Modifier.size(size), colorFilter = if (entry.isDisabled()) DisabledColorFilter else null)
            if (badge != null) Image(badge, contentDescription = null, modifier = Modifier.size(size))
        }
        // The update mark over the whole icon as the dot below, on DotRenderer's other side (top start); both can show together.
        if (marks.update(entry)) UpdateMark(shape, size)
        // BubbleTextView.applyDotState / animateDotScale (AppMarks.kt): the dot grows in or out; it stays composed while its scale is above 0.
        val isDotted = marks.dot(entry)
        val mDotParams = applyDotState(isDotted, forceHideDot)
        val dotShown by remember { derivedStateOf { mDotParams.value > 0f } }
        // setForceHideDot(true) while the app's menu is open: nothing drawn, in the frame it opens.
        if (isDotted || dotShown) NotificationDot(shape, size, dotScale = { if (forceHideDot) 0f else mDotParams.value })
    }
}

/** The key of an app in a list: its activity in its profile. */
fun AppEntry.listKey(): String = "$packageName/$className/$userSerial"

// FastBitmapDrawable's DISABLED_DESATURATION and DISABLED_BRIGHTNESS
// (https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/FastBitmapDrawable.java#L58-L59).
private const val DISABLED_DESATURATION = 1f
private const val DISABLED_BRIGHTNESS = 0.5f

/**
 * FastBitmapDrawable.getDisabledColorFilter(float disabledAlpha)
 * (https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/FastBitmapDrawable.java#L355-L372):
 * the same matrix, a saturation of 0 concatenated with a brightness one (scale 0.5 on the colours, 127 added), as a Compose ColorFilter.
 */
private fun getDisabledColorFilter(disabledAlpha: Float): ColorFilter {
    val tempBrightnessMatrix = ColorMatrix()
    val tempFilterMatrix = ColorMatrix()

    tempFilterMatrix.setToSaturation(1f - DISABLED_DESATURATION)
    val scale = 1 - DISABLED_BRIGHTNESS
    val brightnessI = (255 * DISABLED_BRIGHTNESS).toInt()
    val mat = tempBrightnessMatrix.values
    mat[0] = scale
    mat[6] = scale
    mat[12] = scale
    mat[4] = brightnessI.toFloat()
    mat[9] = brightnessI.toFloat()
    mat[14] = brightnessI.toFloat()
    mat[18] = disabledAlpha
    // Android's preConcat: this = this x prematrix, which is Compose's timesAssign.
    tempFilterMatrix.timesAssign(tempBrightnessMatrix)
    return ColorFilter.colorMatrix(tempFilterMatrix)
}

/** FastBitmapDrawable.getDisabledColorFilter(): the filter of a disabled app's icon, at full alpha. */
private val DisabledColorFilter: ColorFilter = getDisabledColorFilter(1f)

/**
 * The label TalkBack reads for an app's cell: BubbleTextView.applyLabel sets the content description to the item's, "Disabled %1$s" of it when the
 * item is disabled (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#L535-L545).
 * The text drawn stays the plain label.
 */
@Composable
internal fun AppEntry.applyContentDescription(): String {
    if (isDisabled()) return stringResource(R.string.disabled_app_label, contentDescription)
    // BubbleTextView.applyDotState (lineage-23.0): `else if (hasDot()) setContentDescription(getAppLabelPluralString(contentDescription, count))`.
    val count = LocalAppMarks.current.getDotInfoForItem(this)
    return if (count != null) getAppLabelPluralString(contentDescription, count) else contentDescription
}

/**
 * SecondaryDropTarget.supportsAccessibilityDrop: `getButtonType(info, view) != INVALID`, here [HomeActions.getButtonType] (SecondaryDropTarget.getButtonType,
 * the check of the menu's Uninstall row), asked off the main thread and only while an accessibility service is on (the answer is a binder call per cell).
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/SecondaryDropTarget.java#supportsAccessibilityDrop)
 */
@Composable
internal fun supportsAccessibilityDrop(info: AppEntry, actions: HomeActions): Boolean {
    val accessibilityManager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    // The state of the accessibility services is listened to as Compose's accessibility delegate does, registered while the cell is attached and
    // removed when it leaves (registerAccessibilityListeners, onViewDetachedFromWindow's removeAccessibilityStateChangeListener and
    // removeTouchExplorationStateChangeListener): a service switched on later gives the cells already composed their Uninstall action.
    // (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/platform/AndroidComposeViewAccessibilityDelegateCompat.android.kt#enabledStateListener)
    var enabled by remember { mutableStateOf(accessibilityManager?.isEnabled == true) }
    DisposableEffect(accessibilityManager) {
        if (accessibilityManager == null) return@DisposableEffect onDispose { }
        enabled = accessibilityManager.isEnabled
        val enabledStateListener = AccessibilityManager.AccessibilityStateChangeListener { enabled = accessibilityManager.isEnabled }
        val touchExplorationStateListener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = accessibilityManager.isEnabled }
        accessibilityManager.addAccessibilityStateChangeListener(enabledStateListener)
        accessibilityManager.addTouchExplorationStateChangeListener(touchExplorationStateListener)
        onDispose {
            accessibilityManager.removeAccessibilityStateChangeListener(enabledStateListener)
            accessibilityManager.removeTouchExplorationStateChangeListener(touchExplorationStateListener)
        }
    }
    var buttonType by remember(info) { mutableIntStateOf(AppActions.INVALID) }
    LaunchedEffect(info, enabled) {
        if (enabled) buttonType = actions.getButtonType(info)
    }
    return buttonType != AppActions.INVALID
}

// LauncherAccessibilityDelegate.LauncherAction: an action's id and label, here a CustomAccessibilityAction (its label and what it runs).
internal typealias LauncherAction = CustomAccessibilityAction

// LauncherAccessibilityDelegate's DEEP_SHORTCUTS and UNINSTALL (R.id.action_deep_shortcuts, R.id.action_uninstall).
private const val DEEP_SHORTCUTS = 1
private const val UNINSTALL = 2

/**
 * LauncherAccessibilityDelegate.getSupportedActions on an app cell: the custom actions TalkBack lists for [item], the cell being its own host.
 * DEEP_SHORTCUTS ("Shortcut Menu", R.string.action_deep_shortcut) when [supportsShortcuts]; UNINSTALL (the drop target's accessibility action,
 * R.string.uninstall_drop_target_label) where [supportsAccessibilityDrop]. [showForIcon] opens the app's menu (performAction's DEEP_SHORTCUTS:
 * PopupContainerWithArrow.showForIcon); Uninstall runs [HomeActions.uninstall] as the menu's row does.
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/accessibility/LauncherAccessibilityDelegate.java#getSupportedActions)
 * not ported: the static getSupportedActions(launcher, host) (the tag and the open popup's delegate: the cell is its own host), isNotInShortcutMenu
 * (no cell is inside the menu here), MOVE, MOVE_TO_WORKSPACE, RESIZE, CLOSE, ADD_TO_WORKSPACE and supportAddToWorkSpace, itemSupportsAccessibleDrag
 * (no workspace to drag to), the other drop targets (Remove: no workspace item), performAction's other branches
 */
@Composable
internal fun getSupportedActions(host: AppEntry, item: AppEntry, actions: HomeActions, showForIcon: () -> Unit): Modifier {
    val supportsDrop = supportsAccessibilityDrop(item, actions)
    val deepShortcut = stringResource(R.string.action_deep_shortcut)
    val uninstallLabel = stringResource(R.string.menu_uninstall)
    val mActions = mapOf(
        DEEP_SHORTCUTS to LauncherAction(deepShortcut) { showForIcon(); true },
        UNINSTALL to LauncherAction(uninstallLabel) { actions.uninstall(host); true }
    )
    val out = mutableListOf<LauncherAction>()
    if (supportsShortcuts(item)) {
        out.add(mActions.getValue(DEEP_SHORTCUTS))
    }
    if (supportsDrop) {
        out.add(mActions.getValue(UNINSTALL))
    }
    return Modifier.semantics { customActions = out }
}

/**
 * The count of Home presses (MainActivity.homeSignal), carried down to the cells. Launcher.onNewIntent calls AbstractFloatingView.closeAllOpenViewsExcept;
 * each long press menu here closes by [CloseOnHome] when it changes
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#L1660-L1664).
 */
val LocalHomeSignal = compositionLocalOf { 0 }

/**
 * The count of screen-off events (MainActivity.screenOffSignal): Launcher.onScreenOnChanged goes back to the NORMAL state, which closes the panels
 * and no floating view: the menus stay open.
 */
val LocalScreenOffSignal = compositionLocalOf { 0 }

// not ported: onTouchEvent (a menu's touches are PillMenu's own)
// not ported: close, handleClose (the menu's close is PillMenuState.close, called by CloseOnHome)
// not ported: addHintCloseAnim (no predictive back: the app turns it off)
// not ported: isOpen, isOfType (the menu's shown flag is its openness; one type of floating view here)
// not ported: canHandleBack, onBackInvoked (Back is the home's BackHandler)
// not ported: onControllerTouchEvent (no touch controller hands events to a menu)
// not ported: announceAccessibilityChanges, getAccessibilityTarget, getAccessibilityInitialFocusView (PillMenu's own semantics)
// not ported: closeOpenContainer (nothing here closes a container by type)
// not ported: closeOpenViews, closeAllOpenViews, closeAllOpenViewsExcept (each menu closes itself on the Home signal: CloseOnHome)
// not ported: getTopOpenViewWithType (one type of floating view here: the menu)
// not ported: canInterceptEventsInSystemGestureRegion (no floating view takes the system gesture region's events)

/**
 * BaseDragLayer, as AbstractFloatingView sees it: the floating views are its children, the menus shown here; each registers where it is made
 * ([Register], CloseOnHome).
 */
class BaseDragLayer {
    private val children = mutableStateListOf<PillMenuState>()

    fun getChildCount(): Int = children.size

    fun getChildAt(i: Int): PillMenuState = children[i]

    /** Adds [menu] to the layer while the caller is composed. */
    @Composable
    fun Register(menu: PillMenuState) {
        DisposableEffect(menu) {
            children.add(menu)
            onDispose { children.remove(menu) }
        }
    }
}

/**
 * Returns a view matching FloatingViewType, and isOpen() may be false (if animating closed)
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/AbstractFloatingView.java#getAnyView).
 */
fun getAnyView(dragLayer: BaseDragLayer?): PillMenuState? = getView(dragLayer, false /* mustBeOpen */)

/**
 * Returns a view matching FloatingViewType and isOpen() == true
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/AbstractFloatingView.java#getOpenView).
 */
fun getOpenView(dragLayer: BaseDragLayer?): PillMenuState? = getView(dragLayer, true /* mustBeOpen */)

/**
 * Returns whether there is at least one view where isOpen() == true
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/AbstractFloatingView.java#hasOpenView).
 */
fun hasOpenView(dragLayer: BaseDragLayer?): Boolean = getOpenView(dragLayer) != null

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/AbstractFloatingView.java#getTopOpenView */
fun getTopOpenView(dragLayer: BaseDragLayer?): PillMenuState? = getOpenView(dragLayer)

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/AbstractFloatingView.java#getView
// isOpen() is the menu's shown flag (it stays true while its exit plays, as the view is open until its close animation ends).
private fun getView(dragLayer: BaseDragLayer?, mustBeOpen: Boolean): PillMenuState? {
    if (dragLayer == null) return null
    // Iterate in reverse order. AbstractFloatingView is added later to the dragLayer,
    // and will be one of the last views.
    for (i in dragLayer.getChildCount() - 1 downTo 0) {
        val child = dragLayer.getChildAt(i)
        if (!mustBeOpen || child.shown) {
            return child
        }
    }
    return null
}

/** The home's [BaseDragLayer], null where there is no home (a preview). */
val LocalDragLayer = compositionLocalOf<BaseDragLayer?> { null }

/**
 * Closes [menu] when Home is pressed: the floating views Launcher.onNewIntent closes (closeAllOpenViewsExcept). The screen turning off leaves it,
 * as Launcher.onScreenOnChanged does. The menu is a floating view of the home's layer while it is composed.
 */
@Composable
internal fun CloseOnHome(menu: PillMenuState) {
    LocalDragLayer.current?.Register(menu)
    val homeSignal = LocalHomeSignal.current
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) menu.close()
    }
}

/**
 * Where a cell is, for the launch animation: the cell's and its icon's bounds in the window, kept as the layout reports them (no recomposition),
 * and the [LaunchSource] ActivityContext.getActivityLaunchOptions reads, made when the cell is tapped
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#L486-L507).
 */
class LaunchSourceTracker(private val v: View) {
    private var bounds = Rect()
    private var icon = Rect()

    // Utilities.getViewBounds (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Utilities.java#L822-L826)
    private fun getViewBounds(v: LayoutCoordinates): Rect {
        val pos = v.positionOnScreen()
        return Rect(pos.x.toInt(), pos.y.toInt(), pos.x.toInt() + v.size.width, pos.y.toInt() + v.size.height)
    }

    /** On the cell: its bounds on the screen, as Utilities.getViewBounds gives a view's. */
    val cell: Modifier = Modifier.onGloballyPositioned { bounds = getViewBounds(it) }

    /** On the cell's icon: the icon's bounds, which the launch grows out of. */
    val iconBounds: Modifier = Modifier.onGloballyPositioned { icon = it.boundsInWindow().toAndroidRect() }

    /** The source of a tap now; null before the cell was laid out. */
    fun getActivityLaunchOptions(): LaunchSource? = if (bounds.isEmpty || icon.isEmpty) null else LaunchSource(v, Rect(bounds), Rect(icon))
}

@Composable
internal fun rememberLaunchSource(): LaunchSourceTracker {
    val view = LocalView.current
    return remember(view) { LaunchSourceTracker(view) }
}

/** What the panels ask of the screen. */
data class HomeActions(
    val launch: (AppEntry) -> Unit = {},
    /** Starts the app from the tapped cell, where the launch animation starts ([LaunchSource], null when the cell is not laid out); [launch] by default. */
    val launchFrom: (AppEntry, LaunchSource?) -> Unit = { entry, _ -> launch(entry) },
    /**
     * Opens App info of the app. The [LaunchSource] is the app's cell (SystemShortcut.AppInfo.onClick's view: sourceBounds and launch options),
     * null when the cell is not laid out.
     */
    val appInfo: (AppEntry, LaunchSource?) -> Unit = { _, _ -> },
    val uninstall: (AppEntry) -> Unit = {},
    /**
     * What the Uninstall entry of an app's menu may be: SecondaryDropTarget.getButtonType, [AppActions.UNINSTALL] or [AppActions.INVALID] (no entry).
     * Off the main thread.
     */
    val getButtonType: suspend (AppEntry) -> Int = { AppActions.UNINSTALL },
    /**
     * SecondaryDropTarget.setupItemInfo's `getButtonType(info, getViewUnderDrag(info))`, which the model asks on the main thread when a drag starts:
     * here in the long press's frame, so the menu's Uninstall row is there when the menu opens (the user's restrictions are cached 5 seconds in
     * [AppActions.getButtonType]).
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/SecondaryDropTarget.java#L134-L138)
     */
    val setupItemInfo: (AppEntry) -> Int = { AppActions.UNINSTALL },
    /**
     * Whether a private space app has the menu's Uninstall row: SystemShortcut.UNINSTALL_APP ([AppActions.UNINSTALL_APP]), asked in the frame.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/SystemShortcut.java#L353-L374)
     */
    val uninstallApp: (AppEntry) -> Boolean = { it.profile == ProfileKind.PRIVATE },
    /** The shortcuts of an app for its long press menu: empty unless this is the default home. Off the main thread. */
    val shortcuts: suspend (AppEntry) -> List<ShortcutInfo> = { emptyList() },
    /**
     * Starts a shortcut from the app's cell: ActivityContext.startActivitySafely's shortcut branch gets the cell's [LaunchSource] (sourceBounds and
     * launch options), null when it is not laid out
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#startActivitySafely).
     */
    val startShortcut: (ShortcutInfo, LaunchSource?) -> Unit = { _, _ -> },
    val removeFromRecents: (AppEntry) -> Unit = {},
    /** Opens Store (the menu item of an app with an update waiting). */
    val openStore: () -> Unit = {},
    /**
     * The menu's "Update in Store": the installer's page of the app through LauncherApps.getAppMarketActivityIntent, Store's root when it has none
     * ([AppActions.updateInStore]).
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/SystemApiWrapper.kt#L99-L121)
     */
    val openAppMarket: (AppEntry) -> Unit = { openStore() },
    val allowUsage: () -> Unit = {},
    /** Opens the Settings screen (the Apps panel's last row, or the menu of a long press on the wallpaper). */
    val openSettings: () -> Unit = {},
    /** Opens the wallpaper picker (the menu of a long press on the wallpaper). */
    val openWallpaper: () -> Unit = {},
    /** Pauses or locks the profile ([quiet] true), or brings it back (false): the Apps panel's Pause, Resume, Lock and Unlock. */
    val setQuiet: (ProfileInfo, Boolean) -> Unit = { _, _ -> },
    /** Opens the private space's settings (the gear of the unlocked private space). */
    val openPrivateSpaceSettings: () -> Unit = {},
    /** Opens the app market in the private space (the Install apps cell). */
    val installToPrivateSpace: (ProfileInfo) -> Unit = {},
    /** A panel opened: read the usage again. */
    val refresh: () -> Unit = {},
    /** The app leaves the apps panel and Recents (Hide, in the long press menu). */
    val hide: (AppEntry) -> Unit = {},
    /** Opens the Activities screen of an app of the main profile (the panel closes). */
    val openActivities: (AppEntry) -> Unit = {},
    /**
     * Opens the Hidden apps page (the Apps panel's empty view when every app is hidden): the page as the args' root, as openActivities does
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/settings/SettingsActivity.java#startPreference
     */
    val openHidden: () -> Unit = {},
    /** Starts a pinned activity of the Apps panel's head. */
    val launchPinned: (PinnedActivity, LaunchSource?) -> Unit = { _, _ -> },
    /** Takes a pinned activity out of the Apps panel. */
    val unpin: (PinnedActivity) -> Unit = {},
    /** Starts the launch activity of a package (the header's missed calls and unread messages). */
    val openPackage: (String) -> Unit = {},
    /** Opens the notification shade (a swipe down on the home screen). */
    val openNotifications: () -> Unit = {}
)

/**
 * AllAppsTransitionController.setProgress and its constructor's mNavScrimFlag (Apache-2.0)
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setProgress
 * and Launcher.java (UI_STATE_BASE_WINDOW from Themes.getActivityThemeRes's supportsDarkText of the WallpaperColorHints)
 * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#L590
 * The icons of the status and navigation bars: the base window state follows the wallpaper ([supportsDarkText]), and while a panel has a
 * scrim ([hasScrim], the panel out) UI_STATE_ALL_APPS gives the bars the panel's theme, mNavScrimFlag (a dark theme, [isMainColorDark], gets
 * FLAG_DARK_NAV, else FLAG_LIGHT_NAV), 0 when it closes. Differences: the base state is put back
 * to the theme on leaving the home screen; nothing without an activity (previews).
 */
@Composable
internal fun HomeSystemBars(allAppsProgress: () -> Float, navBarScrimHeight: Int, isMainColorDark: Boolean) {
    val systemUiController = LocalSystemUiController.current ?: return
    val wallpaperColorHints = LocalWallpaperColorHints.current
    // The navigation bar's flag alone: the status bar is ScrimView's (UI_STATE_SCRIM_VIEW, at 0.9).
    val mNavScrimFlag = mNavScrimFlagOf(isMainColorDark)
    // [allAppsProgress] is the panel's opening (0 closed, 1 open): the scrim view's alpha, and 1 minus the model's AllAppsTransitionController
    // progress (0 open). The two flags change only when a threshold is crossed, so the bars do not recompose the home at each frame of a drag.
    val scrimViewFlags by remember(isMainColorDark) {
        derivedStateOf { allAppsProgress().let { updateSysUiColors(visible = it > 0f, alpha = it, backgroundAlpha = 1f, isScrimDark = isMainColorDark) } }
    }
    val allAppsFlags by remember(navBarScrimHeight, mNavScrimFlag) { derivedStateOf { setProgress(1f - allAppsProgress(), navBarScrimHeight, mNavScrimFlag) } }
    DisposableEffect(wallpaperColorHints, isMainColorDark) {
        systemUiController.updateUiState(SystemUiController.UI_STATE_BASE_WINDOW, supportsDarkText(wallpaperColorHints))
        onDispose { systemUiController.updateUiState(SystemUiController.UI_STATE_BASE_WINDOW, !isMainColorDark) }
    }
    DisposableEffect(scrimViewFlags) {
        systemUiController.updateUiState(SystemUiController.UI_STATE_SCRIM_VIEW, scrimViewFlags)
        onDispose { systemUiController.updateUiState(SystemUiController.UI_STATE_SCRIM_VIEW, 0) }
    }
    DisposableEffect(allAppsFlags) {
        systemUiController.updateUiState(SystemUiController.UI_STATE_ALL_APPS, allAppsFlags)
        onDispose { systemUiController.updateUiState(SystemUiController.UI_STATE_ALL_APPS, 0) }
    }
}

/**
 * The constructor's mNavScrimFlag: `isMainColorDark ? FLAG_DARK_NAV : FLAG_LIGHT_NAV`, the navigation bar's flag alone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AllAppsTransitionController.java#L197-L198
 */
internal fun mNavScrimFlagOf(isMainColorDark: Boolean): Int =
    if (isMainColorDark) SystemUiController.FLAG_DARK_NAV else SystemUiController.FLAG_LIGHT_NAV

private const val STATUS_BAR_COLOR_FORCE_UPDATE_THRESHOLD = 0.9f
private const val NAV_BAR_COLOR_FORCE_UPDATE_THRESHOLD = 0.1f

/**
 * ScrimView.updateSysUiColors: "use a light system UI (dark icons) if all apps is behind at least half of the status bar": the flags of
 * UI_STATE_SCRIM_VIEW, the scrim [visible] with an [alpha] and a [backgroundAlpha] over the threshold, the icons dark on a light scrim
 * ([isScrimDark] false), else 0. [alpha] is here the panel's opening, [backgroundAlpha] the panel's ground, whole.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/ScrimView.java#updateSysUiColors
 */
internal fun updateSysUiColors(visible: Boolean, alpha: Float, backgroundAlpha: Float, isScrimDark: Boolean): Int {
    // Use a light system UI (dark icons) if all apps is behind at least half of the status bar.
    val threshold = STATUS_BAR_COLOR_FORCE_UPDATE_THRESHOLD
    val forceChange = visible && alpha > threshold && backgroundAlpha > threshold
    return if (forceChange) {
        if (!isScrimDark) SystemUiController.FLAG_LIGHT_NAV or SystemUiController.FLAG_LIGHT_STATUS
        else SystemUiController.FLAG_DARK_NAV or SystemUiController.FLAG_DARK_STATUS
    } else {
        0
    }
}

/**
 * AllAppsTransitionController.setProgress's last lines: the navigation bar's UI_STATE_ALL_APPS flags, [mNavScrimFlag] while all apps is nearly
 * all in ([progress] under the threshold, the model's 0 being open) and the scrim under the bar has a height ([navBarScrimHeight], the navigation
 * bar's inset), else 0.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AllAppsTransitionController.java#setProgress
 */
internal fun setProgress(progress: Float, navBarScrimHeight: Int, mNavScrimFlag: Int): Int {
    val hasScrim = progress < NAV_BAR_COLOR_FORCE_UPDATE_THRESHOLD && navBarScrimHeight > 0
    return if (hasScrim) mNavScrimFlag else 0
}

// A pinned activity with the app it belongs to, whose icon its cell shows: ActivityManager's shortcut is the activity's own
// icon and label (https://github.com/sdex/ActivityManager/blob/main/app/src/main/java/com/sdex/activityrunner/shortcut/ShortcutManager.kt).
class PinnedRow(val pin: PinnedActivity, val app: AppEntry)

/**
 * The keys of the cells the open panel lists now (the Apps panel's pinned, apps and profiles' apps; Recents' shown icons), null where there is no list.
 * A menu whose app's key is not in it is dismissed, as PopupContainerWithArrow.dismissInvalidPopup does for an icon no longer attached
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/PopupContainerWithArrow.java#L607-L616).
 */
val LocalListedKeys = compositionLocalOf<Set<String>?> { null }

// BubbleTextView.BOLD_TEXT_ADJUSTMENT: FONT_WEIGHT_BOLD - FONT_WEIGHT_NORMAL
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/BubbleTextView.java#L139).
private const val BOLD_TEXT_ADJUSTMENT = 700 - 400

/**
 * Sets text with a start icon for App Archiving: the name of an archived app, applyLabel's `setTextWithArchivingIcon(label)` of an inactive archive. Uses a
 * bolded drawable if the system's bold text is on. The app's icon itself stays as it is: applyProgressLevel returns null for an inactive archive, so it is
 * neither dimmed nor covered by a progress ring.
 * not ported: Flags.useNewIconForArchivedApps (a build flag of the model, on here)
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/BubbleTextView.java#L1051-L1066)
 */
@Composable
internal fun setTextWithArchivingIcon(text: String, getCurrentTextColor: Color): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    var drawableId = R.drawable.cloud_download_24px
    if (LocalConfiguration.current.fontWeightAdjustment >= BOLD_TEXT_ADJUSTMENT) {
        // If System bold text setting is on, then use a bolded icon
        drawableId = R.drawable.cloud_download_semibold_24px
    }
    return setTextWithStartIcon(text, drawableId, getCurrentTextColor)
}

/**
 * Uses a SpannableString to set text with a Drawable at the start of the TextView: "  " + text, an ImageSpan (ALIGN_CENTER) over the first space, here an
 * inline content of 1 em, the text's size (drawable.setBounds(0, 0, getTextSize(), getTextSize())), tinted as the text (drawable.setTint).
 * not ported: the `drawable == null` branch (the resource is ours, always there)
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/BubbleTextView.java#L1068-L1085)
 */
@Composable
internal fun setTextWithStartIcon(text: String, drawableId: Int, getCurrentTextColor: Color): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    val drawable = painterResource(drawableId)
    val imageSpan = InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
        Icon(drawable, contentDescription = null, tint = getCurrentTextColor, modifier = Modifier.fillMaxSize())
    }
    // First space will be replaced with Drawable, second space is for space before text.
    val spannable = buildAnnotatedString {
        appendInlineContent("imageSpan", " ")
        append(" $text")
    }
    return spannable to mapOf("imageSpan" to imageSpan)
}
