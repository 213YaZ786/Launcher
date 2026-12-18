package com.yaz.launcher.feature.settings

// Settings as Frontr's (our own app, the validated model of every screen, requests.md point 3):
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
// "Settings" small, centred and pinned on the top line (no large title, no back arrow: the system's Back and Home leave), the sections
// fading under it 16 dp below; Appearance opens with Frontr's switches (appearanceTiles: Pure black, Glass effects), then Theme and Text size,
// then Launcher's own tiles; About is Guide, Update by itself, Updates, the version and the source code; a value on a scale opens Frontr's
// RefreshDialog frame (the line, the slider, Done).
// Before Frontr, ported from Store's SettingsScreen.kt (our own app, Store at
// app/src/main/java/com/yaz/store/feature/settings/SettingsScreen.kt: SettingsContent, the sections folded on a phone and as list and detail on a wide
// window, ChoiceDialog for the theme), itself Contacts' and SMS's (YAZ/SMS, feature/settings/SettingsScreen.kt).
// The tiles are Modules' SettingsTiles (ui/component), Android Quick Settings' tile, AOSP SystemUI
// QSTileViewImpl (https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SystemUI/src/com/android/systemui/qs/tileimpl/QSTileViewImpl.kt).
// The kit has no slider tile, as SMS's and Store's screens have none: a value that runs on a scale is an action tile showing its value, opening a
// dialog with the glass slider, as Keyboard's SliderDialog does (YAZ/Keyboard, settings/dialogs/SliderDialog.kt: the slider and the value under it).
// The icon shape is the same: a tile opening the five samples (the Pixel Launcher's Wallpaper & style picks the shape the same way).
// The Layout section is Kvaesitso's gesture settings, the idea only (GPL-3.0, one row per swipe, each picks its action from a list:
// https://github.com/MM2-0/Kvaesitso/blob/main/app/ui/src/main/java/de/mm20/launcher2/ui/settings/gestures/GestureSettingsScreen.kt): a tile
// per swipe showing its panel, opening the suite's ChoiceDialog.
// Compared: Pixel Launcher, iOS, Kvaesitso (Settings > Gestures), Niagara; winner for the layout: Kvaesitso's one row per swipe.
// Launcher's own settings are read and written through SettingsStore, with Koin's koinInject as Store's screen does; a slider changes the setting as
// it moves, so the panels and the tabs show it at once.
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.launcher.BuildConfig
import com.yaz.launcher.R
import com.yaz.launcher.core.update.StoreLink
import com.yaz.launcher.core.update.UpdateMode
import com.yaz.launcher.core.update.Updates
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.settings.DateMode
import com.yaz.launcher.data.settings.IconShape
import com.yaz.launcher.data.settings.PanelKind
import com.yaz.launcher.data.settings.SwipeDown
import com.yaz.launcher.data.settings.Settings
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.Swipe
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.feature.home.RotationHelper
import com.yaz.launcher.feature.setup.rememberRestrictedTap
import com.yaz.launcher.feature.setup.rememberSetupTiles
import com.yaz.launcher.navigation.LocalReadableInset
import com.yaz.launcher.navigation.WidthClass
import com.yaz.launcher.ui.component.ChoiceDialog
import com.yaz.launcher.ui.component.SIGN_CONTRAST
import com.yaz.launcher.ui.component.readableOver
import com.yaz.launcher.ui.component.FloatingFrame
import com.yaz.launcher.ui.component.FloatingTop
import com.yaz.launcher.ui.component.GlassSlider
import com.yaz.launcher.ui.component.QuietButton
import com.yaz.launcher.ui.component.SettingsActionTile
import com.yaz.launcher.ui.component.SettingsFoldedSections
import com.yaz.launcher.ui.component.SettingsHeaderSpacer
import com.yaz.launcher.ui.component.SettingsListDetail
import com.yaz.launcher.ui.component.SettingsSection
import com.yaz.launcher.ui.component.SettingsSectionTitle
import com.yaz.launcher.ui.component.SettingsSwitchTile
import com.yaz.launcher.ui.component.SettingsTile
import com.yaz.launcher.ui.component.SettingsTileGrid
import com.yaz.launcher.ui.component.ZoneAlertDialog
import com.yaz.launcher.ui.component.ZoneSurface
import com.yaz.launcher.ui.component.leftText
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.glassGround
import com.yaz.launcher.ui.icon.AppIcons
import com.yaz.launcher.ui.icon.PanelIcons
import com.yaz.launcher.ui.icon.toComposeShape
import com.yaz.launcher.ui.theme.TEXT_SCALES
import com.yaz.launcher.ui.theme.textScaleLabel
import kotlin.math.roundToInt
import org.koin.compose.koinInject

private enum class OpenDialog { NONE, THEME, TEXT_SIZE, SHAPE, OPACITY, EDGE_TABS, SWIPE_LEFT, SWIPE_RIGHT, SWIPE_UP, SWIPE_DOWN, DATE, UPDATES }

