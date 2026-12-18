package com.yaz.launcher.data.apps

// Sources: the shape is Trebuchet's LauncherModel, which owns the loader and the package callbacks and hands the
// result to the screen (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/LauncherModel.java);
// the flows are the data layer of Android's architecture guide, StateFlow for state and kotlinx.coroutines' `combine`
// (https://developer.android.com/topic/architecture/data-layer, https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/combine.html);
// the usage, ranking and recents are Taskbar's (https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/ui/TaskbarController.java).
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.pm.LauncherUserInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import com.yaz.launcher.data.notify.DotKey
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.store.StoreMarks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The most apps Recents lists: Taskbar's max_num_of_recents default (U.java, PREF_MAX_NUM_OF_RECENTS, "10"). */
const val MAX_RECENTS = 10

/** The key of BgDataModel.deepShortcutMap, a ComponentName and its user (Kotlin's Pair, equal by both). */
typealias ComponentKey = Pair<ComponentName, UserHandle>

/** ShortcutRequest.ALL: the dynamic, manifest and pinned shortcuts (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/shortcuts/ShortcutRequest.java#ALL). */
internal const val SHORTCUT_REQUEST_ALL = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED

/**
 * The apps of a locked private space are not listed, only its header is shown. After PrivateProfileManager: in STATE_DISABLED (the space is
 * locked, `isQuietModeEnabled`) the private apps are not added to the list and only the header with its lock button stays, and
 * `isPrivateSpaceHidden` / `setQuietMode` follow the profile's quiet state
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java).
 * Difference: Trebuchet filters in its adapter items, here the list is filtered where the model is built, so the Hidden apps screen
 * does not list a locked private app either. The work profile is not touched.
 */
object LockedPrivate {
    /**
     * [profiles] without a locked private space when the user chose to hide it while locked: PrivateProfileManager.isPrivateSpaceHidden is
     * `getCurrentState() == STATE_DISABLED && SettingsCache.getValue(PRIVATE_SPACE_HIDE_WHEN_LOCKED_URI, 0)`, and
     * AlphabeticalAppsList.addPrivateSpaceItems adds neither the header nor the apps then
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AlphabeticalAppsList.java).
     * The panel makes the private space's title and tile from this list, so a profile out of it shows nothing.
     */
    fun visible(profiles: List<ProfileInfo>, hideWhenLocked: Boolean): List<ProfileInfo> =
        if (hideWhenLocked) profiles.filterNot { it.kind == ProfileKind.PRIVATE && it.quiet } else profiles

    /** [items] without those of a PRIVATE profile (their [kindOf]) whose [ProfileInfo.quiet] is true. */
    fun <T : Listed> without(items: List<T>, profiles: List<ProfileInfo>, kindOf: (T) -> ProfileKind): List<T> {
        val locked = profiles.filter { it.kind == ProfileKind.PRIVATE && it.quiet }.map { it.serial }.toSet()
        if (locked.isEmpty()) return items
        return items.filterNot { kindOf(it) == ProfileKind.PRIVATE && it.userSerial in locked }
    }
}

/**
 * What the work profile's state changes in the list. After WorkProfileManager: `shouldShowWorkApps` is `getCurrentState() != STATE_DISABLED`, and
 * `addWorkItems` adds the disabled card (VIEW_TYPE_WORK_DISABLED_CARD, its title R.string.work_apps_paused_title) when the state is STATE_DISABLED
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/WorkProfileManager.java#addWorkItems).
 * Differences: the card is the work tile itself (its label says the work apps are paused, Resume is its action), and the education card
 * (VIEW_TYPE_WORK_EDU_CARD) is left out.
 */
object WorkProfileManager {
    /** Returns whether or not work apps should be visible: the profile's state is not STATE_DISABLED. */
    fun shouldShowWorkApps(currentState: Int): Boolean = currentState != UserProfileManager.STATE_DISABLED

    /** Adds work profile specific items: true when the disabled card is added to the work block. */
    fun addWorkItems(currentState: Int): Boolean = currentState == UserProfileManager.STATE_DISABLED
}

