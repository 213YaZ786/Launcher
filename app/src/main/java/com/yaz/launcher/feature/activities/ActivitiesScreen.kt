package com.yaz.launcher.feature.activities

// The Activities screen of an app, opened from the apps panel's long press (main profile apps only): the app's activities by name, the label and the
// short class name on each row. ActivitiesListViewModel.getItems loads the list off the main thread
// (https://github.com/sdex/ActivityManager/blob/main/app/src/main/java/com/sdex/activityrunner/app/ActivitiesListViewModel.kt), here a
// LaunchedEffect on the IO dispatcher over AppActivities.list; a tap starts the activity (ActivityLauncher.launch, explicit intent, a refusal
// handled), one that is not exported or is guarded by a permission is greyed and does nothing, since it would need root
// (ActivityModel.launchRequiresRoot) and this app has none. "Add to Apps" (long press and swipe) pins the activity at the head of the
// Apps panel (ActivityManager's pinned shortcut, shortcut/ShortcutManager.kt and CreateShortcutActivity.kt: its label and the app's icon).
// The rows are Passwords' lines with a SwipeRow and a PillMenu (YAZ/Passwords at HEAD, feature/list/ListScreen.kt, EntryItem).
import android.content.ComponentName
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import com.yaz.launcher.ui.component.LoadingMark
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.ActivityModel
import com.yaz.launcher.data.apps.AppActivities
import com.yaz.launcher.data.apps.LaunchSource
import com.yaz.launcher.feature.home.rememberLaunchSource
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.data.settings.PinnedActivity
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.hidden.LocalLineageUtils
import com.yaz.launcher.feature.common.ListFrame
import com.yaz.launcher.feature.common.ListRow
import com.yaz.launcher.navigation.LocalReadableInset
import com.yaz.launcher.ui.component.EmptyZone
import com.yaz.launcher.ui.component.SIGN_CONTRAST
import com.yaz.launcher.ui.component.readableOver
import com.yaz.launcher.ui.component.washedGround
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.theme.zone
import com.yaz.launcher.ui.component.PillItem
import com.yaz.launcher.ui.component.PillMenu
import com.yaz.launcher.ui.component.PillMotion
import com.yaz.launcher.ui.component.SwipeAction
import com.yaz.launcher.ui.component.SwipeRow
import com.yaz.launcher.ui.component.navigationBarBottom
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.component.rememberPillMenu
import com.yaz.launcher.ui.icon.AppIcons
import com.yaz.launcher.ui.icon.PanelIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** The activities of [packageName]; null while they load. */
internal class Loaded(val title: String, val activities: List<ActivityModel>)

