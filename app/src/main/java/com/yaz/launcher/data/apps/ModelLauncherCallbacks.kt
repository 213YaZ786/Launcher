package com.yaz.launcher.data.apps

import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.UserHandle

/**
 * What happened to some packages of a profile. SUSPEND and UNSUSPEND are PackageUpdatedTask's OP_SUSPEND and OP_UNSUSPEND, which only set or
 * clear FLAG_DISABLED_SUSPENDED on the packages' items
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/model/PackageUpdatedTask.java#L174-L179).
 */
enum class PackageOp { ADD, UPDATE, REMOVE, SUSPEND, UNSUSPEND }

/**
 * What ShortcutsChangedTask asks of the data model: BgDataModel.updateDeepShortcutCounts and the bind of its map
 * (taskController.bindDeepShortcuts), implemented by [LauncherModel].
 */
interface DeepShortcutData {
    fun updateDeepShortcutCounts(packageName: String?, user: UserHandle, shortcuts: List<ShortcutInfo>)
    fun bindDeepShortcuts()
}

/**
 * Handles changes due to shortcut manager updates (deep shortcut changes): the count of the package's deep shortcuts is replaced.
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/model/ShortcutsChangedTask.kt#execute)
 * not ported: the workspace items' branch (matchingWorkspaceItems, forAllWorkspaceItemInfos, getIntent, getPackage, itemType, ITEM_TYPE_DEEP_SHORTCUT,
 * ApplicationInfoWrapper, isInstalled, isArchived, restoreArchivedShortcuts, deepShortcutId, ShortcutRequest, forPackage, query, isPinned,
 * updateFromDeepShortcutInfo, getShortcutIcon, CacheableShortcutInfo, bindUpdatedWorkspaceItems, deleteAndBindComponentsRemoved, ofShortcutKeys,
 * ShortcutKey, ItemInfoMatcher, WorkspaceItemInfo, taskController, ModelUpdateTask, ModelTaskController, AllAppsList: platform, there is no
 * workspace and no item holds a deep shortcut here)
 */
class ShortcutsChangedTask(
    private val packageName: String,
    private val shortcuts: List<ShortcutInfo>,
    private val user: UserHandle,
    private val shouldUpdateIdMap: Boolean,
) {
    fun execute(dataModel: DeepShortcutData) {
        if (shouldUpdateIdMap) {
            // Update the deep shortcut map if the list of ids has changed for an activity.
            dataModel.updateDeepShortcutCounts(packageName, user, shortcuts)
            dataModel.bindDeepShortcuts()
        }
    }
}

/**
 * Android's callbacks for the packages of every profile, turned into [PackageOp]s for the list of apps.
 *
 * Ported from Trebuchet's ModelLauncherCallbacks, which does the same with its PackageUpdatedTask (OP_ADD, OP_UPDATE,
 * OP_REMOVE, OP_SUSPEND, OP_UNAVAILABLE, OP_UNSUSPEND)
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/model/ModelLauncherCallbacks.kt).
 * Left out: install sessions and incremental download progress (promise icons). Shortcut changes ([ShortcutsChangedTask]) renew the count of
 * each activity's deep shortcuts, which the menus read (the shortcuts themselves are read when a menu opens). Availability and a package coming back are an UPDATE: the package's activities are
 * asked again, and an unavailable package, which Android lists no more, leaves with that. Suspension only sets the disabled flag.
 */
class ModelLauncherCallbacks(
    private val onTask: (PackageOp, UserHandle, List<String>) -> Unit,
    private val taskExecutor: (ShortcutsChangedTask) -> Unit = {}
) : LauncherApps.Callback() {

    /**
     * The shortcuts of a package changed while a screen is in front: its activities' deep shortcut counts are read again
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/model/ModelLauncherCallbacks.kt#onShortcutsChanged).
     */
    override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
        taskExecutor(ShortcutsChangedTask(packageName, shortcuts, user, true))
    }

    override fun onPackageAdded(packageName: String, user: UserHandle) {
        onTask(PackageOp.ADD, user, listOf(packageName))
    }

    override fun onPackageChanged(packageName: String, user: UserHandle) {
        onTask(PackageOp.UPDATE, user, listOf(packageName))
    }

    override fun onPackageRemoved(packageName: String, user: UserHandle) {
        onTask(PackageOp.REMOVE, user, listOf(packageName))
    }

    override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
        onTask(PackageOp.UPDATE, user, packageNames.toList())
    }

    override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
        // A package being replaced comes back at once: only a real loss counts.
        if (!replacing) onTask(PackageOp.UPDATE, user, packageNames.toList())
    }

    override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) {
        onTask(PackageOp.SUSPEND, user, packageNames.toList())
    }

    override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) {
        onTask(PackageOp.UNSUSPEND, user, packageNames.toList())
    }
}
