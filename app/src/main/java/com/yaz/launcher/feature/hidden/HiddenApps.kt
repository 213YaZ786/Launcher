package com.yaz.launcher.feature.hidden

// The list of the Hidden and protected apps page: every app A to Z with its two flags, as Trebuchet's LoadTrustComponentsTask builds it
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/LoadTrustComponentsTask.java#doInBackground).
// Differences: the model's own lists are the source (queryIntentActivities, getApplicationLabel and loadIcon are what the model has already
// read for each app), and the flags come from the hidden set the model keeps and the protected set of SettingsStore.
// not ported: the constructor and its AppFilter (in app/src/main/java/com/yaz/launcher/data/apps/LauncherModel.kt#build)
// not ported: onProgressUpdate and publishProgress (point 45)
// not ported: onPostExecute and Callback (point 45)
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.AppRanking
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.apps.Listed
import java.util.Locale

/** TrustComponent (lineage/trust/db/TrustComponent.java): an app, with whether it is hidden and whether it is protected. */
data class TrustComponent(val entry: AppEntry, val isHidden: Boolean, val isProtected: Boolean) : Listed {
    override val packageName: String get() = entry.packageName
    override val className: String get() = entry.className
    override val userSerial: Long get() = entry.userSerial
    override val label: String get() = entry.label

    /** TrustComponent.invertVisibility. */
    fun invertVisibility(): TrustComponent = copy(isHidden = !isHidden)

    /** TrustComponent.invertProtection. */
    fun invertProtection(): TrustComponent = copy(isProtected = !isProtected)
}

object LoadTrustComponentsTask {

    /**
     * doInBackground: every launcher app of every profile (the panels' apps, the other profiles' and the hidden ones), a component each with
     * `isPackageHidden` and `isPackageProtected`, then "Collections.sort(list, (a, b) -> a.getLabel().compareTo(b.getLabel()))", here the
     * model's LabelComparator order ([AppRanking.az]).
     */
    fun doInBackground(state: LauncherState, protectedApps: Set<String>, locale: Locale = Locale.getDefault()): List<TrustComponent> {
        val hiddenPackages = state.hidden.mapTo(HashSet()) { it.packageName }
        val list = ArrayList<TrustComponent>()
        for (app in state.apps + state.others + state.hidden) {
            val pkgName = app.packageName
            val isHidden = pkgName in hiddenPackages
            val isProtected = pkgName in protectedApps
            list.add(TrustComponent(app, isHidden, isProtected))
        }
        return AppRanking.az(list, locale)
    }
}
