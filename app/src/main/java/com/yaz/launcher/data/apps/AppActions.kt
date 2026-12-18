package com.yaz.launcher.data.apps

import android.app.Activity
import android.app.ActivityOptions
import android.app.WallpaperManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.util.ArrayMap
import android.view.Display
import android.view.View
import android.widget.Toast
import com.yaz.launcher.R

/**
 * The tapped cell of a launch: the screen's host [view], the cell's [cell] bounds on the screen and its [icon]'s bounds in the window's pixels. They are
 * the `v` and the icon's `bounds` that ActivityContext.getActivityLaunchOptions reads (a BubbleTextView and its icon drawable)
 * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#L486-L507).
 */
class LaunchSource(val view: View, val cell: Rect, val icon: Rect)

/**
 * What a tap or a long press on an app does: start it, open its App info, uninstall it. Each answers whether Android
 * accepted, and none throws: a refusal is the caller's to show.
 */
object AppActions {

    /**
     * Starts the launcher activity of an app, in its own profile for a work or private app. LauncherApps.startMainActivity,
     * as Trebuchet's ActivityContext.startActivitySafely calls it for another user
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java),
     * with the exceptions Taskbar catches around it
     * (https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/util/U.java, l.581).
     */
    fun launch(context: Context, component: ComponentName, user: UserHandle, sourceBounds: Rect? = null, options: Bundle? = null): Boolean =
        guarded { context.getSystemService(LauncherApps::class.java).startMainActivity(component, user, sourceBounds, options) }

    /**
     * ActivityContext.getActivityLaunchOptions
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#L486-L507):
     * the launch grows out of the icon, "Launch from center of icon, not entire view": ActivityOptions.makeClipRevealAnimation with the icon's
     * left, top, width and height in [v], and the launch display. Here [v] is the screen's host view and the icon's bounds come from [source],
     * in the window's pixels, so the view's own place in the window is taken off. Trebuchet's allowBGLaunch is for pending intents: left out.
     */
    fun getActivityLaunchOptions(v: View, source: LaunchSource): ActivityOptions {
        val inWindow = IntArray(2).also { v.getLocationInWindow(it) }
        val bounds = source.icon
        val left = bounds.left - inWindow[0]
        val top = bounds.top - inWindow[1]
        val width = bounds.width()
        val height = bounds.height()
        val options = ActivityOptions.makeClipRevealAnimation(v, left, top, width, height)
        options.launchDisplayId = if (v.display != null) v.display.displayId else Display.DEFAULT_DISPLAY
        return options
    }

    /**
     * ActivityContext.startActivitySafely
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/ActivityContext.java#L416-L466):
     * the options of the tapped cell, "intent.setSourceBounds(Utilities.getViewBounds(v))" (the cell on the screen), and the start in the app's
     * own profile (LauncherApps.startMainActivity); on a refusal "Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT)".
     * Answers whether Android accepted; without a [source] (no cell) the app starts without animation.
     */
    fun startActivitySafely(context: Context, component: ComponentName, user: UserHandle, source: LaunchSource?): Boolean {
        val options = source?.let { getActivityLaunchOptions(it.view, it) }
        // intent.setSourceBounds(Utilities.getViewBounds(v)): the cell's bounds on the screen.
        val started = launch(context, component, user, source?.cell, options?.toBundle())
        if (!started) {
            Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        }
        return started
    }

    /**
     * ItemClickHandler.handleDisabledItemClicked
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/touch/ItemClickHandler.java#L278-L310):
     * true when the tap on a disabled app is handled here and nothing is started. An app disabled only because it is suspended or its profile
     * is paused is started anyway: "Framework will tell the user why the app is suspended." Any other disabled app gets the generic message
     * (Trebuchet's shortcut-specific messages are for shortcuts, left out).
     */
    fun handleDisabledItemClicked(entry: AppEntry, context: Context): Boolean {
        val disabledFlags = entry.runtimeStatusFlags and AppEntry.FLAG_DISABLED_MASK
        if ((disabledFlags and AppEntry.FLAG_DISABLED_SUSPENDED.inv() and AppEntry.FLAG_DISABLED_QUIET_USER.inv()) == 0) {
            // If the app is only disabled because of the above flags, launch activity anyway.
            return false
        } else {
            // Otherwise just use a generic error message.
            Toast.makeText(context, R.string.activity_not_available, Toast.LENGTH_SHORT).show()
            return true
        }
    }

