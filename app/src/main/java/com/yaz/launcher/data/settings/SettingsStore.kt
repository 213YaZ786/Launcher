package com.yaz.launcher.data.settings

// Ported from Store (YAZ/Store at HEAD, data/settings/SettingsStore.kt), itself from Files and Calculator (https://github.com/213YaZ786/Calculator, data/settings/SettingsStore.kt),
// cut to the settings the look and the update kit need: Store's background check and Wi-Fi switch belong to its installer.
import android.content.Context
import com.yaz.launcher.core.common.writeTextAtomically
import com.yaz.launcher.core.update.UpdateMode
import com.yaz.launcher.ui.component.OneHandedMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The shape of every app icon: the five the Pixel Launcher offers since Android 16 QPR2, named as androidx's MaterialShapes names them
 * (https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MaterialShapes.kt:
 * Circle, Square, Cookie4Sided, Cookie7Sided, Arch).
 */
@Serializable
enum class IconShape { CIRCLE, SQUARE, COOKIE_4, COOKIE_7, ARCH }

/**
 * An activity the user put in the head of the Apps panel: its component and its profile ([userSerial], UserManager's serial number,
 * 0 for the owner) with the label it had when it was added. The idea is sdex/ActivityManager's pinned shortcut (shortcut/ShortcutManager.kt,
 * https://github.com/sdex/ActivityManager/blob/main/app/src/main/java/com/sdex/activityrunner/shortcut/ShortcutManager.kt: a name and the
 * activity's intent), kept here in the settings instead of a launcher shortcut.
 */
@Serializable
data class PinnedActivity(val packageName: String, val className: String, val userSerial: Long, val label: String)

/**
 * What a swipe opens: the Apps panel, Recents, or nothing. One row per gesture with a list of actions is Kvaesitso's gesture settings
 * (https://github.com/MM2-0/Kvaesitso/blob/main/core/preferences/src/main/java/de/mm20/launcher2/preferences/ui/GestureSettings.kt and
 * app/ui/src/main/java/de/mm20/launcher2/ui/settings/gestures/GestureSettingsScreen.kt, GPL-3.0: the model and the idea only); unlike there, a
 * panel sits on one gesture only.
 */
@Serializable
enum class PanelKind { APPS, RECENTS, NONE }

/**
 * What a swipe down on the home screen does: opens the notification shade (the Pixel Launcher's gesture; Olauncher's swipe down does the same,
 * https://github.com/tanujnotes/Olauncher/blob/master/app/src/main/java/app/olauncher/helper/Utils.kt, expandNotificationDrawer) or nothing.
 */
@Serializable
enum class SwipeDown { NOTIFICATIONS, NOTHING }

/** Which calendar the header shows: Hijri, Gregorian or both (the Gregorian line first). */
@Serializable
enum class DateMode { HIJRI, GREGORIAN, BOTH }

/** The three swipes that open a panel: it comes in from the edge the swipe starts at (a swipe left brings it in from the right). */
enum class Swipe { LEFT, RIGHT, UP }