/**
 * The setting "Hide when locked" of the private space, read as a third-party launcher may: LauncherUserInfo.getUserConfig of the private profile,
 * `PRIVATE_SPACE_ENTRYPOINT_HIDDEN` (Android 16), which UserManagerService.getLauncherUserInfo fills from the hidden Settings.Secure key
 * `hide_privatespace_entry_point` and answers false when that key is not set
 * (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/services/core/java/com/android/server/pm/UserManagerService.java#getLauncherUserInfo,
 * https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/core/java/android/content/pm/LauncherUserInfo.java#PRIVATE_SPACE_ENTRYPOINT_HIDDEN).
 * A change reaches the launcher through LauncherApps.Callback.onUserConfigChanged
 * (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/core/java/android/content/pm/LauncherApps.java#onUserConfigChanged).
 * Differences: Trebuchet's SettingsCache and Launcher3's PrivateProfileManager.isPrivateSpaceHidden read the Settings key itself
 * (https://github.com/GrapheneOS/platform_packages_apps_Launcher3/blob/17/src/com/android/launcher3/allapps/PrivateProfileManager.java#isPrivateSpaceHidden),
 * which only a system app may do: for any other app Android throws a SecurityException ("Settings key ... is not readable"), which stopped this
 * app at its start. The value counts only while the space is locked, as there ([LockedPrivate.visible]). The callback lives from [start] to
 * [stop], the model's lifetime, so nothing listens while no home screen is in front.
 */
class HideWhenLocked(context: Context) {
    private val app = context.applicationContext
    private val _value = MutableStateFlow(false)

    /** True when the user hides the private space while it is locked. */
    val value: StateFlow<Boolean> = _value.asStateFlow()

    // LauncherApps.Callback: only onUserConfigChanged is used, the abstract methods stay empty.
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = Unit
        override fun onPackageAdded(packageName: String, user: UserHandle) = Unit
        override fun onPackageChanged(packageName: String, user: UserHandle) = Unit
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = Unit
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = Unit
        override fun onUserConfigChanged(launcherUserInfo: LauncherUserInfo) = read()
    }

    // UserManagerService.getLauncherUserInfo: the config of the private profile; false without one, when the key is not set, or when refused.
    private fun read() {
        _value.value = try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
                false
            } else {
                val users = app.getSystemService(UserManager::class.java)
                val launcherApps = app.getSystemService(LauncherApps::class.java)
                val infos = users?.userProfiles.orEmpty().mapNotNull { launcherApps?.getLauncherUserInfo(it) }
                infos.firstOrNull { Profiles.kindOfUserType(it.userType) == ProfileKind.PRIVATE }
                    ?.userConfig?.getBoolean(LauncherUserInfo.PRIVATE_SPACE_ENTRYPOINT_HIDDEN, false) ?: false
            }
        } catch (e: SecurityException) {
            false
        }
    }

    /** Reads the setting and follows it. Main thread. */
    fun start() {
        read()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            app.getSystemService(LauncherApps::class.java)?.registerCallback(callback, Handler(Looper.getMainLooper()))
        }
    }

    /** Stops following. */
    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            app.getSystemService(LauncherApps::class.java)?.unregisterCallback(callback)
        }
    }
}

/** What the panels show. */
data class LauncherState(
    val loaded: Boolean = false,
    /** Usage access is granted: Recents and the order by use work. Without it, A to Z and no Recents. */
    val usageGranted: Boolean = false,
    val profiles: List<ProfileInfo> = emptyList(),
    /** The apps panel: the owner's apps, the most used of the last 7 days first, then A to Z. */
    val apps: List<AppEntry> = emptyList(),
    /** The apps of the other profiles (work, private space, clone), A to Z. */
    val others: List<AppEntry> = emptyList(),
    /** The Recents panel: apps by last use, newest first. */
    val recents: List<AppEntry> = emptyList(),
    /** The apps the user hid, of every profile, A to Z: in no panel, only in the Hidden apps screen. */
    val hidden: List<AppEntry> = emptyList(),
    /** The state of the work profile and of the private space by serial ([UserProfileManager]'s STATE_*); a profile missing is STATE_UNKNOWN. */
    val profileStates: Map<Long, Int> = emptyMap(),
    /** PrivateProfileManager.isPrivateSpaceSettingsAvailable: the private space's settings can be opened (the gear). */
    val privateSpaceSettingsAvailable: Boolean = false,
    /** The app market has an intent in the private space (the Install apps cell). */
    val privateSpaceInstallAvailable: Boolean = false
)

