package com.yaz.launcher.feature.home

// Ported from LineageOS's Launcher3 (Apache-2.0), the home's rotation. Requests.md point 20.
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_NOSENSOR
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
import android.util.DisplayMetrics
import android.util.DisplayMetrics.DENSITY_DEVICE_STABLE
import android.view.WindowManager

// not ported: setStateHandlerRequest (no launcher state handler asks for a rotation here)
// not ported: setCurrentTransitionRequest (no app transition asks for a rotation here)
// not ported: setCurrentStateRequest (no launcher state asks for a rotation here)
// not ported: isFixedLandscape (no fixed landscape mode)
// not ported: setFixedLandscape (no fixed landscape mode)
// not ported: forceAllowRotationForTesting (the tests give the setting itself)
// not ported: onDeviceProfileChanged (no device profile: onDisplayInfoChanged reads the display on each configuration change)
// not ported: setOrientationAsync (the request is made in place, on the main thread)
// not ported: deltaRotation (nothing here reads a rotation's delta)
// not ported: toString (a debug log line)

/**
 * RotationHelper: keeps the home upright on a phone unless the user allows rotation, turns freely on a tablet. [allowRotation] is the stored
 * preference ([com.yaz.launcher.data.settings.Settings.allowRotation]), null while the user has not chosen: its default is
 * [getAllowRotationDefaultValue]. The preference arrives by [onPrefChanged] from the settings flow, where LauncherPrefs calls its listener.
 */
class RotationHelper(private val mActivity: Activity, private val allowRotation: () -> Boolean?) {

    private var mIgnoreAutoRotateSettings = false
    private var mHomeRotationEnabled = false

    // This is used to defer setting rotation flags until the activity is being created
    private var mInitialized = false
    private var mDestroyed = false

    // Initialize mLastActivityFlags to a value not used by SCREEN_ORIENTATION flags
    private var mLastActivityFlags = -999

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#setIgnoreAutoRotateSettings
    private fun setIgnoreAutoRotateSettings(ignoreAutoRotateSettings: Boolean) {
        if (mDestroyed) return
        // On large devices we do not handle auto-rotate differently.
        mIgnoreAutoRotateSettings = ignoreAutoRotateSettings
        if (!mIgnoreAutoRotateSettings) {
            mHomeRotationEnabled = allowRotation() ?: getAllowRotationDefaultValue(mActivity)
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#onPrefChanged
    fun onPrefChanged() {
        if (mDestroyed || mIgnoreAutoRotateSettings) return
        val wasRotationEnabled = mHomeRotationEnabled
        mHomeRotationEnabled = allowRotation() ?: getAllowRotationDefaultValue(mActivity)
        if (mHomeRotationEnabled != wasRotationEnabled) {
            notifyChange()
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#onDisplayInfoChanged
    fun onDisplayInfoChanged() {
        onIgnoreAutoRotateChanged(isTablet(mActivity))
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#onIgnoreAutoRotateChanged
    private fun onIgnoreAutoRotateChanged(ignoreAutoRotateSettings: Boolean) {
        if (mDestroyed) return
        if (mIgnoreAutoRotateSettings != ignoreAutoRotateSettings) {
            setIgnoreAutoRotateSettings(ignoreAutoRotateSettings)
            notifyChange()
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#initialize
    fun initialize() {
        if (mInitialized) return
        mInitialized = true
        setIgnoreAutoRotateSettings(isTablet(mActivity))
        notifyChange()
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#destroy
    fun destroy() {
        if (mDestroyed) return
        mDestroyed = true
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#notifyChange
    private fun notifyChange() {
        if (!mInitialized || mDestroyed) {
            return
        }

        val activityFlags = if (mIgnoreAutoRotateSettings || mHomeRotationEnabled) {
            SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            // If auto rotation is off, allow rotation on the activity, in case the user is using
            // forced rotation.
            SCREEN_ORIENTATION_NOSENSOR
        }
        if (activityFlags != mLastActivityFlags) {
            mLastActivityFlags = activityFlags
            mActivity.requestedOrientation = activityFlags
        }
    }

    companion object {
        const val ALLOW_ROTATION_PREFERENCE_KEY = "pref_allowRotation"

        // WindowManagerProxy.MIN_TABLET_WIDTH, 600 dp: https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/window/WindowManagerProxy.java#L73
        const val MIN_TABLET_WIDTH = 600

        /**
         * Returns the default value of [ALLOW_ROTATION_PREFERENCE_KEY] preference
         * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/states/RotationHelper.java#getAllowRotationDefaultValue).
         * The config bool config_allowRotation is false in LineageOS's lineage_config.xml and is not a resource here. The display's size is the
         * window manager's maximum window bounds (DisplayController.Info.currentSize).
         */
        fun getAllowRotationDefaultValue(context: Context): Boolean {
            // If the device's pixel density was scaled (usually via settings for A11y), use the
            // original dimensions to determine if rotation is allowed of not.
            val originalSmallestWidth = dpiFromPx(smallestSide(context).toFloat(), DENSITY_DEVICE_STABLE)
            return originalSmallestWidth >= MIN_TABLET_WIDTH
        }

        /**
         * DisplayController.Info.isTablet, smallestSizeDp: the smallest side of the display at the current density against MIN_TABLET_WIDTH
         * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/DisplayController.java#isTablet).
         */
        fun isTablet(context: Context): Boolean =
            dpiFromPx(smallestSide(context).toFloat(), context.resources.configuration.densityDpi) >= MIN_TABLET_WIDTH

        private fun smallestSide(context: Context): Int {
            val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            return minOf(bounds.width(), bounds.height())
        }

        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Utilities.java#dpiFromPx
        fun dpiFromPx(size: Float, densityDpi: Int): Float {
            val densityRatio = densityDpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT
            return size / densityRatio
        }
    }
}