// The model's two states named as PortraitStatesTouchController names them, getTargetState's NORMAL (the home, here Nothing) and ALL_APPS (Apps).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState
private val NORMAL = PanelKind.NONE
private val ALL_APPS = PanelKind.APPS

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /**
     * How strongly the screen is dimmed behind the panels, in percent (0 to 100). 54, SystemUI's TRANSPARENT_BOUNCER_SCRIM_ALPHA 0.54, the shade's
     * default scrim alpha with blur
     * (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimController.java).
     */
    val panelOpacity: Int = 54,
    /** How visible the two tabs on the screen edges are, in percent (0 to 100); 30 is a fill of white at 6 % and a rim at 15 %. */
    val edgeTabs: Int = 30,
    /** The shape app icons are drawn in. */
    val iconShape: IconShape = IconShape.CIRCLE,
    /** App icons with a monochrome layer drawn in the theme's colours (Material You themed icons). */
    val themedIcons: Boolean = false,
    /** True black instead of dark grey in dark mode. */
    val pureBlack: Boolean = false,
    /** Zones and floating controls in liquid glass, over a soft light in the wallpaper's colours. */
    val glass: Boolean = true,
    /** Multiplier on every text style, one of the steps in ui.theme.TEXT_SCALES. */
    val textScale: Float = 1f,
    /** The setup guide was done or skipped: it is never shown again. */
    val setupDone: Boolean = false,
    /** What the app does when a newer release is out (the update kit); Store, when present, does it instead. */
    val updates: UpdateMode = UpdateMode.INSTALL,
    /** The activities pinned at the head of the Apps panel, in the order they were added. */
    val pinned: List<PinnedActivity> = emptyList(),
    /** What a swipe left, a swipe right and a swipe up open. */
    val swipeLeft: PanelKind = PanelKind.APPS,
    val swipeRight: PanelKind = PanelKind.NONE,
    val swipeUp: PanelKind = PanelKind.RECENTS,
    /** What a swipe down on the home screen does. */
    val swipeDown: SwipeDown = SwipeDown.NOTIFICATIONS,
    /** The status bar hidden on the home screen: the panels' header replaces it (the Settings and the guide screens show it again). */
    val hideStatusBar: Boolean = true,
    /** The date in the panels' header. */
    val dateMode: DateMode = DateMode.BOTH,
    /**
     * Whether the home turns with the phone: the model's pref_allowRotation
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_allowRotation),
     * persistent, its defaultValue RotationHelper.getAllowRotationDefaultValue. Null while the user has not chosen: the default is read from the display
     * (off under 600 dp, on from it), so a phone that becomes a tablet follows it.
     */
    val allowRotation: Boolean? = null,
    /**
     * The app names under the icons of Apps and Recents: the model's pref_drawer_show_labels, persistent, its defaultValue true
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_drawer_show_labels).
     */
    val drawerShowLabels: Boolean = true,
    /** The panel header's gear on the left thumb's side (Dialer's leftHanded: buttons move, never a gesture or the text's direction). */
    val leftHanded: Boolean = false,
    /**
     * The packages the user protected: their start asks the lock screen first (TrustDatabaseHelper's protected flag, read by ItemClickHandler's
     * `db.isPackageProtected`), beside the hidden ones that HiddenApps keeps. Written off the main thread like every setting.
     */
    val protectedApps: Set<String> = emptySet()
) {
    /**
     * [leftHanded] as FlorisBoard's side: START for a left hand, END otherwise (Dialer's Settings.oneHandedMode).
     * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/data/settings/SettingsStore.kt#Settings
     * https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/ime/onehanded/OneHandedMode.kt#OneHandedMode
     */
    val oneHandedMode: OneHandedMode get() = if (leftHanded) OneHandedMode.START else OneHandedMode.END

    // One action per gesture, read by gesture: Kvaesitso's GestureSettings (swipeLeft, swipeRight, swipeUp, each its own action)
    // https://github.com/MM2-0/Kvaesitso/blob/main/core/preferences/src/main/java/de/mm20/launcher2/preferences/ui/GestureSettings.kt
    /** What [swipe] opens. */
    fun panelOf(swipe: Swipe): PanelKind = when (swipe) {
        Swipe.LEFT -> swipeLeft
        Swipe.RIGHT -> swipeRight
        Swipe.UP -> swipeUp
    }

    // Kvaesitso's setSwipeLeft, setSwipeRight, setSwipeUp (same file) each write one gesture and leave the others; here, by the user's choice
    // (2026-10-31), a panel sits on one gesture only, so the gesture that had it is left on nothing.
    /**
     * What [fromState]'s gesture takes when [kind] is asked: Apps (ALL_APPS) is never turned into Nothing (NORMAL), as the model's all apps is
     * never removed from the home; the rest is the asked kind.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState
     */
    fun getTargetState(fromState: PanelKind, kind: PanelKind): PanelKind {
        if (fromState == ALL_APPS && kind == NORMAL) {
            return fromState
        }
        return kind
    }

    /**
     * The list of supported panels of the gesture [launcher]: OptionsPopupView.getOptions always lists all apps, so the gesture holding Apps offers
     * Apps and Recents, never Nothing; the others offer every panel.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/views/OptionsPopupView.java#getOptions
     */
    fun getOptions(launcher: Swipe): ArrayList<PanelKind> {
        val options = ArrayList<PanelKind>()
        options.add(PanelKind.APPS)
        options.add(PanelKind.RECENTS)
        if (panelOf(launcher) != PanelKind.APPS) {
            options.add(PanelKind.NONE)
        }
        return options
    }

    /**
     * Whether [fromState]'s gesture is free for ALL_APPS: it holds NORMAL, nothing.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState
     */
    private fun shouldOpenAllApps(fromState: Swipe): Boolean {
        return panelOf(fromState) == NORMAL
    }

    /**
     * ALL_APPS put on a gesture when it has none: the swipe up if it shouldOpenAllApps (the model's own gesture), else the first free one,
     * [fromState] left out, else the swipe up whatever it holds.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/src/com/android/launcher3/uioverrides/touchcontrollers/PortraitStatesTouchController.java#getTargetState
     */
    fun getTargetState(fromState: Swipe?): Settings {
        if (Swipe.entries.any { panelOf(it) == ALL_APPS }) return this
        for (isDragTowardPositive in listOf(Swipe.UP, Swipe.LEFT, Swipe.RIGHT)) {
            if (isDragTowardPositive != fromState && shouldOpenAllApps(isDragTowardPositive)) {
                return withPanel(isDragTowardPositive, ALL_APPS)
            }
        }
        return withPanel(Swipe.UP, ALL_APPS)
    }

    /** [swipe] opens [kind]. */
    fun withPanel(swipe: Swipe, kind: PanelKind): Settings {
        val fromState = panelOf(swipe)
        val toState = getTargetState(fromState, kind)
        fun other(current: PanelKind) = if (toState != NORMAL && current == toState) NORMAL else current
        val placed = when (swipe) {
            Swipe.LEFT -> copy(swipeLeft = toState, swipeRight = other(swipeRight), swipeUp = other(swipeUp))
            Swipe.RIGHT -> copy(swipeRight = toState, swipeLeft = other(swipeLeft), swipeUp = other(swipeUp))
            Swipe.UP -> copy(swipeUp = toState, swipeLeft = other(swipeLeft), swipeRight = other(swipeRight))
        }
        if (Swipe.entries.any { placed.panelOf(it) == ALL_APPS }) return placed
        // ALL_APPS left [swipe] for Recents: it takes the gesture Recents left.
        val isDragTowardPositive = Swipe.entries.firstOrNull { fromState == ALL_APPS && it != swipe && panelOf(it) == toState }
        if (isDragTowardPositive != null) return placed.withPanel(isDragTowardPositive, ALL_APPS)
        return placed.getTargetState(swipe)
    }
}

