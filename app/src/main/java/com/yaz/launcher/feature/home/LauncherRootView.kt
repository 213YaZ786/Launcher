package com.yaz.launcher.feature.home

// Ported from LineageOS's Launcher3 (Apache-2.0), the home's exclusion from the system's Back gesture. Requests.md point 21.
import android.graphics.Rect
import android.view.View

// not ported: handleSystemWindowInsets (the insets are Compose's WindowInsets here)
// not ported: setForceHideBackArrow's caller, the recents activity (one activity here: the flag stays false)
// not ported: getSysUiScrim (the scrim under the bars is the app's own HomeSystemBars)
// not ported: onViewAdded (no child views to inset)
// not ported: dispatchInsets (no InsettableFrameLayout children)
// not ported: onWindowFocusChanged and onWindowVisibilityChanged (no WindowStateListener)

/**
 * LauncherRootView, the part that keeps the system's Back gesture off the home: [view] is the window's decor view. The exclusion rect is the whole
 * view, as a home may exclude its whole window (DisplayContent.needsGestureExclusionRestrictions is false for ACTIVITY_TYPE_HOME, so the 200 dp
 * limit of other windows does not apply,
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/services/core/java/com/android/server/wm/DisplayContent.java#needsGestureExclusionRestrictions).
 */
class LauncherRootView(private val view: View) {

    private var mDisallowBackGesture = false
    private var mForceHideBackArrow = false
    private val SYSTEM_GESTURE_EXCLUSION_RECT = listOf(Rect())

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/LauncherRootView.java#onLayout
    fun onLayout(l: Int, t: Int, r: Int, b: Int) {
        SYSTEM_GESTURE_EXCLUSION_RECT[0].set(l, t, r, b)
        setDisallowBackGesture(mDisallowBackGesture)
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/LauncherRootView.java#setForceHideBackArrow
    fun setForceHideBackArrow(forceHideBackArrow: Boolean) {
        mForceHideBackArrow = forceHideBackArrow
        setDisallowBackGesture(mDisallowBackGesture)
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/LauncherRootView.java#setDisallowBackGesture
    // not ported: SEPARATE_RECENTS_ACTIVITY's early return (the flag is for the model's own recents activity)
    fun setDisallowBackGesture(disallowBackGesture: Boolean) {
        mDisallowBackGesture = disallowBackGesture
        view.systemGestureExclusionRects = if (mForceHideBackArrow || mDisallowBackGesture) SYSTEM_GESTURE_EXCLUSION_RECT else emptyList()
    }
}

/**
 * Launcher.updateDisallowBack: the Back gesture is disallowed while the state is NORMAL ([isNormal]: no panel open) and no floating view is open
 * ([noOpenView]: no menu, AbstractFloatingView.getTopOpenView(this) == null).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/Launcher.java#updateDisallowBack
 * not ported: isSplitSelectionActive (no split selection), the desktop windowing early return (no desktop windowing mode here)
 */
fun updateDisallowBack(rv: LauncherRootView?, isNormal: Boolean, noOpenView: Boolean) {
    if (rv != null) {
        val disableBack = isNormal && noOpenView
        rv.setDisallowBackGesture(disableBack)
    }
}