/** The groups of settings: folded one under another on a phone, a list and the open one's page on a wide window. */
private const val APPEARANCE = "appearance"
private const val LAYOUT = "layout"
private const val ABOUT = "about"

/** Where About's Source code tile leads. */
private const val SOURCE = "https://github.com/213YaZ786/Launcher"

// Appearance's switches, as Frontr's appearanceTiles, a function of its own there because SettingsScreen is at the limit of what Robolectric's
// instrumentation can rewrite (SettingsContent here is as long). Pure black is left out of the grid while Light is chosen (enabled false: the
// kit's isVisible), then Glass effects. The words are Launcher's string resources, so the list is read in composition.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#appearanceTiles
// not ported: the "counts", "compact" and "square" tiles (Frontr's posts and avatars: Launcher draws neither); viewModel (Launcher's
// settings go through SettingsStore, so the two switches come as callbacks)
@Composable
private fun appearanceTiles(settings: Settings, onPureBlack: (Boolean) -> Unit, onGlass: (Boolean) -> Unit): List<SettingsSwitchTile> {
    val black = stringResource(R.string.settings_pure_black)
    val glass = stringResource(R.string.settings_glass)
    return listOf(
        SettingsSwitchTile(
            id = "black", name = black, title = black, icon = SettingsIcons.DarkMode,
            summary = stringResource(R.string.settings_pure_black_summary),
            checked = settings.pureBlack, enabled = settings.themeMode != ThemeMode.LIGHT,
            onChange = onPureBlack
        ),
        // The suite's Glass effects switch, with the same name and icon as in the sister apps: AppSurface passes settings.glass to
        // rememberGlassLook, and off gives every pane and control the stock Material 3 look.
        SettingsSwitchTile(
            id = "glass", name = glass, title = glass, icon = AppIcons.AutoAwesome,
            summary = stringResource(R.string.settings_glass_summary),
            checked = settings.glass, onChange = onGlass
        )
    )
}

/** The model's three states of the Notification dots setting: the summaries "On" and "Off", and the missing access. */
enum class DotsSummary { ON, OFF, ACCESS_NEEDED }

/** Hidden field Settings.Secure.ENABLED_NOTIFICATION_LISTENERS (the model's NOTIFICATION_ENABLED_LISTENERS). */
private const val NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners"
private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"
private const val EXTRA_FRAGMENT_HIGHLIGHT_KEY = ":settings:fragment_args_key"

// The model's NotificationDotsPreference: onSettingsChanged (which sets the summary): on or off from Android's notification_badging; while it is on,
// the listener must be in the enabled listeners (its flattened name, long or short), else the summary is title_missing_notification_access and the
// tap leads to the listener's page (setFragment(NotificationAccessConfirmation)).
// updateUI: the state read from the system again, at each resume here (the model's observers of notification_badging and of the listeners' list
// are its onAttached's register and registerContentObserver: the home reads at each ON_START, nothing listens in the background), as the guide
// counts its resumes (LifecycleResumeEffect). onClick: onAttached's setIntent, "android.settings.NOTIFICATION_SETTINGS" with the highlight of
// "notification_badging" in the page's arguments (followed whenever the preference has no fragment: on and off); with access missing,
// NotificationAccessConfirmation.onClick's intent, the listener's settings, here Android's page of this listener (API 30), else the list.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/settings/NotificationDotsPreference.java#onSettingsChanged
// not ported: onAttached and onDetached (the registering of SettingsCache's and the content observer: the resumes read it again, see updateUI)
// not ported: setWidgetFrameVisible and onBindViewHolder (the preference row's warning icon: the tile says it in words)
// not ported: onCreateDialog (NotificationAccessConfirmation's explaining pane, ui-rules 1: the tap goes straight to the listener's page)
fun onSettingsChanged(context: Context): DotsSummary {
    val enabled = NotificationDots.badgingOn(context)
    if (!enabled) return DotsSummary.OFF
    // Check if the listener is enabled or not.
    val enabledListeners = AndroidSettings.Secure.getString(context.contentResolver, NOTIFICATION_ENABLED_LISTENERS)
    val myListener = NotificationDots.component(context)
    val serviceEnabled = enabledListeners != null &&
        (enabledListeners.contains(myListener.flattenToString()) || enabledListeners.contains(myListener.flattenToShortString()))
    return if (serviceEnabled) DotsSummary.ON else DotsSummary.ACCESS_NEEDED
}

@Composable
fun updateUI(): DotsSummary {
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    return remember(checks) { onSettingsChanged(context) }
}