/** Small preference file, plain JSON written atomically, like the other apps. */
class SettingsStore(context: Context) {

    private val file = File(context.filesDir, "settings.json")
    // kotlinx.serialization's Json builder: ignoreUnknownKeys skips a key this version does not know; coerceInputValues treats an invalid value (null for
    // a non-null property, an unknown enum member) as missing, so the field takes its default and the other fields are kept
    // (https://github.com/Kotlin/kotlinx.serialization/blob/master/formats/json/commonMain/src/kotlinx/serialization/json/Json.kt#coerceInputValues).
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; prettyPrint = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val current: Settings get() = _settings.value

    // The writer's queue: Channel.CONFLATED "creates a buffer for a single element and automatically changes the buffer overflow strategy to
    // DROP_OLDEST", the recipe of its example (a channel of the latest mouse position): a signal waiting is replaced, never piled up. One coroutine on a
    // single-thread dispatcher (Dispatchers.IO.limitedParallelism(1)) takes the signals and commits, so the file is never written on the main thread
    // (https://github.com/Kotlin/kotlinx.coroutines/blob/master/kotlinx-coroutines-core/common/src/channels/Channel.kt#CONFLATED).
    private val queue = Channel<Unit>(Channel.CONFLATED)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)).launch {
            for (signal in queue) {
                // The value held now is the latest, whatever order the signals came in.
                Editor(_settings.value).commit()
            }
        }
    }

    // Store's SettingsStore.load.
    private fun load(): Settings {
        if (!file.exists()) return Settings()
        return runCatching { json.decodeFromString<Settings>(file.readText()) }
            .getOrDefault(Settings()).getTargetState(null)
    }

    // Store's SettingsStore.update, with LauncherPrefs.put's way of writing. MutableStateFlow.update retries on a concurrent change: [transform] is pure.
    fun update(transform: (Settings) -> Settings) {
        var changed = false
        _settings.update { value ->
            val updates = transform(value)
            changed = updates != value
            updates
        }
        if (changed) put(_settings.value)
    }

    // LauncherPrefsImpl.put and prepareToPutValues: "Stores each of the values provided in SharedPreferences ... Internally, it uses apply, so the caller
    // cannot assume that the values that have been put are immediately available for use." The value is in memory at once ([update]); one Editor per
    // file (here the one settings file) applies it. SharedPreferences.apply queues the disk write on one thread, the latest values winning: the
    // Editor's apply signals the single-thread writer, and the writer commits the value held in memory when it runs.
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/LauncherPrefs.kt#put)
    // not ported: putSync (a synchronous commit: nothing here waits for the disk)
    // not ported: get, getInner, has, remove, removeSync, prepareToRemove (the flow is read, the settings are one value with defaults)
    // not ported: addListener and removeListener (the flow is collected), putValue (one file, one type), chooseSharedPreferences (one file)
    private fun put(itemsToValues: Settings): Unit = prepareToPutValues(itemsToValues).forEach { it.apply() }

    private fun prepareToPutValues(updates: Settings): List<Editor> = arrayListOf(Editor(updates))

    private inner class Editor(private val value: Settings) {
        /** Queues the write of the file; returns at once. */
        fun apply() {
            queue.trySend(Unit)
        }

        /** Writes the file atomically on the calling thread, which is the writer's. */
        fun commit() {
            runCatching { file.writeTextAtomically(json.encodeToString(value)) }
        }
    }
}
