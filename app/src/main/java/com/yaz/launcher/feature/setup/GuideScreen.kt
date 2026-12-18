package com.yaz.launcher.feature.setup

// The guide, at the first start and again from Settings, About, as tiles (the user, 2026-11-06: "le tuto en tuile doit être appliqué sur toutes les apps",
// only the choices that matter). Ported from Frontr's welcome, the model of every app's guide (the user, 2026-11-08: the mark, one sentence saying
// what the app is, the tiles, Start; feature/welcome/WelcomeScreen.kt: rememberSetupTiles, WelcomeScreen and WelcomeContent, cited at each
// function), itself FlorisBoard's SetupScreen on Modules' SetupTiles: each step is read from the system again whenever the app comes back from
// Android's own pages (LifecycleResumeEffect), and turns done by itself.
// not ported: rememberSetup, Setup, OpenDialog, updatesLabel (Frontr's tiles open its choice dialogs; Launcher's open Android's own pages),
// redditLinksEnabled, openLinkSettings (Reddit's links, Frontr's own)
// Launcher's three steps; every other setting keeps its default (SettingsStore's Settings) without a question:
// - Home app (required): RoleManager's ROLE_HOME consent screen (createRequestRoleIntent), started with rememberLauncherForActivityResult,
//   the request as Trebuchet's ApiWrapper.assignDefaultHomeRole makes it, via DefaultHome; Settings.ACTION_HOME_SETTINGS when Android offers no consent screen;
// - Usage access (offered): Settings.ACTION_USAGE_ACCESS_SETTINGS, its state read with Usage.granted;
// - Notification dots (offered): Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS (API 30) for DotListener, its state read with
//   NotificationManager.isNotificationListenerAccessGranted; GutapK can grant it over ADB (`cmd notification allow_listener <component>`).
// not ported: the media, refresh, updates, notify and links tiles and the stores they read (a Reddit reader's choices, Frontr's own, not Launcher's).
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.DefaultHome
import com.yaz.launcher.data.apps.Usage
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.settings.DotsSummary
import com.yaz.launcher.feature.settings.SettingsIcons
import com.yaz.launcher.feature.settings.onClick
import com.yaz.launcher.feature.settings.onSettingsChanged
import com.yaz.launcher.feature.settings.summaryLabel
import com.yaz.launcher.feature.settings.updateUI
import com.yaz.launcher.ui.component.OneHandedMode
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.platform.LocalDensity
import com.yaz.launcher.feature.home.FADING_EDGE_LENGTH
import com.yaz.launcher.feature.home.setInsets
import com.yaz.launcher.ui.component.softBottomEdge
import com.yaz.launcher.ui.component.softTopEdge
import com.yaz.launcher.ui.component.LoadingMark
import com.yaz.launcher.ui.component.SetupTile
import com.yaz.launcher.ui.component.SetupTileGrid
import com.yaz.launcher.ui.component.StartCookie
import com.yaz.launcher.ui.component.getCurrentAuto
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.glassGround
import com.yaz.launcher.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * Android's lock on the accesses Launcher asks (restricted settings, from Android 15): for our own package only.
 * Ported from isPackageEcmGuarded, isPackagePreinstalled and getApplicationInfoAsUser of
 * https://raw.githubusercontent.com/LineageOS/android_packages_modules_Permission/lineage-23.0/service/java/com/android/ecm/EnhancedConfirmationService.java#isPackageEcmGuarded
 * not ported: isAllowlistedPackage and isAllowlistedInstaller (platform: the system's own signer lists, unreadable by an app)
 * not ported: getAppEcmState and its explicit states (platform: a system service's private store)
 * not ported: trustPackagesInstalledViaNonAllowlistedInstallers (platform: the system's own feature flag)
 * not ported: isSettingEcmGuardedForPackage and PER_PACKAGE_PROTECTED_SETTINGS (point 41)
 */
object RestrictedSettings {
    fun isPackageEcmGuarded(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        val installSource = try {
            context.packageManager.getInstallSourceInfo(context.packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            return false
        }
        // These install sources are always considered dangerous.
        val packageSource = installSource.packageSource
        if (packageSource == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || packageSource == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE) return true
        val installingApplicationInfo = getApplicationInfoAsUser(context, installSource.installingPackageName)
        return !isPackagePreinstalled(installingApplicationInfo)
    }

    private fun isPackagePreinstalled(applicationInfo: ApplicationInfo?): Boolean {
        if (applicationInfo == null) return false
        return (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }

    private fun getApplicationInfoAsUser(context: Context, packageName: String?): ApplicationInfo? {
        if (packageName == null) return null
        return try {
            context.packageManager.getApplicationInfo(packageName, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /** App info of this app, where "Allow restricted settings" is in its menu. */
    fun appInfoIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
}

/** What [rememberRestrictedTap] gives a tile: [notice] says the words, [onTap] is the tile's tap. */
class RestrictedTap(val notice: Boolean, val onTap: () -> Unit)

/**
 * The two-step tap shared by the guide, Settings and Recents: the tap opens the access page ([open]); back from it with the access still
 * missing ([stillMissing], read again) while the app is guarded, [notice] is true (the words "Allow restricted settings in App info"), and
 * the next tap opens App info; the one after it goes to the access page again. [missing] is the state now: with the access there, the tap
 * is [open] alone.
 */
@Composable
fun rememberRestrictedTap(missing: Boolean, stillMissing: () -> Boolean, open: () -> Unit): RestrictedTap {
    val context = LocalContext.current
    var visited by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf(false) }
    val check = rememberUpdatedState(stillMissing)
    LifecycleResumeEffect(Unit) {
        if (visited) {
            visited = false
            notice = check.value() && RestrictedSettings.isPackageEcmGuarded(context)
        }
        onPauseOrDispose { }
    }
    val tap = rememberUpdatedState(open)
    return RestrictedTap(notice && missing) {
        if (notice) {
            notice = false
            runCatching { context.startActivity(RestrictedSettings.appInfoIntent(context)) }
        } else {
            visited = missing
            tap.value()
        }
    }
}

/**
 * The few choices worth making, as tiles: each is read from the system again each time the screen comes back
 * (SetupScreen reads isFlorisBoardEnabled, isFlorisBoardSelected and hasNotificationPermission, and sets the current step from them),
 * and turns done by itself. Shared by the guide and by Settings' Guide tile (its value is the count left).
 * Ported from rememberSetupTiles of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#rememberSetupTiles
 * not ported: WelcomeScreen (below, as GuideScreen), WelcomeContent (below, as GuideContent)
 */
@Composable
fun rememberSetupTiles(): List<SetupTile> {
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    // The home role and usage access are granted on Android's own screens: read again when the app comes back.
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val isHome = remember(checks) { DefaultHome.held(context) }
    val hasUsage = remember(checks) { Usage.granted(context) }
    // The model's three states of the Notification dots (NotificationDotsPreference.onSettingsChanged, Settings' own tile), read again at each resume.
    val dots = updateUI()
    // Dialer's Left-handed step, written through the store Settings writes.
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    // Launcher.onActivityResult's REQUEST_HOME_ROLE: a result other than OK shows the toast set_default_home_app (AppActions.onActivityResult).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#onActivityResult
    val requestHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        AppActions.onActivityResult(context, AppActions.REQUEST_HOME_ROLE, result.resultCode)
        checks++
    }

    // Restricted settings (point 41): back from an access page without the access while Android guards the app, the words; the next tap App info.
    val usageTap = rememberRestrictedTap(!hasUsage, { !Usage.granted(context) }) {
        // The app's own page of Android's usage access (Android 10 and later), else the list.
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + context.packageName))
        runCatching { context.startActivity(own) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
    }
    // The model's tap by state (Settings' tile too): Android's notification settings on and off, the listener's page with access missing.
    val dotsTap = rememberRestrictedTap(dots == DotsSummary.ACCESS_NEEDED, { onSettingsChanged(context) == DotsSummary.ACCESS_NEEDED }) {
        onClick(context, dots)
    }

    return guideTiles(
        home = isHome,
        usage = hasUsage,
        dots = dots,
        restrictedUsage = usageTap.notice,
        restrictedDots = dotsTap.notice,
        leftHanded = settings.oneHandedMode == OneHandedMode.START,
        onLeftHanded = { store.update { it.copy(leftHanded = !it.leftHanded) } },
        onHome = {
            val request = DefaultHome.requestIntent(context)
            if (request != null) requestHome.launch(request) else runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        },
        onUsage = usageTap.onTap,
        onDots = dotsTap.onTap
    )
}

/**
 * The three tiles from what the system says, given: the list rememberSetupTiles returns and a test draws with fixed data.
 * Steps: the home app (required), usage access and notification dots (offered), as the SetupTile list of rememberSetupTiles of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#rememberSetupTiles
 * not ported: WelcomeScreen (below, as GuideScreen), WelcomeContent (below, as GuideContent)
 */
@Composable
fun guideTiles(
    home: Boolean,
    usage: Boolean,
    dots: DotsSummary,
    /** Back from the access page without the access, the app guarded: the tile's value says where to allow it. */
    restrictedUsage: Boolean = false,
    restrictedDots: Boolean = false,
    leftHanded: Boolean = false,
    onLeftHanded: () -> Unit = {},
    onHome: () -> Unit = {},
    onUsage: () -> Unit = {},
    onDots: () -> Unit = {}
): List<SetupTile> {
    val homeName = stringResource(R.string.guide_home_name)
    val homeTitle = stringResource(R.string.guide_home)
    val usageName = stringResource(R.string.guide_usage_name)
    val usageTitle = stringResource(R.string.guide_usage)
    val dotsName = stringResource(R.string.guide_dots_name)
    val dotsTitle = stringResource(R.string.guide_dots)
    val leftName = stringResource(R.string.settings_left_handed)
    return listOf(
        SetupTile(
            id = "home", name = homeName, title = homeTitle, icon = AppIcons.Apps,
            state = stringResource(if (home) R.string.guide_home_on else R.string.guide_home_off),
            summary = stringResource(R.string.guide_home_summary),
            done = home, required = true,
            onClick = onHome
        ),
        SetupTile(
            id = "usage", name = usageName, title = usageTitle, icon = AppIcons.Update,
            state = stringResource(if (restrictedUsage) R.string.restricted_settings_app_info else if (usage) R.string.guide_allowed else R.string.guide_not_allowed),
            summary = stringResource(R.string.guide_usage_summary),
            done = usage, required = false,
            onClick = onUsage
        ),
        SetupTile(
            id = "dots", name = dotsName, title = dotsTitle, icon = AppIcons.Notifications,
            state = if (restrictedDots) stringResource(R.string.restricted_settings_app_info) else summaryLabel(dots),
            summary = stringResource(R.string.guide_dots_summary),
            // Done only while the dots show: off in Android's settings or the access missing is a step left (the model's summary says which).
            done = dots == DotsSummary.ON, required = false,
            onClick = onDots
        ),
        // Dialer's Left-handed step (WelcomeScreen's "leftHanded"): a preference, never a step left, done either way, its state On or Off.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/main/WelcomeScreen.kt
        SetupTile(
            id = "leftHanded", name = leftName, title = leftName, icon = SettingsIcons.SwipeLeft,
            state = stringResource(if (leftHanded) R.string.guide_on else R.string.guide_off),
            summary = stringResource(R.string.settings_left_handed_summary),
            done = true, required = false,
            onClick = onLeftHanded
        )
    )
}

/**
 * The guide: the mark, what the app is, the tiles, then Start (Done when reopened from Settings). Laid out as SetupScreen: header, steps,
 * footer with the one button. Launcher's one difference, kept from its former guide: the home app is needed (a launcher that is not the home
 * does nothing), so Start while its tile is left runs that tile's own action (the role's consent screen) and the guide stays, the tile
 * unchecked if the request is refused; once the role is held, Start finishes. The step waited for is the kit's getCurrentAuto
 * (FlorisStepState's currentAuto), the first required one not done; never a disabled button. Back leaves the guide as finishing does, without
 * the reveal; the flag is the settings' setupDone.
 * Ported from WelcomeScreen of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#WelcomeScreen
 * not ported: WelcomeScreen (it is GuideScreen here)
 * not ported: followed and openAccounts (Frontr lands on Subreddits while nobody is followed; Launcher has one page, Home)
 * not ported: explained and SetupTileDialog (the kit's tiles here open no pane of text: a long press does what the tap does)
 * not ported: close and ChoiceDialog (Frontr's choice dialogs; Launcher's tiles open Android's own pages)
 */
@Composable
fun GuideScreen(
    onFinish: () -> Unit,
    // Start (Done) with the button's centre in root coordinates, for the reveal. Back keeps onFinish.
    onStart: (origin: Offset) -> Unit = { _ -> onFinish() }
) {
    val store: SettingsStore = koinInject()
    // Read once: closing the guide sets setupDone, and the button must not turn to Done while it leaves.
    // The button stays Start while the home role is left (point 42: the guide shows again at each start without it).
    val context = LocalContext.current
    val reopened = remember { store.current.setupDone && DefaultHome.held(context) }
    val steps = rememberSetupTiles()
    val finish = {
        store.update { it.copy(setupDone = true) }
        onFinish()
    }
    // Back leaves the guide the way Start does.
    BackHandler(onBack = finish)

    // Start runs the home app's request while that tile is left; then it finishes and opens Home from the button.
    GuideContent(steps, reopened, onStart = { origin ->
        val waiting = steps.getCurrentAuto()?.takeIf { it.required }
        if (waiting != null) {
            waiting.onClick()
        } else {
            store.update { it.copy(setupDone = true) }
            onStart(origin)
        }
    })
}

/**
 * The strength of the fade at the guide's top, as the top edge of
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/ScrollView.java#getTopFadingEdgeStrength
 * the scroll over the length, 1 past it.
 */
internal fun getTopFadingEdgeStrength(scroll: ScrollState, length: Float): Float {
    if (scroll.maxValue == 0 && scroll.value == 0) return 0.0f
    if (scroll.value < length) return scroll.value / length
    return 1.0f
}

/**
 * The strength at the guide's bottom, as the bottom edge of
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/ScrollView.java#getBottomFadingEdgeStrength
 * the span of content below the viewport over the length (the child's bottom less the scroll less the bottom edge is maxValue - value).
 */
internal fun getBottomFadingEdgeStrength(scroll: ScrollState, length: Float): Float {
    val span = scroll.maxValue - scroll.value
    if (span < length) return span / length
    return 1.0f
}

/**
 * What the guide draws from the tiles it is given: the layout of SetupScreen (header, steps, footer with the one button), split from
 * [GuideScreen] so that a picture can be taken with fixed tiles, without the system checks.
 * Ported from WelcomeContent of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#WelcomeContent
 * (after Language's WelcomeContent and FlorisBoard's SetupScreen), with the centred content block of WhatsNewKit's WhatsNewView body.
 * not ported: WelcomeContent (it is GuideContent here)
 * not ported: onExplain (the kit's SetupTileGrid here has no explanation: a long press does what the tap does)
 * not ported: WhatsNewView's footer band, secondary action sheet, version store, title and feature helper views (the app's line and
 * SetupTileGrid take their place), the pinned footer (Start ends the block).
 * not ported: leftText, requiredDone, requiredLeft, BoldButton of the former guide (every tile shows its own check, the round StartCookie is
 * the one button).
 */
@Composable
fun GuideContent(tiles: List<SetupTile>, reopened: Boolean, onStart: (origin: Offset) -> Unit = {}) {
    val steps = tiles
    // WhatsNewView's body: the scrolling content is a block centred in the window when shorter than it (the viewport is
    // the minimum height of the block). Drawn over the whole window, so it keeps clear of the system bars itself.
    // The home is the wallpaper, so the guide brings its own ground (the glass kit's glassGround, as the apps' pages have).
    BoxWithConstraints(Modifier.fillMaxSize().glassGround(LocalGlass.current, MaterialTheme.colorScheme.background)) {
        val screen = maxHeight
        val scrollState = rememberScrollState()
        val density = LocalDensity.current
        val statusBars = WindowInsets.statusBars
        val navigationBars = WindowInsets.navigationBars
        val lengthPx = with(density) { FADING_EDGE_LENGTH.toPx() }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                // The scroll runs under the status and the navigation bars: it fades at each, the kit's softTopEdge and softBottomEdge
                // (FadedEdgeBox), their height the bar's inset, their strength ScrollView's.
                .softTopEdge({ with(density) { statusBars.getTop(density).toDp() } }) { getTopFadingEdgeStrength(scrollState, lengthPx) }
                .softBottomEdge({ with(density) { navigationBars.getBottom(density).toDp() } }) { getBottomFadingEdgeStrength(scrollState, lengthPx) }
                .verticalScroll(scrollState)
                // ActivityAllAppsContainerView.setInsets' left and right margins (feature/home/AppsPanel.kt's setInsets): clear of the side bars and the cut-out.
                .setInsets()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .widthIn(max = 720.dp).fillMaxWidth().heightIn(min = screen)
                    .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp)
            ) {
                // The icon's own animation, as the guide played it before the tiles (the user, 2026-11-07).
                LoadingMark(size = 160.dp)
                Spacer(Modifier.height(16.dp))
                // The model of every app's guide (the user, 2026-11-08): the mark, one sentence saying what the app is, the
                // tiles, Start. No title, no "Welcome", no "N left": each tile shows its own check.
                Text(
                    stringResource(R.string.guide_what),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(24.dp))
                SetupTileGrid(steps)
                Spacer(Modifier.height(40.dp))
                StartCookie(description = stringResource(if (reopened) R.string.done else R.string.guide_start), onClick = onStart)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}