    // SystemShortcut.AppInfo.onClick, named appInfo here: "Rect sourceBounds = Utilities.getViewBounds(view)" (the cell [source] on the screen) and the
    // activity options of that view ([getActivityLaunchOptions]), then PackageManagerHelper.startDetailsActivityForInfo. Differences: the view is the
    // app's cell, not the menu row (the menu is a dialog window, the launch grows out of the cell in the screen's window); options.onEndCallback and
    // its dismissTaskMenuView (the menu closes at once here) and the stats log are left out.
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/popup/SystemShortcut.java#AppInfo)
    // not ported: createAccessibilityAction and SplitAccessibilityInfo (overview's split-screen a11y; the menu row has its own label)
    // not ported: onClick (it is appInfo, below)
    fun appInfo(context: Context, component: ComponentName, user: UserHandle, source: LaunchSource?): Boolean {
        val sourceBounds = source?.cell
        val options = source?.let { getActivityLaunchOptions(it.view, it) }
        return startDetailsActivityForInfo(context, component, user, sourceBounds, options?.toBundle())
    }

    // PackageManagerHelper.startDetailsActivityForInfo, for an app: Android's App info of the component (where Force stop is),
    // LauncherApps.startAppDetailsActivity; a SecurityException or ActivityNotFoundException shows "Toast.makeText(context, R.string.activity_not_found,
    // Toast.LENGTH_SHORT)". Answers whether Android accepted. The install session branch (FLAG_INSTALL_SESSION_ACTIVE) is left out: no install sessions here.
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/util/PackageManagerHelper.java#startDetailsActivityForInfo)
    // not ported: getAppInstallerPackage, getAppLaunchIntent, getAppLaunchInfo (nothing here asks them)
    // not ported: isLauncherAppTarget, supportsMultiInstance, isSameAppForMultiInstance (multi-instance split screen is the system's)
    // not ported: hasShortcutsPermission (AppShortcuts.hasHostPermission has it), getLoadingProgress (no downloading icons)
    private fun startDetailsActivityForInfo(context: Context, componentName: ComponentName, user: UserHandle, sourceBounds: Rect?, opts: Bundle?): Boolean = try {
        context.getSystemService(LauncherApps::class.java).startAppDetailsActivity(componentName, user, sourceBounds, opts)
        true
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        false
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        false
    } catch (_: IllegalStateException) {
        // Not in the original: the exception this app's guarded() has always caught (a profile that is not running), shown the same way.
        Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        false
    }

    // SecondaryDropTarget's CACHE_EXPIRE_TIMEOUT and mUninstallDisabledCache: the restrictions of a user are asked once, then kept for 5 seconds
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/SecondaryDropTarget.java#getButtonType).
    // not ported: onAlarm (the cache holds the time it ends and is emptied by the next call after it: an Alarm on a handler would be a timer left running)
    // not ported: onAttachedToWindow and onDetachedFromWindow (they only move the alarm)
    // not ported: onFinishInflate and setupUi (the drop target's drawable and text; the menu entry has its own)
    // setupItemInfo and supportsAccessibilityDrop ask getButtonType from HomeActions (feature/home/HomeParts.kt: the menu's frame, TalkBack's Uninstall)
    // not ported: supportsDrop (no drag and drop)
    // not ported: getAccessibilityAction (a drop target's action id)
    private const val CACHE_EXPIRE_TIMEOUT = 5000L
    private val mUninstallDisabledCache = ArrayMap<UserHandle, Boolean>(1)
    private var mCacheExpiresAt = 0L

    // SecondaryDropTarget's button types: nothing to offer, or Uninstall (RECONFIGURE and DISMISS_PREDICTION are for widgets and predicted items).
    const val INVALID = -1
    const val UNINSTALL = 1