/**
 * The model of the panels: [AppsRepository]'s list, the usage of the last 7 days and the set of removed recents,
 * combined into [state]. It works from [start] to [stop], that is while a home screen is in front; [refresh]
 * reads the usage again (when the panels are closed).
 *
 * Recents and the order by use: see [Recents], [AppRanking] and [Usage]. The usage statistics are those of the
 * owner, so only the owner's apps are ranked and have recents; the other profiles' apps stay A to Z.
 */
class LauncherModel(
    context: Context,
    private val repository: AppsRepository,
    private val removed: RemovedRecents,
    private val hiddenApps: HiddenApps,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : DeepShortcutData {
    private val app = context.applicationContext

    private val usage = MutableStateFlow(UsageSnapshot())
    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    /** The apps with a notification dot (the listener's set; empty without access). */
    val dots: StateFlow<Set<DotKey>> = NotificationDots.keys

    /** The count of each dot (DotInfo.getNotificationCount), for the description TalkBack reads. */
    val dotCounts: StateFlow<Map<DotKey, Int>> = NotificationDots.dotCounts

    private val _updates = MutableStateFlow<Set<String>>(emptySet())

    /** The packages with an update waiting in Store, read when a panel opens. */
    val updates: StateFlow<Set<String>> = _updates.asStateFlow()

    private var job: Job? = null

    // Per-instance registration, as Trebuchet's LauncherModel.addCallbacks and removeCallbacks (`mCallbacksList.remove(callbacks)` detaches only that
    // Launcher): when Android replaces the home activity, the new one starts before the old one stops (events log: wm_on_start_called new, then wm_on_stop_called old)
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/LauncherModel.kt). Main thread only.
    private val owners = mutableSetOf<Any>()

    private data class UsageSnapshot(val granted: Boolean = false, val rows: List<UsageRow> = emptyList())

    private val hideWhenLocked = HideWhenLocked(app)

    // The state of each profile (UserProfileManager): the work profile's and the private space's. It is published inside [state] (profileStates), in the
    // same value as the profiles it was read from, so a tile never shows a quiet flag with the state of the one before.
    private val userProfileManager = UserProfileManager()

    // Every profile of the last load, before the private space is hidden: what [UserProfileManager.reset] reads.
    @Volatile
    private var mProfiles = emptyList<ProfileInfo>()

    // PrivateProfileManager.initializeInBackgroundThread's answers for the private space as it was read (its serial and quiet flag).
    private var mPrivateSpaceKey: Pair<Long, Boolean>? = null
    private var mPrivateSpaceSettingsAvailable = false
    private var mAppInstallerIntent = false

    /**
     * Initializes the binder call based properties off the main thread: the app market's intent in the private space
     * (`getAppMarketActivityIntent(BuildConfig.APPLICATION_ID, profileUser)`) and whether the private space's settings page is available
     * (`setPrivateSpaceSettingsAvailable(apiWrapper.getPrivateSpaceSettingsIntent() != null)`)
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#initializeInBackgroundThread).
     * Asked again only when the private space changed (its quiet flag), not at every emission; only an unlocked space has either.
     */
    private fun initializeInBackgroundThread(profiles: List<ProfileInfo>) {
        val profileUser = profiles.firstOrNull { it.kind == ProfileKind.PRIVATE }
        val key = profileUser?.let { it.serial to it.quiet }
        if (key == mPrivateSpaceKey) return
        mPrivateSpaceKey = key
        if (profileUser == null || profileUser.quiet) {
            mAppInstallerIntent = false
            mPrivateSpaceSettingsAvailable = false
        } else {
            mAppInstallerIntent = AppActions.getAppMarketActivityIntent(app, app.packageName, profileUser.user) != null
            mPrivateSpaceSettingsAvailable = AppActions.getPrivateSpaceSettingsIntent(app) != null
        }
    }

    /**
     * A tap on a profile's tile: sets STATE_TRANSITION, then asks quiet mode. WorkProfileManager.setWorkProfileEnabled is
     * `updateCurrentState(STATE_TRANSITION); setQuietMode(!enabled, context)`, and PrivateProfileManager.setQuietMode(enable) the same call
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/WorkProfileManager.java#setWorkProfileEnabled).
     * While the profile is in STATE_TRANSITION a tap does nothing. The state leaves the TRANSITION when the quiet state arrives ([userProfileManager]'s
     * reset, after the profile reload), or here when Android did not take the request. Answers [AppActions.setQuietModeSafely]'s answer: true when
     * taken or when nothing was asked, false when refused, null when this app is not the home app (the home role was asked for through [context]).
     */
    suspend fun setWorkProfileEnabled(profile: ProfileInfo, enabled: Boolean, context: Context): Boolean? {
        if (_state.value.profileStates[profile.serial] == UserProfileManager.STATE_TRANSITION) return true
        _state.update { it.copy(profileStates = userProfileManager.setCurrentState(profile, UserProfileManager.STATE_TRANSITION)) }
        val accepted = withContext(io) { AppActions.setQuietModeSafely(context, profile.user, !enabled) }
        if (accepted != true) _state.update { it.copy(profileStates = userProfileManager.reset(mProfiles, force = true)) }
        return accepted
    }

    // The five flows' latest values, for kotlinx.coroutines' combine with five flows
    // (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/combine.html).
    private data class Inputs(
        val apps: AppsState,
        val use: UsageSnapshot,
        val gone: Map<String, Long>,
        val hidden: Set<String>,
        val hideLocked: Boolean
    )

    // BgDataModel.deepShortcutMap: the number of deep shortcuts of each activity, filled by [loadDeepShortcuts] at each load and kept current by
    // ShortcutsChangedTask (ModelLauncherCallbacks.kt); [deepShortcuts] is the copy the popups read (PopupDataProvider.setDeepShortcutMap).
    private val deepShortcutMap = HashMap<ComponentKey, Int>()
    private val _deepShortcuts = MutableStateFlow<Map<ComponentKey, Int>>(emptyMap())

    /** The count of deep shortcuts of each activity, as the last bind gave it. */
    val deepShortcuts: StateFlow<Map<ComponentKey, Int>> = _deepShortcuts.asStateFlow()

    init {
        // LauncherApps.Callback.onShortcutsChanged reaches the model through the repository's callbacks, as ModelLauncherCallbacks hands it to its executor.
        repository.taskExecutor = { task -> scope.launch(io) { task.execute(this@LauncherModel) } }
    }

    /**
     * The count of every activity's deep shortcuts, read at each load: the map is emptied, then, only with the shortcut host permission, each
     * unlocked profile's shortcuts (ShortcutRequest.ALL: dynamic, manifest and pinned) are counted. Binder calls: off the main thread.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/model/LoaderTask.java#loadDeepShortcuts)
     * not ported: the returned list of every shortcut (it only feeds the icon cache, which the menu does not use: the rows have no icons)
     */
    internal fun loadDeepShortcuts() {
        synchronized(this) { deepShortcutMap.clear() }
        if (AppShortcuts.hasHostPermission(app)) {
            val userManager = app.getSystemService(UserManager::class.java)
            val launcherApps = app.getSystemService(LauncherApps::class.java)
            for (user in userManager.userProfiles) {
                if (userManager.isUserUnlocked(user)) {
                    val shortcuts = try {
                        launcherApps.getShortcuts(LauncherApps.ShortcutQuery().setQueryFlags(SHORTCUT_REQUEST_ALL), user).orEmpty()
                    } catch (_: SecurityException) {
                        emptyList()
                    } catch (_: IllegalStateException) {
                        emptyList()
                    }
                    updateDeepShortcutCounts(null, user, shortcuts)
                }
            }
        }
        bindDeepShortcuts()
    }

    /**
     * Clear all the deep shortcut counts for the given package, and re-add the new shortcut counts.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/model/BgDataModel.java#updateDeepShortcutCounts)
     */
    @Synchronized
    override fun updateDeepShortcutCounts(packageName: String?, user: UserHandle, shortcuts: List<ShortcutInfo>) {
        if (packageName != null) {
            val keysIter = deepShortcutMap.keys.iterator()
            while (keysIter.hasNext()) {
                val next = keysIter.next()
                if (next.first.packageName == packageName && next.second == user) {
                    keysIter.remove()
                }
            }
        }

        // Now add the new shortcuts to the map.
        for (shortcut in shortcuts) {
            val shouldShowInContainer = shortcut.isEnabled &&
                (shortcut.isDeclaredInManifest || shortcut.isDynamic) &&
                shortcut.activity != null
            if (shouldShowInContainer) {
                val targetComponent: ComponentKey = shortcut.activity!! to shortcut.userHandle

                val previousCount = deepShortcutMap[targetComponent]
                deepShortcutMap[targetComponent] = if (previousCount == null) 1 else previousCount + 1
            }
        }
    }

    /** TaskController.bindDeepShortcuts: the popups get a copy of the map (PopupDataProvider.setDeepShortcutMap). */
    @Synchronized
    override fun bindDeepShortcuts() {
        _deepShortcuts.value = HashMap(deepShortcutMap)
    }

    // not ported: addItem (platform: no workspace items, the model holds apps only)
    // not ported: bindAllApplications (in LauncherModel#state: the panels read the model's flow)
    // not ported: bindAllWidgets (platform: no widgets)
    // not ported: bindAppsAdded (in AppsRepository#applyPackages)
    // not ported: bindDeepShortcutMap (in LauncherModel#bindDeepShortcuts: the flow the menus read)
    // not ported: bindExtraContainerItems (platform: no predictions or extra containers)
    // not ported: bindIncrementalDownloadProgressUpdated (platform: no promise icons)
    // not ported: bindInflatedItems (platform: no workspace items)
    // not ported: bindItems (platform: no workspace items)
    // not ported: bindItemsModified (platform: no workspace items)
    // not ported: bindItemsUpdated (platform: no workspace items)
    // not ported: bindScreens (platform: no workspace screens)
    // not ported: bindSmartspaceWidget (platform: no smartspace)
    // not ported: bindStringCache (platform: no string cache)
    // not ported: bindWorkspaceComponentsRemoved (platform: no workspace items)
    // not ported: clearPendingBinds (platform: no pending binds, the flow is the bind)
    // not ported: finishBindingItems (platform: no workspace items)
    // not ported: FixedContainerItems (platform: no predictions or extra containers)
    // not ported: forAllWorkspaceItemInfos (platform: no workspace items)
    // not ported: getItemInflater (platform: no workspace items)
    // not ported: getPagesToBindSynchronously (platform: no workspace pages)
    // not ported: onInitialBindComplete (platform: no workspace)
    // not ported: preAddApps (platform: no workspace items)
    // not ported: setIsFirstPagePinnedItemEnabled (platform: no workspace)
    // not ported: startBinding (platform: no workspace)
    // not ported: clear (platform: the model's maps are rebuilt by each load, nothing else holds items)
    // not ported: collectWorkspaceScreens (platform: no workspace screens)
    // not ported: dump (platform: no dumpsys of the model)
    // not ported: removeItem (platform: no workspace items)
    // not ported: toString (platform: no log of the model)
    // not ported: updateShortcutPinnedState (platform: no pinned shortcut items)

    /** A screen ([owner]) came to the front: read everything and follow the changes, unless another screen already does. */
    fun start(owner: Any) {
        owners.add(owner)
        // LoaderTask.loadDeepShortcuts, at each load: each time a screen comes to the front.
        scope.launch(io) { loadDeepShortcuts() }
        if (job != null) return
        repository.start()
        hideWhenLocked.start()
        readMarks()
        job = scope.launch {
            readUsage()
            combine(repository.state, usage, removed.removed, hiddenApps.hidden, hideWhenLocked.value) { apps, use, gone, hidden, hideLocked ->
                Inputs(apps, use, gone, hidden, hideLocked)
            }
                .collect { (apps, use, gone, hidden, hideLocked) ->
                    val built = withContext(Dispatchers.Default) { build(apps, use, gone, hidden, hideLocked) }
                    // The profiles' states are reset from this load (WorkProfileManager.reset, PrivateProfileManager.reset), in the same value as the profiles.
                    mProfiles = apps.profiles
                    initializeInBackgroundThread(apps.profiles)
                    _state.update {
                        built.copy(
                            profileStates = userProfileManager.reset(apps.profiles),
                            privateSpaceSettingsAvailable = mPrivateSpaceSettingsAvailable,
                            privateSpaceInstallAvailable = mAppInstallerIntent
                        )
                    }
                    if (apps.loaded) {
                        val launchable = apps.apps.filter { it.profile == ProfileKind.MAIN }.map { it.packageName }.toSet()
                        removed.retain(Recents.prune(gone, launchable, System.currentTimeMillis()))
                    }
                }
        }
    }

    /** A screen ([owner]) went: nothing listens any more once no screen is left in front. */
    fun stop(owner: Any) {
        if (!owners.remove(owner) || owners.isNotEmpty()) return
        job?.cancel()
        job = null
        repository.stop()
        hideWhenLocked.stop()
    }

    /**
     * The usage again, which ranks the apps and Recents anew, Store's waiting updates and the dots' listener bound again if it should be.
     * Called once every panel is back at rest, closed, and never while one opens or is open: the order is fixed at bind, as Trebuchet's
     * AlphabeticalAppsList builds its items once per model change (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AlphabeticalAppsList.java).
     */
    fun refresh() {
        // A TRANSITION whose answer never came (a credential prompt that was cancelled sends no event) ends with the panels at rest.
        _state.update { it.copy(profileStates = userProfileManager.reset(mProfiles, force = true)) }
        scope.launch { readUsage() }
        readMarks()
    }

    private fun readMarks() {
        scope.launch(io) {
            NotificationDots.rebindIfNeeded(app)
            _updates.value = StoreMarks.pending(app)
        }
    }

    /** A recent swiped away: out of the list until the app is used again. */
    fun removeFromRecents(packageName: String) = removed.remove(packageName)

    // TrustDatabaseHelper.addHiddenApp and removeHiddenApp, through [HiddenApps]
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/lineage/trust/db/TrustDatabaseHelper.java).
    /** The package leaves the apps panel and Recents. */
    fun hide(packageName: String) = hiddenApps.hide(packageName)

    /** The package comes back. */
    fun unhide(packageName: String) = hiddenApps.unhide(packageName)

    private suspend fun readUsage() {
        usage.value = withContext(io) { UsageSnapshot(Usage.granted(app), Usage.read(app)) }
    }

    private fun build(apps: AppsState, use: UsageSnapshot, gone: Map<String, Long>, hidden: Set<String>, hideLocked: Boolean): LauncherState {
        // The filter is applied where the list is built, as Trebuchet applies HiddenAppsFilter in the loader: a hidden package is in
        // neither panel nor Recents (Recents is made from the ranked list below), only in [LauncherState.hidden].
        // A locked private space shows its header only, no app anywhere (PrivateProfileManager, see [LockedPrivate]).
        val (shown, hiddenEntries) = LockedPrivate.without(apps.apps, apps.profiles, { it.profile }).partition { HiddenAppsFilter.shouldShowApp(hidden, it.packageName) }
        val main = shown.filter { it.profile == ProfileKind.MAIN }
        val ranked = AppRanking.rank(main, Usage.foregroundByPackage(use.rows))
        val byPackage = ranked.groupBy { it.packageName }
        val recents = if (use.granted) {
            // At most 10, as Taskbar's recents default (its max_num_of_recents preference, read with the default "10" in
            // https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/util/U.java), after the filtering.
            Recents.build(use.rows, byPackage.keys, app.packageName, gone).mapNotNull { byPackage[it]?.first() }.take(MAX_RECENTS)
        } else {
            emptyList()
        }
        return LauncherState(
            loaded = apps.loaded,
            usageGranted = use.granted,
            // A locked private space the user hides while locked has no title and no tile (see [LockedPrivate.visible]).
            profiles = LockedPrivate.visible(apps.profiles, hideLocked),
            apps = ranked,
            others = AppRanking.az(shown.filter { it.profile != ProfileKind.MAIN }),
            recents = recents,
            hidden = AppRanking.az(hiddenEntries)
        )
    }
}
