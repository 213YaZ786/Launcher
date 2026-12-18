package com.yaz.launcher.data.apps

import java.text.Collator
import java.util.Locale

/**
 * The order of the apps panel: the apps used in the last 7 days first, the longest in the foreground first
 * (UsageStats.totalTimeInForeground), then every other app from A to Z. Without usage access the map is empty and the
 * whole list is A to Z.
 *
 * Sources: the sort by time is Taskbar's "most_used" order, `us2.getTotalTimeInForeground()` against
 * `us1.getTotalTimeInForeground()`
 * (https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/ui/TaskbarController.java, l.855);
 * the A to Z order is Launcher3's LabelComparator (below), so "Écouter" stands with the Es and a name led by a symbol or an emoji
 * comes after the letters and digits.
 */
object AppRanking {

    /** Every app from A to Z. */
    fun <T : Listed> az(items: List<T>, locale: Locale = Locale.getDefault()): List<T> = items.sortedWith(labelOrder(locale))

    /**
     * [foregroundMs] is the time in the foreground per package over the last 7 days. An app with none, or a package
     * absent from the map, is "the rest". Ties in time fall back to A to Z.
     */
    fun <T : Listed> rank(items: List<T>, foregroundMs: Map<String, Long>, locale: Locale = Locale.getDefault()): List<T> {
        val byLabel = labelOrder<T>(locale)
        val (used, rest) = items.partition { (foregroundMs[it.packageName] ?: 0L) > 0L }
        val byTime = compareByDescending<T> { foregroundMs[it.packageName] ?: 0L }.then(byLabel)
        return used.sortedWith(byTime) + rest.sortedWith(byLabel)
    }

    /**
     * Labels as Launcher3's LabelComparator orders them; labels that compare equal fall to the package, activity and profile,
     * so the order never changes between two loads.
     */
    internal fun <T : Listed> labelOrder(locale: Locale): Comparator<T> {
        val labels = LabelComparator(locale)
        return Comparator<T> { a, b -> labels.compare(a.label, b.label) }
            .thenBy { it.packageName }
            .thenBy { it.className }
            .thenBy { it.userSerial }
    }
}

/**
 * Extension of [Collator] with special handling for digits. Used for comparing user visible labels: a title that does not start with a
 * linguistic letter or digit ("!Foo", an emoji) comes after those that do, then the title in the locale, the collator as the model sets
 * it (its default strength and decomposition; the model's `Collator.getInstance()` is the locale's, here the one given).
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/util/LabelComparator.java#compare)
 */
internal class LabelComparator(locale: Locale = Locale.getDefault()) : Comparator<String> {

    private val mCollator: Collator = Collator.getInstance(locale)

    override fun compare(titleA: String, titleB: String): Int {
        // Ensure that we de-prioritize any titles that don't start with a
        // linguistic letter or digit
        val aStartsWithLetter = titleA.isNotEmpty() && Character.isLetterOrDigit(titleA.codePointAt(0))
        val bStartsWithLetter = titleB.isNotEmpty() && Character.isLetterOrDigit(titleB.codePointAt(0))
        if (aStartsWithLetter && !bStartsWithLetter) {
            return -1
        } else if (!aStartsWithLetter && bStartsWithLetter) {
            return 1
        }

        // Order by the title in the current locale
        return mCollator.compare(titleA, titleB)
    }
}