    /**
     * SecondaryDropTarget.getButtonType, the branch of an app (an AppEntry is no widget and no predicted item): INVALID when the user's restrictions
     * (UserManager.getUserRestrictions) have DISALLOW_APPS_CONTROL or DISALLOW_UNINSTALL_APPS, when [info] is in the private space, when it is a
     * system app, or when it has no uninstall target ([getUninstallTarget]); else UNINSTALL. Binder calls: off the main thread.
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/SecondaryDropTarget.java#getButtonType)
     */
    fun getButtonType(context: Context, info: AppEntry): Int {
        var uninstallDisabled: Boolean?
        synchronized(mUninstallDisabledCache) {
            // Cancel any pending alarm and set cache expiry after some time
            val now = SystemClock.uptimeMillis()
            if (now >= mCacheExpiresAt) mUninstallDisabledCache.clear()
            mCacheExpiresAt = now + CACHE_EXPIRE_TIMEOUT
            uninstallDisabled = mUninstallDisabledCache[info.user]
            if (uninstallDisabled == null) {
                val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
                val restrictions = userManager.getUserRestrictions(info.user)
                uninstallDisabled = restrictions.getBoolean(UserManager.DISALLOW_APPS_CONTROL, false) ||
                    restrictions.getBoolean(UserManager.DISALLOW_UNINSTALL_APPS, false)
                mUninstallDisabledCache[info.user] = uninstallDisabled
            }
        }
        return getButtonType(info, uninstallDisabled == true) { getUninstallTarget(context, info) }
    }

    /** The rest of [getButtonType] once the user's restrictions are known; [uninstallTarget] is asked last, as the original does. */
    internal fun getButtonType(info: AppEntry, uninstallDisabled: Boolean, uninstallTarget: () -> ComponentName?): Int {
        if (uninstallDisabled) {
            return INVALID
        }
        if (info.profile == ProfileKind.PRIVATE) {
            return INVALID
        }
        if ((info.runtimeStatusFlags and AppEntry.FLAG_SYSTEM_MASK) != 0 &&
            (info.runtimeStatusFlags and AppEntry.FLAG_SYSTEM_NO) == 0
        ) {
            return INVALID
        }
        if (uninstallTarget() == null) {
            return INVALID
        }
        return UNINSTALL
    }