@Composable
internal fun ActivitiesScreen(
    packageName: String,
    // The load off the main thread (ActivitiesListViewModel.getItems), given by a test that must hold it.
    read: suspend (android.content.Context, String) -> Loaded = { context, name ->
        withContext(Dispatchers.IO) { Loaded(AppActivities.appLabel(context, name), AppActivities.list(context, name)) }
    }
) {
    val model: LauncherModel = koinInject()
    val store: SettingsStore = koinInject()
    val state by model.state.collectAsState()
    val settings by store.settings.collectAsState()
    val context = LocalContext.current
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-lint/src/main/java/androidx/compose/ui/lint/LocalContextResourcesConfigurationReadDetector.kt#LocalContextGetResourceValueCall
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    val lineageUtils = LocalLineageUtils.current
    val list = rememberLazyListState()

    // The app's entry in the main profile, for the name at once and the profile's serial the pins carry.
    val entry = remember(state) { (state.apps + state.hidden).firstOrNull { it.packageName == packageName && it.userSerial == MAIN_SERIAL } }
    val loaded by produceState<Loaded?>(null, packageName) {
        value = read(context, packageName)
    }
    val title = entry?.label ?: loaded?.title ?: packageName

    fun isPinned(m: ActivityModel) =
        settings.pinned.any { it.packageName == m.packageName && it.className == m.className && it.userSerial == MAIN_SERIAL }

    fun toggle(m: ActivityModel) {
        store.update { s ->
            val existing = s.pinned.filterNot { it.packageName == m.packageName && it.className == m.className && it.userSerial == MAIN_SERIAL }
            if (existing.size != s.pinned.size) {
                s.copy(pinned = existing)
            } else {
                s.copy(pinned = existing + PinnedActivity(m.packageName, m.className, MAIN_SERIAL, m.label?.takeIf { it.isNotBlank() } ?: m.name))
            }
        }
    }

    ListFrame(title, list) { padding ->
        Box(Modifier.fillMaxSize()) {
            val shown = loaded
            when {
                // The mark in the middle while the activities load (Dialer's RecentsScreen, as Hidden apps).
                shown == null -> Box(Modifier.fillMaxSize().testTag("loading"), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
                // The title alone (an empty message draws nothing).
                shown.activities.isEmpty() -> EmptyZone(
                    title = stringResource(R.string.activities_empty_title),
                    message = "",
                    icon = PanelIcons.Code,
                    modifier = Modifier.fillMaxSize()
                )
                else -> {
                    val inset = LocalReadableInset.current
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = inset + 16.dp,
                            end = inset + 16.dp,
                            top = padding.calculateTopPadding() + 4.dp,
                            bottom = navigationBarBottom() + 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(shown.activities, key = { it.className }) { activity ->
                            ActivityItem(
                                activity,
                                pinned = isPinned(activity),
                                // ActivityContext.startActivitySafely: the tapped row's launch options, and on a refusal
                                // "Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT)" (AppActivities.launch keeps its own check of the
                                // activity first: these are explicit activities, not launcher ones, so they start through context.startActivity there)
                                // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#startActivitySafely).
                                // An activity of a protected app asks the lock screen first: ItemClickHandler's protected branch,
                                // `db.isPackageProtected` then startActivitySafelyAuth (LineageUtils.showLockScreen, then the start)
                                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/touch/ItemClickHandler.java#startAppShortcutOrInfoActivity
                                onLaunch = { v ->
                                    val start = {
                                        if (!AppActivities.launch(context, ComponentName(activity.packageName, activity.className), v)) {
                                            Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                                            haptics.reject()
                                        }
                                    }
                                    if (activity.packageName in settings.protectedApps) {
                                        lineageUtils.showLockScreen(context, resources.getString(R.string.hidden_title)) { start() }
                                    } else {
                                        start()
                                    }
                                },
                                onToggle = { toggle(activity) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MAIN_SERIAL = 0L

// One activity: SwipeRow around a Box carrying the PillMenu tracker (Passwords' EntryItem). Add to Apps by a swipe and by the menu, Remove
// for one already added. An activity closed to other apps is greyed, without swipe or menu.
@Composable
private fun ActivityItem(activity: ActivityModel, pinned: Boolean, onLaunch: (LaunchSource?) -> Unit, onToggle: () -> Unit) {
    val menu = rememberPillMenu()
    // The row has no icon: it stands for the icon too, so the launch grows out of the row (ActivityContext.getActivityLaunchOptions).
    val launchSource = rememberLaunchSource()
    val add = stringResource(R.string.menu_add_to_apps)
    val remove = stringResource(R.string.menu_remove_from_apps)
    val name = activity.label?.takeIf { it.isNotBlank() } ?: activity.name
    val row: @Composable () -> Unit = {
        ListRow(
            title = name,
            modifier = launchSource.cell.then(launchSource.iconBounds),
            second = activity.name,
            third = if (activity.launchable) null else stringResource(R.string.activities_closed),
            enabled = activity.launchable,
            trailing = if (pinned) {
                {
                    // The row is a zone: glass on, its zoneTint over the page's ground; off, the opaque zone tone (readableOver, U25 a).
                    val look = LocalGlass.current
                    val scheme = MaterialTheme.colorScheme
                    val under = if (look != null) washedGround(look.ground, look.zoneTint) else scheme.zone
                    Icon(PanelIcons.PushPin, contentDescription = null, tint = readableOver(under, scheme.primary, scheme.onSurface, SIGN_CONTRAST), modifier = Modifier.size(20.dp))
                }
            } else null,
            onLongClick = menu::open,
            onClick = { onLaunch(launchSource.getActivityLaunchOptions()) }
        )
    }
    if (!activity.launchable) {
        row()
        return
    }
    val toggleLabel = if (pinned) remove else add
    SwipeRow(start = SwipeAction(if (pinned) AppIcons.Close else PanelIcons.PushPin, toggleLabel, removes = false, run = onToggle), end = null) {
        Box(menu.tracker) {
            row()
            PillMenu(menu, listOf(PillItem(if (pinned) AppIcons.Close else PanelIcons.PushPin, toggleLabel, PillMotion.BOUNCE) { onToggle() }))
        }
    }
}