/** The words of a state, the model's strings (notification_dots_desc_on, notification_dots_desc_off, title_missing_notification_access). */
@Composable
fun summaryLabel(summary: DotsSummary): String = stringResource(
    when (summary) {
        DotsSummary.ON -> R.string.notification_dots_desc_on
        DotsSummary.OFF -> R.string.notification_dots_desc_off
        DotsSummary.ACCESS_NEEDED -> R.string.title_missing_notification_access
    }
)

/** The tap of the tile and of the guide's: the page [summary] leads to, see the comment above. */
fun onClick(context: Context, summary: DotsSummary) {
    val intent: Intent
    if (summary != DotsSummary.ACCESS_NEEDED) {
        // Update intent
        val extras = Bundle()
        extras.putString(EXTRA_FRAGMENT_HIGHLIGHT_KEY, "notification_badging")
        intent = Intent("android.settings.NOTIFICATION_SETTINGS").putExtra(EXTRA_SHOW_FRAGMENT_ARGS, extras)
    } else {
        val cn = NotificationDots.component(context)
        intent = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn.flattenToString())
    }
    runCatching { context.startActivity(intent) }.onFailure {
        if (summary == DotsSummary.ACCESS_NEEDED) {
            runCatching { context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
    }
}

// Frontr's SettingsScreen: the settings read and each change written (here through SettingsStore, with Koin's koinInject as before), the
// guide's tile saying how many steps are left (setup.leftText()), and Hidden apps' tile counting them as Frontr's Muted words tile counts its
// words (the model's hidden list).
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
// not ported: askForDownloadNotifications, onNotifyChange (Frontr's notifications of new posts and of saving: Launcher posts none)
// not ported: Frontr's storage, offline media, Reddit links, muted words, exporter and importer (Reddit's reader alone has them)
@Composable
fun SettingsScreen(onGuide: () -> Unit, onHidden: () -> Unit) {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val model: LauncherModel = koinInject()
    val state by model.state.collectAsState()
    val setup = rememberSetupTiles()
    SettingsContent(
        settings = settings,
        guideValue = setup.leftText(),
        hiddenCount = state.hidden.size,
        onTheme = { mode -> store.update { it.copy(themeMode = mode) } },
        onPureBlack = { on -> store.update { it.copy(pureBlack = on) } },
        onTextScale = { scale -> store.update { it.copy(textScale = scale) } },
        onIconShape = { shape -> store.update { it.copy(iconShape = shape) } },
        onThemedIcons = { on -> store.update { it.copy(themedIcons = on) } },
        onGlass = { on -> store.update { it.copy(glass = on) } },
        onPanelOpacity = { percent -> store.update { it.copy(panelOpacity = percent.coerceIn(0, 100)) } },
        onEdgeTabs = { percent -> store.update { it.copy(edgeTabs = percent.coerceIn(0, 100)) } },
        onPanel = { swipe, kind -> store.update { it.withPanel(swipe, kind) } },
        onSwipeDown = { action -> store.update { it.copy(swipeDown = action) } },
        onHideStatusBar = { on -> store.update { it.copy(hideStatusBar = on) } },
        onDateMode = { mode -> store.update { it.copy(dateMode = mode) } },
        onRotation = { on -> store.update { it.copy(allowRotation = on) } },
        onUpdates = { mode -> store.update { it.copy(updates = mode) } },
        onAppNames = { on -> store.update { it.copy(drawerShowLabels = on) } },
        onLeftHanded = { on -> store.update { it.copy(leftHanded = on) } },
        onHidden = onHidden,
        onGuide = onGuide
    )
}

/**
 * Drawn from the settings given, so a test draws it with fixed data; only Store's presence is read from the system. The title pinned, every
 * setting a tile with its value, a tap or a long press opens or toggles (the kit's tiles open no pane of text), the sections side by side on a
 * wide window and folded on a phone. [hiddenCount] is the number of hidden apps, Hidden apps' value.
 */
@Composable
fun SettingsContent(
    settings: Settings,
    onTheme: (ThemeMode) -> Unit = {},
    onPureBlack: (Boolean) -> Unit = {},
    onTextScale: (Float) -> Unit = {},
    onIconShape: (IconShape) -> Unit = {},
    onThemedIcons: (Boolean) -> Unit = {},
    onGlass: (Boolean) -> Unit = {},
    onPanelOpacity: (Int) -> Unit = {},
    onEdgeTabs: (Int) -> Unit = {},
    onPanel: (Swipe, PanelKind) -> Unit = { _, _ -> },
    onSwipeDown: (SwipeDown) -> Unit = {},
    onHideStatusBar: (Boolean) -> Unit = {},
    onDateMode: (DateMode) -> Unit = {},
    onUpdates: (UpdateMode) -> Unit = {},
    onHidden: () -> Unit = {},
    onGuide: () -> Unit = {},
    guideValue: String = "",
    hiddenCount: Int = 0,
    onRotation: (Boolean) -> Unit = {},
    onAppNames: (Boolean) -> Unit = {},
    onLeftHanded: (Boolean) -> Unit = {},
    /** The Notification dots tile's state, read from the system at each resume; a test gives its own. */
    dots: DotsSummary = updateUI(),
    /** RotationHelper.getAllowRotationDefaultValue: the Rotation tile is shown only where it is off (under 600 dp), a tablet always turns. */
    rotationDefault: Boolean = RotationHelper.getAllowRotationDefaultValue(LocalContext.current)
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    // "Update by itself", the logic of the kit's UpdateSourceRow in a tile, as Frontr's "self" tile carries it: Store can be installed while
    // the app is away, so both are read again when the app comes back (ProcessLifecycleOwner's ON_START).
    // https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/ui/component/UpdateSourceRow.kt#UpdateSourceRow
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L260-L273
    // not ported: UpdateSourceRow (the kit's ListItem row and its GlassSwitch: a tile of the grid here); haptics.toggle (the kit's tile gives it)
    var present by remember { mutableStateOf(StoreLink.present(context)) }
    var own by remember { mutableStateOf(StoreLink.selfUpdates(context)) }
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                present = StoreLink.present(context)
                own = StoreLink.selfUpdates(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Without Store the app always updates itself: the switch says so and is locked. The kit leaves a switch tile whose enabled is false out
    // of the grid, so the lock is the tile on, "Store is not installed" its line, a tap changing nothing.
    val change = { on: Boolean ->
        if (present) {
            StoreLink.setSelfUpdates(context, on)
            own = on
        }
    }
    var dialog by rememberSaveable { mutableStateOf(OpenDialog.NONE) }
    var sectionId by rememberSaveable { mutableStateOf(APPEARANCE) }
    // On a phone every section starts folded; the one open stays open across a turn of the screen.
    var openId by rememberSaveable { mutableStateOf("") }
    // The page's scroll, held here so a drag on the header drives it (FloatingFrame's `scroll`): the folded list on a phone, the chosen
    // section's page on a wide window (it starts at the top again for each section).
    // Restricted settings (point 41): the guide's shared two-step tap for the listener's page.
    val dotsTap = rememberRestrictedTap(dots == DotsSummary.ACCESS_NEEDED, { onSettingsChanged(context) == DotsSummary.ACCESS_NEEDED }) {
        onClick(context, dots)
    }
    val compactScroll = rememberScrollState()
    val detailScroll = rememberSaveable(sectionId, saver = ScrollState.Saver) { ScrollState(0) }

    val settingsTitle = stringResource(R.string.settings)
    val theme = stringResource(R.string.settings_theme)
    val themeName = themeLabel(settings.themeMode)
    val shape = stringResource(R.string.settings_icon_shape)
    val shapeName = iconShapeLabel(settings.iconShape)
    val themed = stringResource(R.string.settings_themed_icons)
    val dotsName = stringResource(R.string.notification_dots_title)
    val appNames = stringResource(R.string.drawer_show_labels)
    val leftHanded = stringResource(R.string.settings_left_handed)
    // Text size's step; a stored value not in TEXT_SCALES (Frontr's 0.9 of before) reads as 1, as AppSurface reads it.
    val textSize = stringResource(R.string.settings_text_size)
    val textScale = settings.textScale.takeIf { it in TEXT_SCALES } ?: 1f
    val textScaleName = textScaleLabel(textScale)
    val opacity = stringResource(R.string.settings_panel_opacity)
    val opacityValue = stringResource(R.string.settings_panel_opacity_value, settings.panelOpacity)
    val tabs = stringResource(R.string.settings_edge_tabs)
    val tabsValue = stringResource(R.string.settings_panel_opacity_value, settings.edgeTabs)
    val swipeLeft = stringResource(R.string.settings_swipe_left)
    val swipeRight = stringResource(R.string.settings_swipe_right)
    val swipeUp = stringResource(R.string.settings_swipe_up)
    val swipeDown = stringResource(R.string.settings_swipe_down)
    val hideBar = stringResource(R.string.settings_hide_status_bar)
    val date = stringResource(R.string.settings_date)
    val rotation = stringResource(R.string.settings_rotation)
    val hidden = stringResource(R.string.settings_hidden)
    // Frontr's mutedCount: "None", else the count in words.
    val hiddenValue = if (hiddenCount == 0) stringResource(R.string.settings_hidden_none)
    else pluralStringResource(R.plurals.settings_hidden_count, hiddenCount, hiddenCount)
    val guide = stringResource(R.string.settings_guide)
    val self = stringResource(R.string.settings_self)
    val updates = stringResource(R.string.settings_updates)
    val updatesName = updatesLabel(settings.updates)
    val version = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
    val source = stringResource(R.string.settings_source)
    val sourceValue = stringResource(R.string.settings_source_value)

    val sections = listOf(
        SettingsSection(APPEARANCE, stringResource(R.string.settings_appearance), SettingsIcons.Palette),
        SettingsSection(LAYOUT, stringResource(R.string.settings_layout), AppIcons.Apps),
        SettingsSection(ABOUT, stringResource(R.string.settings_about), AppIcons.Info)
    )
    val titled = sections.first { it.id == sectionId }
    val openSection = sections.firstOrNull { it.id == openId }

    val tiles: Map<String, List<SettingsTile>> = mapOf(
        // Frontr's Appearance: its switches (appearanceTiles), then Theme and Text size, each opening the kit's ChoiceDialog; then Launcher's
        // own tiles. https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L447-L459
        APPEARANCE to appearanceTiles(settings, onPureBlack, onGlass) + listOf(
            SettingsActionTile(
                id = "theme", name = theme, title = theme, icon = SettingsIcons.Brightness,
                value = themeName, summary = stringResource(R.string.settings_theme_summary),
                onClick = { dialog = OpenDialog.THEME }
            ),
            SettingsActionTile(
                id = "textSize", name = textSize, title = textSize, icon = SettingsIcons.FormatSize,
                value = textScaleName,
                summary = stringResource(R.string.settings_text_size_summary, textScaleName),
                onClick = { dialog = OpenDialog.TEXT_SIZE }
            ),
            SettingsActionTile(
                id = "shape", name = shape, title = shape, icon = AppIcons.Apps,
                value = shapeName, summary = stringResource(R.string.settings_icon_shape_summary),
                onClick = { dialog = OpenDialog.SHAPE }
            ),
            SettingsSwitchTile(
                id = "themed", name = themed, title = themed, icon = SettingsIcons.Palette,
                summary = stringResource(R.string.settings_themed_icons_summary),
                checked = settings.themedIcons, onChange = onThemedIcons
            ),
            // The model's Notification dots preference (pref_icon_badging), its three summaries as the tile's value; a tap opens Android's page.
            SettingsActionTile(
                id = "dots", name = dotsName, title = dotsName, icon = AppIcons.Notifications,
                value = if (dotsTap.notice) stringResource(R.string.restricted_settings_app_info) else summaryLabel(dots),
                summary = stringResource(R.string.settings_dots_summary),
                onClick = dotsTap.onTap
            ),
            // The model's pref_drawer_show_labels (default on).
            SettingsSwitchTile(
                id = "app_names", name = appNames, title = appNames, icon = SettingsIcons.Label,
                summary = stringResource(R.string.drawer_show_labels_summary),
                checked = settings.drawerShowLabels, onChange = onAppNames
            ),
            SettingsActionTile(
                id = "opacity", name = opacity, title = opacity, icon = SettingsIcons.Opacity,
                value = opacityValue, summary = stringResource(R.string.settings_panel_opacity_summary),
                onClick = { dialog = OpenDialog.OPACITY }
            ),
            SettingsActionTile(
                id = "tabs", name = tabs, title = tabs, icon = SettingsIcons.SideNavigation,
                value = tabsValue, summary = stringResource(R.string.settings_edge_tabs_summary),
                onClick = { dialog = OpenDialog.EDGE_TABS }
            ),
            // The status bar is replaced by the panels' header on the home screen.
            SettingsSwitchTile(
                id = "hide_status_bar", name = hideBar, title = hideBar, icon = SettingsIcons.Fullscreen,
                summary = stringResource(R.string.settings_hide_status_bar_summary),
                checked = settings.hideStatusBar, onChange = onHideStatusBar
            ),
            SettingsActionTile(
                id = "date", name = date, title = date, icon = SettingsIcons.CalendarMonth,
                value = dateLabel(settings.dateMode), summary = stringResource(R.string.settings_date_summary),
                onClick = { dialog = OpenDialog.DATE }
            )
        ),
        // One tile per swipe with its panel, as Kvaesitso's gesture rows show their action; the pick goes through Settings.withPanel.
        LAYOUT to listOf(
            SettingsActionTile(
                id = "swipe_left", name = swipeLeft, title = swipeLeft, icon = SettingsIcons.SwipeLeft,
                value = panelLabel(settings.panelOf(Swipe.LEFT)), summary = stringResource(R.string.settings_swipe_left_summary),
                onClick = { dialog = OpenDialog.SWIPE_LEFT }
            ),
            SettingsActionTile(
                id = "swipe_right", name = swipeRight, title = swipeRight, icon = SettingsIcons.SwipeRight,
                value = panelLabel(settings.panelOf(Swipe.RIGHT)), summary = stringResource(R.string.settings_swipe_right_summary),
                onClick = { dialog = OpenDialog.SWIPE_RIGHT }
            ),
            SettingsActionTile(
                id = "swipe_up", name = swipeUp, title = swipeUp, icon = SettingsIcons.SwipeUp,
                value = panelLabel(settings.panelOf(Swipe.UP)), summary = stringResource(R.string.settings_swipe_up_summary),
                onClick = { dialog = OpenDialog.SWIPE_UP }
            ),
            SettingsActionTile(
                id = "swipe_down", name = swipeDown, title = swipeDown, icon = SettingsIcons.SwipeDown,
                value = swipeDownLabel(settings.swipeDown), summary = stringResource(R.string.settings_swipe_down_summary),
                onClick = { dialog = OpenDialog.SWIPE_DOWN }
            ),
            // The model's pref_allowRotation switch
            // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_allowRotation), shown only where its default is off: a tablet turns whatever it says.
        ) + (if (rotationDefault) emptyList() else listOf(
            SettingsSwitchTile(
                id = "rotation", name = rotation, title = rotation, icon = SettingsIcons.ScreenRotation,
                summary = stringResource(R.string.settings_rotation_summary),
                checked = settings.allowRotation ?: rotationDefault, onChange = onRotation
            )
        )) + listOf(
            // Dialer's Left-handed switch (the suite's, in every app): the panel header's gear on the left thumb's side.
            SettingsSwitchTile(
                id = "lefthanded", name = leftHanded, title = leftHanded, icon = SettingsIcons.SwipeLeft,
                summary = stringResource(R.string.settings_left_handed_summary),
                checked = settings.leftHanded, onChange = onLeftHanded
            ),
            // The Hidden apps screen (Trebuchet's trust apps list), opened from this section.
            SettingsActionTile(
                id = "hidden", name = hidden, title = hidden, icon = PanelIcons.VisibilityOff,
                value = hiddenValue, summary = stringResource(R.string.settings_hidden_summary),
                onClick = onHidden
            )
        ),
        // Frontr's About: Guide first, then the "self" switch, Updates, the version (no tile: its name and one line on the page, the kit's
        // SettingsTileText) and Source code.
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L426-L443
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L554-L581
        // not ported: the "thanks" tile (Frontr thanks Reddit's communities, whose posts it reads; Launcher reads no one's)
        ABOUT to listOf(
            // The welcome pages shown again, as Store's About offers (YAZ/Store, feature/settings/SettingsScreen.kt, "guide").
            SettingsActionTile(
                id = "guide", name = guide, title = guide, icon = AppIcons.Play,
                value = guideValue.ifEmpty { stringResource(R.string.settings_guide_value) }, summary = stringResource(R.string.settings_guide_summary),
                onClick = onGuide
            ),
            SettingsSwitchTile(
                id = "self", name = self, title = self, icon = AppIcons.ArrowCircleUp,
                summary = when {
                    !present -> stringResource(R.string.settings_self_absent)
                    !own -> stringResource(R.string.settings_self_store)
                    else -> stringResource(R.string.settings_self_summary)
                },
                checked = !present || own,
                stateText = if (!present) stringResource(R.string.settings_self_absent) else null,
                onChange = change
            ),
            // The Updates tile of SMS's About, as is (YAZ/SMS, app/src/main/java/com/yaz/sms/feature/settings/SettingsScreen.kt, "updates").
            SettingsActionTile(
                id = "updates", name = updates, title = updates, icon = AppIcons.Update,
                value = updatesName, summary = updatesName,
                onClick = { dialog = OpenDialog.UPDATES }
            ),
            SettingsActionTile(
                id = "version", name = stringResource(R.string.app_name), title = version, icon = AppIcons.Info,
                value = BuildConfig.VERSION_NAME, summary = stringResource(R.string.settings_version_summary)
            ),
            // The repository in the phone's browser: Compose's LocalUriHandler, Android's ACTION_VIEW (AndroidUriHandler); without a browser
            // the tap does nothing.
            SettingsActionTile(
                id = "source", name = source, title = source, icon = PanelIcons.Code,
                value = sourceValue, summary = sourceValue,
                onClick = { runCatching { uriHandler.openUri(SOURCE) } }
            )
        )
    )

    // One section's page: its name, then its tiles.
    val page: @Composable ColumnScope.(SettingsSection) -> Unit = { which ->
        SettingsSectionTitle(which.title)
        val list = tiles[which.id].orEmpty()
        if (list.isNotEmpty()) SettingsTileGrid(list)
    }

    // The window decides: a list and a page side by side from Medium up, as a phone held upright keeps folded sections. The panes take the
    // whole width, so the readable inset is dropped.
    // The home is the wallpaper, so the screen brings its own ground (the glass kit's glassGround, as the guide does).
    BoxWithConstraints(Modifier.fillMaxSize().glassGround(LocalGlass.current, MaterialTheme.colorScheme.background)) {
        val wide = WidthClass.of(maxWidth) != WidthClass.COMPACT
        CompositionLocalProvider(LocalReadableInset provides if (wide) 0.dp else LocalReadableInset.current) {
            // Frontr's point 50: the title never moves (no scroll behaviour), the sections fade under it (softEdge); "Settings" small and
            // centred on the top line, no large title, no back arrow: the sections start 16 dp under it.
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L599-L639
            // not ported: dockRoom, SideDockClearance and LocalDockPadding (Frontr's floating dock; Launcher has none, the last section
            // clears the navigation bar instead)
            FloatingFrame(
                bottom = 0.dp,
                scroll = if (wide) detailScroll else compactScroll,
                softEdge = true,
                top = { FloatingTop(settingsTitle) }
            ) { padding ->
                if (wide) {
                    SettingsListDetail(
                        // SettingsListDetail adds its own 24 dp: 8 dp less in the header gives the 16.
                        padding = PaddingValues(top = (padding.calculateTopPadding() - 8.dp).coerceAtLeast(0.dp)),
                        sections = sections,
                        section = titled,
                        onSection = { sectionId = it.id },
                        detailScroll = detailScroll,
                        detail = { page(titled) }
                    )
                } else {
                    // Scrolls at full width, rows pushed in by the readable inset, so the margins of a tablet scroll like the rest.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(compactScroll)
                            .padding(horizontal = LocalReadableInset.current)
                    ) {
                        SettingsHeaderSpacer(padding)
                        Spacer(Modifier.height(16.dp))
                        SettingsFoldedSections(
                            sections, open = openSection,
                            onOpen = { openId = it?.id.orEmpty() }
                        ) { which ->
                            val list = tiles[which.id].orEmpty()
                            if (list.isNotEmpty()) SettingsTileGrid(list)
                        }
                        Spacer(Modifier.height(24.dp))
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                }
            }
        }
    }

    val close = { dialog = OpenDialog.NONE }
    when (dialog) {
        OpenDialog.THEME -> ChoiceDialog(
            title = theme,
            options = ThemeMode.entries.map { it to themeLabel(it) },
            selected = settings.themeMode,
            onPick = onTheme,
            onDismiss = close
        )
        // Frontr's TEXT_SIZE dialog, the kit's ChoiceDialog over TEXT_SCALES (Display.kt).
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L674-L680
        OpenDialog.TEXT_SIZE -> ChoiceDialog(
            title = textSize,
            options = TEXT_SCALES.map { it to textScaleLabel(it) },
            selected = textScale,
            onPick = onTextScale,
            onDismiss = close
        )
        OpenDialog.SHAPE -> ShapeDialog(shape, settings.iconShape, onIconShape, close)
        OpenDialog.OPACITY -> PercentDialog(opacity, settings.panelOpacity, onPanelOpacity, close)
        OpenDialog.EDGE_TABS -> PercentDialog(tabs, settings.edgeTabs, onEdgeTabs, close)
        OpenDialog.SWIPE_LEFT -> PanelDialog(swipeLeft, settings.getOptions(Swipe.LEFT), settings.panelOf(Swipe.LEFT), { onPanel(Swipe.LEFT, it) }, close)
        OpenDialog.SWIPE_RIGHT -> PanelDialog(swipeRight, settings.getOptions(Swipe.RIGHT), settings.panelOf(Swipe.RIGHT), { onPanel(Swipe.RIGHT, it) }, close)
        OpenDialog.SWIPE_UP -> PanelDialog(swipeUp, settings.getOptions(Swipe.UP), settings.panelOf(Swipe.UP), { onPanel(Swipe.UP, it) }, close)
        OpenDialog.SWIPE_DOWN -> ChoiceDialog(
            title = swipeDown,
            options = SwipeDown.entries.map { it to swipeDownLabel(it) },
            selected = settings.swipeDown,
            onPick = onSwipeDown,
            onDismiss = close
        )
        OpenDialog.DATE -> ChoiceDialog(
            title = date,
            options = DateMode.entries.map { it to dateLabel(it) },
            selected = settings.dateMode,
            onPick = onDateMode,
            onDismiss = close
        )
        // SMS's UPDATES dialog (https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/settings/SettingsScreen.kt):
        // the choice is kept, and installing asks Android's leave when chosen.
        OpenDialog.UPDATES -> ChoiceDialog(
            title = updates,
            options = UpdateMode.entries.map { it to updatesLabel(it) },
            selected = settings.updates,
            onPick = { mode ->
                onUpdates(mode)
                // Installing needs Android's leave, asked when chosen.
                if (mode == UpdateMode.INSTALL && !Updates.canInstall(context)) Updates.allowInstalls(context)
            },
            onDismiss = close
        )
        OpenDialog.NONE -> Unit
    }
}

// Frontr's updatesLabel and its words (Off, Notify me, Install), kept in strings.xml:
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#updatesLabel
@Composable
private fun updatesLabel(mode: UpdateMode): String = stringResource(
    when (mode) {
        UpdateMode.OFF -> R.string.settings_updates_off
        UpdateMode.NOTIFY -> R.string.settings_updates_notify
        UpdateMode.INSTALL -> R.string.settings_updates_install
    }
)

// The panel a swipe opens: Apps, Recents or Nothing, in the suite's ChoiceDialog like the theme dialog above. The list of actions per gesture is
// Kvaesitso's (idea only, GPL-3.0, https://github.com/MM2-0/Kvaesitso/blob/main/app/ui/src/main/java/de/mm20/launcher2/ui/settings/gestures/GestureSettingsScreen.kt).
@Composable
private fun PanelDialog(title: String, offered: List<PanelKind>, chosen: PanelKind, onPick: (PanelKind) -> Unit, onDismiss: () -> Unit) {
    ChoiceDialog(
        title = title,
        options = offered.map { it to panelLabel(it) },
        selected = chosen,
        onPick = onPick,
        onDismiss = onDismiss
    )
}

// The name of a panel, a string resource per value as themeLabel and iconShapeLabel below do (the same Kvaesitso file names its actions the same way).
@Composable
private fun panelLabel(kind: PanelKind): String = stringResource(
    when (kind) {
        PanelKind.APPS -> R.string.settings_panel_apps
        PanelKind.RECENTS -> R.string.settings_panel_recents
        PanelKind.NONE -> R.string.settings_panel_none
    }
)

// Store's themeLabel, for the two new choices: a string resource per value
// (https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/feature/settings/SettingsScreen.kt).
@Composable
private fun swipeDownLabel(action: SwipeDown): String = stringResource(
    when (action) {
        SwipeDown.NOTIFICATIONS -> R.string.settings_swipe_down_notifications
        SwipeDown.NOTHING -> R.string.settings_panel_none
    }
)

// Store's themeLabel again (same file), for the date.
@Composable
private fun dateLabel(mode: DateMode): String = stringResource(
    when (mode) {
        DateMode.HIJRI -> R.string.settings_date_hijri
        DateMode.GREGORIAN -> R.string.settings_date_gregorian
        DateMode.BOTH -> R.string.settings_date_both
    }
)

// A value from 0 to 100 %, in the frame of Frontr's RefreshDialog (ZoneAlertDialog, the title, a centred line saying the value, the glass slider
// under it, one QuietButton "Done": nothing is pending, the setting changes as the thumb moves).
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#RefreshDialog
// not ported: RefreshDialog's name, SyncFrequency's options and steps (here a percent on a continuous slider, so the dialog keeps the name
// PercentDialog and Background dim and Edge tabs share it)
@Composable
private fun PercentDialog(title: String, percent: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.settings_panel_opacity_value, percent),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                GlassSlider(
                    value = percent.toFloat(),
                    onValueChange = { onChange(it.roundToInt().coerceIn(0, 100)) },
                    valueRange = 0f..100f,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                )
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}

// The icon shape, as the Pixel Launcher's Wallpaper & style picks it (Android 16 QPR2): the five shapes as samples in one row, the chosen one
// marked. Each sample is a tap target of 48 dp (Material's minimum), a ZoneSurface with the chosen look of ChoiceDialog (accent = true,
// CircleShape); Compose's FlowRow spreads them over the width and wraps them when it is narrow
// (https://developer.android.com/develop/ui/compose/layouts/flow). The name is the content description. Done closes, a QuietButton as in
// Frontr's RefreshDialog (https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#L768).
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapeDialog(title: String, chosen: IconShape, onPick: (IconShape) -> Unit, onDismiss: () -> Unit) {
    val haptics = rememberHaptics()
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = IconShape.entries.size
            ) {
                IconShape.entries.forEach { shape ->
                    val name = iconShapeLabel(shape)
                    val picked = shape == chosen
                    ZoneSurface(
                        modifier = Modifier.size(48.dp).semantics { contentDescription = name; selected = picked },
                        shape = CircleShape,
                        accent = picked,
                        // Without glass the accent wash does not show: a ring in the accent marks the chosen one (ZoneSurface draws it only then).
                        border = if (picked) BorderStroke(2.dp, readableOver(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimaryContainer, SIGN_CONTRAST)) else null,
                        onClick = {
                            haptics.tick()
                            onPick(shape)
                        }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(26.dp).background(LocalContentColor.current, shape.toComposeShape()))
                        }
                    }
                }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}

@Composable
private fun iconShapeLabel(shape: IconShape): String = stringResource(
    when (shape) {
        IconShape.CIRCLE -> R.string.settings_shape_circle
        IconShape.SQUARE -> R.string.settings_shape_square
        IconShape.COOKIE_4 -> R.string.settings_shape_cookie_4
        IconShape.COOKIE_7 -> R.string.settings_shape_cookie_7
        IconShape.ARCH -> R.string.settings_shape_arch
    }
)

// Store's themeLabel (YAZ/Store, feature/settings/SettingsScreen.kt).
@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }
)