    /**
     * SecondaryDropTarget.getUninstallTarget: the component that should be uninstalled, or null: the app's launch intent resolved in its user
     * (LauncherApps.resolveActivity), kept only if its application is not a system one. Every entry here is an ITEM_TYPE_APPLICATION.
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/SecondaryDropTarget.java#getUninstallTarget)
     */
    fun getUninstallTarget(context: Context, item: AppEntry): ComponentName? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(item.packageName, item.className))
        val user = item.user
        val info = context.getSystemService(LauncherApps::class.java).resolveActivity(intent, user)
        if (info != null && (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0) {
            return info.componentName
        }
        return null
    }

    /**
     * Asks Android to uninstall the app, which shows its own confirmation. ACTION_DELETE on the package, the user as
     * an extra and the flags 0x10800000 (new task, not in recents), as SecondaryDropTarget.performUninstall builds it
     * from the string delete_package_intent
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/SecondaryDropTarget.java
     * and res/values/config.xml). Needs REQUEST_DELETE_PACKAGES, which the manifest holds.
     */
    fun uninstall(context: Context, component: ComponentName, user: UserHandle): Boolean {
        val started = guarded {
            val intent = Intent(Intent.ACTION_DELETE)
                .setData(Uri.fromParts("package", component.packageName, component.className))
                .putExtra(Intent.EXTRA_USER, user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            context.startActivity(intent)
        }
        // ActivityContext.startActivitySafely: a start that fails shows "Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT)".
        if (!started) Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        return started
    }

    /**
     * Pauses (work profile) or locks (private space) a profile, or brings it back: UserManager.requestQuietModeEnabled, which only the
     * default home app may call. UserProfileManager.setQuietModeSafely: on a SecurityException (this app is not the home app) it asks for the
     * home role ([assignDefaultHomeRole]). The answer tells the cases apart (Trebuchet's method returns nothing): true when Android took the
     * request, false when it refused (requestQuietModeEnabled answers false when a credential is needed first), null on the SecurityException
     * (not the home app).
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/UserProfileManager.java#setQuietModeSafely).
     * Blocking: the caller runs it off the main thread, where Trebuchet posts it to UI_HELPER_EXECUTOR.
     */
    fun setQuietModeSafely(context: Context, userHandle: UserHandle, enable: Boolean): Boolean? = try {
        context.getSystemService(UserManager::class.java).requestQuietModeEnabled(enable, userHandle)
    } catch (_: SecurityException) {
        assignDefaultHomeRole(context)
        null
    } catch (_: IllegalStateException) {
        false
    } catch (_: NullPointerException) {
        false
    }

    /** LauncherConstants.ActivityCodes.REQUEST_HOME_ROLE, the code of the home role's request. */
    const val REQUEST_HOME_ROLE = 1010

    private var homeRoleRequests = 0

    // Launcher.onActivityResult hands the result to handleActivityResult, whose REQUEST_HOME_ROLE branch is "if (resultCode != RESULT_OK)" the toast
    // set_default_home_app with the app's name, LENGTH_LONG; the request's other results end there.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#L1026-L1030
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#L900-L923
    // not ported: handleActivityResult (its REQUEST_HOME_ROLE branch is onActivityResult here; its mPendingActivityResult waits for the workspace to
    // load, and the widget, shortcut and pending drop requests after it, none here)
    // not ported: send (a name of the pending request's path, none here)
    fun onActivityResult(context: Context, requestCode: Int, resultCode: Int) {
        if (requestCode == REQUEST_HOME_ROLE) {
            if (resultCode != Activity.RESULT_OK) {
                Toast.makeText(context, context.getString(R.string.set_default_home_app, context.getString(R.string.app_name)), Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Starts the consent screen that makes this launcher the home app: when the role is available and not held, RoleManager.createRequestRoleIntent
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/quickstep/src/com/android/launcher3/uioverrides/SystemApiWrapper.kt#assignDefaultHomeRole).
     * Started for a result from the activity (its ActivityResultRegistry, on the main thread), the result going to [onActivityResult] with
     * REQUEST_HOME_ROLE, as Launcher.startActivityForResult does; a refusal shows the toast. A [context] that is no activity starts it with no result.
     * Trebuchet's ProxyActivityStarter and its PendingIntent's toast are left out.
     */
    fun assignDefaultHomeRole(context: Context) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME) && !roleManager.isRoleHeld(RoleManager.ROLE_HOME)) {
            val roleRequestIntent = roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            val activity = context as? ComponentActivity
            if (activity == null) {
                runCatching { context.startActivity(roleRequestIntent) }
                return
            }
            activity.runOnUiThread {
                val key = "home_role_" + homeRoleRequests++
                var launcher: ActivityResultLauncher<Intent>? = null
                launcher = activity.activityResultRegistry.register(key, ActivityResultContracts.StartActivityForResult()) { result ->
                    launcher?.unregister()
                    onActivityResult(activity, REQUEST_HOME_ROLE, result.resultCode)
                }
                runCatching { launcher.launch(roleRequestIntent) }.onFailure { launcher.unregister() }
            }
        }
    }

    /**
     * The intent sender that opens the private space's settings: LauncherApps.getPrivateSpaceSettingsIntent, null when there is none
     * (Android before 16, where the SDK records it since API 36, or no private space)
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/quickstep/src/com/android/launcher3/uioverrides/SystemApiWrapper.kt#getPrivateSpaceSettingsIntent).
     * Trebuchet wraps it in a ProxyActivityStarter intent and tests the allowPrivateProfile and enablePrivateSpace flags: the call itself
     * answers null (or refuses) without them.
     */
    fun getPrivateSpaceSettingsIntent(context: Context): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return runCatching { context.getSystemService(LauncherApps::class.java)?.privateSpaceSettingsIntent }.getOrNull()
    }

    /**
     * The intent sender that opens the app market in the private space [user]: LauncherApps.getAppMarketActivityIntent, null when there is none
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/quickstep/src/com/android/launcher3/uioverrides/SystemApiWrapper.kt#getAppMarketActivityIntent).
     * PrivateProfileManager.initializeInBackgroundThread asks it with BuildConfig.APPLICATION_ID, the launcher's own package.
     */
    fun getAppMarketActivityIntent(context: Context, packageName: String, user: UserHandle): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
        return runCatching { context.getSystemService(LauncherApps::class.java)?.getAppMarketActivityIntent(packageName, user) }.getOrNull()
    }

    /**
     * What a tap on the private space's settings gear does: PrivateSpaceSettingsButton.onClick starts the settings intent through
     * startActivitySafely (the ProxyActivityStarter); here the intent sender is started with the options Trebuchet puts in its StartActivityParams,
     * ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED), from the activity [context]
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateSpaceSettingsButton.java#onClick).
     * Answers whether Android accepted; false too when there is no settings intent.
     */
    fun onClickPrivateSpaceSettings(context: Context): Boolean {
        val sender = getPrivateSpaceSettingsIntent(context)
        val started = sender != null && startIntentSender(context, sender)
        // startActivitySafely's toast of a start that fails (ActivityContext.startActivitySafely).
        if (!started) Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        return started
    }

    /**
     * The Install apps cell: the app market's intent sender of the private space [user], started as [onClickPrivateSpaceSettings] starts the gear's
     * (PrivateProfileManager.addPrivateSpaceInstallAppButton gives the button the intent of getAppMarketActivityIntent,
     * https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#addPrivateSpaceInstallAppButton).
     */
    fun onClickPrivateSpaceInstall(context: Context, user: UserHandle): Boolean {
        val sender = getAppMarketActivityIntent(context, context.packageName, user)
        val started = sender != null && startIntentSender(context, sender)
        // startActivitySafely's toast of a start that fails (ActivityContext.startActivitySafely).
        if (!started) Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        return started
    }

    // SystemShortcut.UNINSTALL_APP, SystemShortcut.AppMarketActivityIntent and SystemApiWrapper.getAppMarketActivityIntent, below.
    // not ported: AppMarketActivityIntent (in AppActions#updateInStore)
    // not ported: createAccessibilityAction (platform: AccessibilityNodeInfo actions; TalkBack's actions are feature/home/HomeParts.kt#getSupportedActions)
    // not ported: hasHandlerForAction (platform: AccessibilityNodeInfo actions)
    // not ported: dismissTaskMenuView (platform: Quickstep's task menu)
    // not ported: iconAndContentDescriptionFor (in feature/home/AppsPanel.kt#rememberAppPopup)
    // not ported: iconAndLabelFor (in feature/home/AppsPanel.kt#rememberAppPopup)
    // not ported: onClick (in feature/home/AppsPanel.kt#rememberAppPopup)

    /**
     * The menu's "Update in Store": the installer's page of [packageName] in [user], the sender of LauncherApps.getAppMarketActivityIntent
     * ([getAppMarketActivityIntent]) started with the background start allowed, as SystemApiWrapper.getAppMarketActivityIntent builds it (the
     * StartActivityParams' options, requireActivityResult false: [startIntentSender]). [storeRoot] opens Store's root when there is no sender or it
     * fails. Answers whether something opened. The system answers null without the private space flags the model tests.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/SystemApiWrapper.kt#getAppMarketActivityIntent)
     */
    fun updateInStore(context: Context, packageName: String, user: UserHandle, storeRoot: () -> Boolean): Boolean =
        openAppMarket(getAppMarketActivityIntent(context, packageName, user), { startIntentSender(context, it) }, storeRoot)

    /** [updateInStore] once the sender is asked: started by [start], else [storeRoot]. */
    internal fun openAppMarket(sender: IntentSender?, start: (IntentSender) -> Boolean, storeRoot: () -> Boolean): Boolean {
        if (sender != null && start(sender)) return true
        return storeRoot()
    }

    /**
     * SystemShortcut.UNINSTALL_APP, the factory of the menu's Uninstall row in the private space: null unless [item] is a private space app
     * (`UserCache.getUserInfo(itemInfo.user).isPrivate()`) with an uninstall target ([getUninstallTarget], null for a system app); else the
     * component the row uninstalls. The row's label is uninstall_private_system_shortcut_label, "Uninstall". Binder call: the model asks it in
     * the long press's frame, on the main thread.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/SystemShortcut.java#UNINSTALL_APP)
     */
    @Suppress("FunctionName")
    fun UNINSTALL_APP(context: Context, item: AppEntry): ComponentName? {
        if (item.profile != ProfileKind.PRIVATE) {
            // If app is not Private Space app.
            return null
        }
        // If component name is null, don't show uninstall shortcut. System apps will have component name as null.
        return getUninstallTarget(context, item)
    }

    /**
     * Utilities.allowBGLaunch, "Utility method to allow background activity launch for the provided activity options"
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Utilities.java#allowBGLaunch):
     * Trebuchet's MODE_BACKGROUND_ACTIVITY_START_ALLOWED from Android 14 (ATLEAST_U) to Android 15. From Android 16 that mode is deprecated for
     * MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE, "background activity start privileges only when the app has a visible window"
     * (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.1/core/java/android/app/ActivityOptions.java#L120-L167), set
     * there instead. Every launch through it leaves the home activity while it is shown, so nothing is lost.
     */
    @Suppress("DEPRECATION")
    fun allowBGLaunch(options: ActivityOptions): ActivityOptions {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        return options
    }

    // SystemApiWrapper's StartActivityParams: no result wanted (requireActivityResult = false), the options that let the sender start in the background
    // (allowBGLaunch's).
    private fun startIntentSender(context: Context, sender: IntentSender): Boolean = try {
        val options = allowBGLaunch(ActivityOptions.makeBasic())
        context.startIntentSender(sender, null, 0, 0, 0, options.toBundle())
        true
    } catch (_: IntentSender.SendIntentException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        false
    } catch (_: ActivityNotFoundException) {
        false
    }

    /**
     * Opens the wallpaper picker (the menu of a long press on the wallpaper): ACTION_SET_WALLPAPER with the launch source and the flavour
     * Trebuchet gives the picker, started safely, and not started at all when the user may not set a wallpaper
     * (WallpaperManager.isSetWallpaperAllowed). OptionsPopupView.startWallpaperPicker and its getOptions check
     * (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/views/OptionsPopupView.java).
     * Answers whether Android accepted. A refusal says so as startWallpaperPicker does: "if (!Utilities.isWallpaperAllowed(launcher))" the toast
     * msg_disabled_by_admin, LENGTH_SHORT, and nothing starts; a start that fails shows ActivityContext.startActivitySafely's activity_not_found.
     * not ported: StringCache.disabledByAdminMessage (a message the model's cloud sets: none here)
     */
    fun openWallpaper(context: Context): Boolean {
        if (!context.getSystemService(WallpaperManager::class.java).isSetWallpaperAllowed) {
            Toast.makeText(context, R.string.msg_disabled_by_admin, Toast.LENGTH_SHORT).show()
            return false
        }
        val started = guarded {
            val intent = Intent(Intent.ACTION_SET_WALLPAPER)
                .putExtra("com.android.wallpaper.LAUNCH_SOURCE", "app_launched_launcher")
                .putExtra("com.android.launcher3.WALLPAPER_FLAVOR", "focus_wallpaper")
            // Trebuchet sets the picker's package (R.string.wallpaper_picker_package) so Android shows no chooser. Without such a config,
            // the system app which handles ACTION_SET_WALLPAPER is the picker: the first of the system activities answering the intent
            // (PackageManager.queryIntentActivities with MATCH_SYSTEM_ONLY | MATCH_DEFAULT_ONLY,
            // https://developer.android.com/reference/android/content/pm/PackageManager#queryIntentActivities(android.content.Intent,%20android.content.pm.PackageManager.ResolveInfoFlags)).
            // None found: the intent starts as it is.
            // The ResolveInfoFlags form is API 33 (PackageManager's documented pair): the int form below it on Android 12 and 12L.
            val matchFlags = PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
            val picker = (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(matchFlags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.queryIntentActivities(intent, matchFlags)
                }
                ).firstOrNull()?.activityInfo?.packageName
            if (picker != null) intent.setPackage(picker)
            context.startActivity(intent)
        }
        if (!started) Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        return started
    }

    private inline fun guarded(action: () -> Unit): Boolean = try {
        action()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        false
    } catch (_: NullPointerException) {
        false
    }
}
