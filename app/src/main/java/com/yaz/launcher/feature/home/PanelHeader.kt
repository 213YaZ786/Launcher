package com.yaz.launcher.feature.home

// The header drawn at the top of the screen while a panel is open or opening, in place of the status bar (the home screen hides it), laid out as
// SystemUI's expanded shade header (qs_header.xml's qs_header_constraint over combined_qs_header.xml), our items in its slots:
// - row 1, 48 dp at least (large_screen_shade_header_min_height): the clock at the start, one string with its seconds and its period in one
//   style, TextAutoSize on one line; the round glass Settings button at the end;
// - row 2, 48 dp at least: the date (VariableDateView: the long pattern when it fits, else the short), Gregorian, Hijri or both on two lines as
//   the setting says, the special Hijri day after them in tertiary; at the end shade_header_system_icons: the next alarm's icon, the phone's
//   mode (vibrate, silent or Do not disturb), the battery with its percent and, while charging, its time left beside it (MODE_ESTIMATE);
// - row 3, only when there are some: glass capsules, the missed calls and the unread messages.
// Its height never changes while it is shown: every row has its least height, and what it reads is read when the home starts, not when a panel
// opens (combined_qs_header.xml keeps its height constant "to avoid requestLayout calls on each frame").
// Taps, as SystemUI's ShadeHeaderController (clock.setOnClickListener { launchClockActivity() }, batteryIcon.setOnClickListener with
// ACTION_POWER_USAGE_SUMMARY) and Lawnchair's smartspace: the time and the alarm open the next alarm's showIntent, else the clock's alarms
// (launchClockActivity); the battery and the time left open the battery usage; the mode opens the sound settings (BottomBarViewModel.onSettingsClicked);
// the date lines open the calendar (BcSmartSpaceUtil.getOpenCalendarIntent). Each is sent as Lawnchair's setOnClickListener does (an Intent through
// startActivity, a PendingIntent through send with allowBGLaunch's options), inside runCatching. An Intent no activity answers (checked when the header
// appears) leaves its element without a tap and a ripple; a tap only counts while the header is [shown], with a haptic tick and a 48 dp target.
// Compared: SystemUI's shade header (clock at the start, battery at the end, https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/shade/ShadeHeaderController.kt),
// iOS (the battery pill with the percent inside, the Lock Screen's glanceables), Pixel Launcher (notification dots with counts); winner per piece:
// SystemUI's two-ended header, iOS's battery.
// The battery is drawn with Compose's Canvas (Modifier.drawBehind, https://developer.android.com/develop/ui/compose/graphics/draw/overview) after the look of
// iOS's pill and SystemUI's unified battery (BatteryMeterView with newStatusBarIcons: the percent inside the body, the estimate in a text after it,
// https://github.com/LineageOS/android_frameworks_base/blob/lineage-22.2/packages/SystemUI/src/com/android/systemui/battery/BatteryMeterView.java#updatePercentText);
// its colours are the theme's roles: outline and fill onSurface, primary while charging (the bolt too), tertiary in battery saver, error at 20 % or
// less. The number is drawn in two clipped layers at the fill's edge (a knockout), so it reads on the fill and on the empty part.
// The counts are the active notifications of the default phone and messages apps (data/notify, Trebuchet's DotInfo totals);
// the readers are data/glance. They read while the home is started (its window shown), so the header is whole before any panel opens; only the
// clock ticks with the header shown, and nothing runs once the home is stopped.
// Input: while no panel is open the header takes none at all. A Material Surface swallows the touches over it (it has an empty pointerInput), so
// while the header is not shown the glass capsules and the button are replaced by plain boxes of the same minimum size; the header is also drawn
// under the panels, which start under its measured height.
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.icu.util.Calendar
import android.icu.util.GregorianCalendar
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.glance.BatteryState
import com.yaz.launcher.data.glance.GlanceDate
import com.yaz.launcher.data.glance.PhoneMode
import com.yaz.launcher.data.glance.defaultDialerPackage
import com.yaz.launcher.data.glance.defaultSmsPackage
import com.yaz.launcher.data.glance.rememberBattery
import com.yaz.launcher.data.glance.rememberClock
import com.yaz.launcher.data.glance.rememberPhone
import com.yaz.launcher.data.notify.NotificationDots
import com.yaz.launcher.data.settings.DateMode
import com.yaz.launcher.ui.component.BoldIconButton
import com.yaz.launcher.ui.component.LocalLeftHanded
import com.yaz.launcher.ui.component.OneHandedMode
import com.yaz.launcher.ui.component.PageGutter
import com.yaz.launcher.ui.component.ReadableMinSize
import com.yaz.launcher.ui.component.ZoneSurface
import com.yaz.launcher.ui.component.LABEL_CONTRAST
import com.yaz.launcher.ui.component.SIGN_CONTRAST
import com.yaz.launcher.ui.component.readableOver
import com.yaz.launcher.ui.component.washedGround
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.theme.zone
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.icon.AppIcons
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ShadeHeaderController's DEFAULT_CLOCK_INTENT, the clock's alarms
// (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/shade/ShadeHeaderController.kt#launchClockActivity).
private val DEFAULT_CLOCK_INTENT = Intent(AlarmClock.ACTION_SHOW_ALARMS)

// The battery's tap in ShadeHeaderController (batteryIcon.setOnClickListener, ACTION_POWER_USAGE_SUMMARY, same file as above).
private val POWER_USAGE_INTENT = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)

// BottomBarViewModel.onSettingsClicked's intent, with its FLAG_ACTIVITY_REORDER_TO_FRONT
// (https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/volume/panel/component/bottombar/ui/viewmodel/BottomBarViewModel.kt#onSettingsClicked).
// SystemUI passes it to its ActivityStarter, which also dismisses the shade and the keyguard and logs the event: none of those exists in a third-party app.
private val SOUND_SETTINGS_INTENT = Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

// BcSmartSpaceUtil.getOpenCalendarIntent: the calendar's day view at the current time
// (https://github.com/LawnchairLauncher/lawnchair/blob/16-dev/lawnchair/src/app/lawnchair/smartspace/BcSmartSpaceUtil.kt#getOpenCalendarIntent).
private fun getOpenCalendarIntent(): Intent =
    Intent(Intent.ACTION_VIEW).setData(
        ContentUris.appendId(
            CalendarContract.CONTENT_URI.buildUpon().appendPath("time"),
            System.currentTimeMillis(),
        ).build(),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

// Trebuchet's Utilities.allowBGLaunch (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Utilities.java#allowBGLaunch)
// is AppActions.allowBGLaunch, shared with the private space's intent senders: Android 14 and 15 its mode, Android 16 and later starts only
// while the home is visible (the header is drawn only while a panel is open).

// The body of BcSmartSpaceUtil.setOnClickListener's click (an Intent through startActivity, else a PendingIntent through send with the options of
// allowBGLaunch, all in runCatching)
// (https://github.com/LawnchairLauncher/lawnchair/blob/16-dev/lawnchair/src/app/lawnchair/smartspace/BcSmartSpaceUtil.kt#setOnClickListener).
// Changes: the SmartspaceAction (its intent and pendingIntent) becomes the two arguments, and its onClick runnable and the extra View.OnClickListener
// are dropped (the header has none; the haptic tick and the panels' closing are the caller's, in the click). Lawnchair's ATLEAST_U test is the same as
// allowBGLaunch's. SystemUI's launch collapses the shade (postStartActivityDismissingKeyguard,
// https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/packages/SystemUI/src/com/android/systemui/shade/ShadeHeaderController.kt#launchClockActivity):
// ours is PanelHeader's onLaunched, which HomeScreen's panelActions-style close() answers.
private fun launchAction(context: Context, intent: Intent?, pendingIntent: PendingIntent?) {
    val options = AppActions.allowBGLaunch(ActivityOptions.makeBasic())
    runCatching {
        if (intent != null) {
            context.startActivity(intent)
        } else if (pendingIntent != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                pendingIntent.send(options.toBundle())
            } else {
                pendingIntent.send()
            }
        }
    }
}

// ShadeHeaderController.launchClockActivity: the next alarm's showIntent when there is one, else DEFAULT_CLOCK_INTENT. SystemUI posts it through its
// ActivityStarter (postStartActivityDismissingKeyguard); here it goes through launchAction.
private fun launchClockActivity(context: Context, nextAlarmIntent: PendingIntent?) {
    if (nextAlarmIntent != null) {
        launchAction(context, null, nextAlarmIntent)
    } else {
        launchAction(context, DEFAULT_CLOCK_INTENT, null)
    }
}

// Whether an activity answers [intent], as startActivity would find it (the apps with a launcher entry are visible through the manifest's queries,
// the clock, calendar and Settings apps among them). An Intent that fails this makes its element not clickable. This check is ours (SystemUI
// launches system intents it knows are there): the brief's dead end.
private fun canOpen(context: Context, intent: Intent): Boolean =
    context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

// The tap of a header element: at least 48 dp, with the ripple in [shape] and the TalkBack label [label]; nothing when it is not [enabled] (the
// header is hidden, or no activity answers its intent). The size is kept either way, so the header does not change its height as it appears.
private fun Modifier.tap(enabled: Boolean, label: String, shape: Shape, onClick: () -> Unit): Modifier =
    if (enabled) {
        clip(shape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
    } else {
        minimumInteractiveComponentSize()
    }

// The battery's modes of BatteryMeterView.BatteryPercentMode: MODE_ON shows the percent, MODE_ESTIMATE the percent and the time estimate.
private const val MODE_ON = 1
private const val MODE_ESTIMATE = 3

// QsBatteryModeController's companion: MotionLayout frames are in [0, 100], where 0 and 100 are reserved for start and end frames; a single buffer
// frame makes sure the battery view faded out completely before its state changes.
private const val MOTION_LAYOUT_MAX_FRAME = 100
private const val BUFFER_FRAME_COUNT = 1

// QsBatteryModeController.updateResources, with SystemUI's R.integer.fade_in_start_frame (58) and fade_out_complete_frame (14)
// (https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/res/values/integers.xml).
private val fadeInStartFraction: Float = (58 - BUFFER_FRAME_COUNT) / MOTION_LAYOUT_MAX_FRAME.toFloat()
private val fadeOutCompleteFraction: Float = (14 + BUFFER_FRAME_COUNT) / MOTION_LAYOUT_MAX_FRAME.toFloat()

/** The header is always SystemUI's expanded one: it fades in with the panels and never collapses into a QQS row. */
private const val QS_EXPANDED_FRACTION = 1f

/**
 * QsBatteryModeController.getBatteryMode: an appropriate BatteryPercentMode for the [qsExpandedFraction] and the cut-out. No estimate in the QQS
 * header on a device with a centre cut-out; null while the battery icon is invisible during the qs-qqs transition.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/shade/QsBatteryModeController.kt#getBatteryMode
 * Changes: [hasCenterCutout] is given (the header is never the QQS one, so it is called with QS_EXPANDED_FRACTION and false).
 * not ported: updateResources (its two frames are the constants above), hasCenterCutout (StatusBarContentInsetsProvider is SystemUI's own).
 */
private fun getBatteryMode(hasCenterCutout: Boolean, qsExpandedFraction: Float): Int? =
    when {
        qsExpandedFraction > fadeInStartFraction -> MODE_ESTIMATE
        qsExpandedFraction < fadeOutCompleteFraction ->
            if (hasCenterCutout) {
                MODE_ON
            } else {
                MODE_ESTIMATE
            }
        else -> null
    }

// The date's skeletons, long then short, as combined_qs_header.xml gives VariableDateView its longDatePattern and shortDatePattern
// (abbrev_wday_month_day_no_year_alarm EEEMMMd and abbrev_month_day_no_year MMMd,
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/res-keyguard/values/donottranslate.xml).
// The header has a row of its own for the date, so the Gregorian line starts one step longer, the weekday and month written out, and falls back to
// SystemUI's long one; the Hijri line, with no weekday, writes its month and year out, then abbreviates the month without the year, as SystemUI's
// short one.
private const val GREGORIAN_LONGER_PATTERN = "EEEEdMMMM"
private const val GREGORIAN_SHORTER_PATTERN = "EEEMMMd"
private const val HIJRI_LONGER_PATTERN = "dMMMMy"
private const val HIJRI_SHORTER_PATTERN = "dMMM"

/**
 * VariableDateViewController's getFormatFromPattern: a format for the skeleton [pattern] in the locale [l], capitalised for the beginning of a
 * sentence (CAPITALIZATION_FOR_STANDALONE would hit ICU's issue 21631).
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/statusbar/policy/VariableDateViewController.kt#getFormatFromPattern
 * Changes: the [calendar] it formats in is given, so one skeleton serves the Gregorian line and the Hijri one (Umm al-Qura), and the header's
 * locale stands for Locale.getDefault().
 * not ported: EMPTY_FORMAT (the empty pattern is never chosen here, see maybeChangeFormat).
 */
internal fun getFormatFromPattern(pattern: String, calendar: Calendar, l: Locale): DateFormat {
    val format = DateFormat.getInstanceForSkeleton(calendar, pattern, l)
    format.setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)
    return format
}

/**
 * VariableDateViewController's getTextForFormat, without its EMPTY_FORMAT case.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/statusbar/policy/VariableDateViewController.kt#getTextForFormat
 */
internal fun getTextForFormat(date: Date, format: DateFormat): String = format.format(date)

/**
 * VariableDateViewController.maybeChangeFormat: start with the longer pattern and see what fits [availableWidth], else the shorter one.
 * [getTextForPattern] is getTextForFormat(currentTime, getFormatFromPattern(pattern)), [getDesiredWidthForText] VariableDateView's (the text's
 * width on one line, StaticLayout.getDesiredWidth there, Compose's TextMeasurer here).
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/statusbar/policy/VariableDateViewController.kt#maybeChangeFormat
 * not ported: changePattern("") when the shorter pattern does not fit either (SystemUI then shows no date; here the shorter text stays and wraps,
 * nothing hidden at a 200 % font), freezeSwitching and lastWidth (the controller's guards against a pass per frame of the QS animation: Compose
 * chooses again only when the width or the text changes).
 */
internal fun <T> maybeChangeFormat(
    availableWidth: Int,
    longerPattern: String,
    shorterPattern: String,
    getTextForPattern: (String) -> T,
    getDesiredWidthForText: (T) -> Float
): String {
    // Start with longer pattern and see what fits
    val text = getTextForPattern(longerPattern)
    val length = getDesiredWidthForText(text)
    if (length <= availableWidth) {
        return longerPattern
    }
    return shorterPattern
}

/**
 * The header. [shown] is true while a panel is open or opening: only then does the clock tick and do the buttons answer a tap (the caller sets its
 * alpha and hides it from accessibility when it is not shown); everything else is read while the home is started. [onOpen] starts the app of a
 * package, [onSettings] opens Settings.
 */
@Composable
fun PanelHeader(
    shown: Boolean,
    dateMode: DateMode,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onLaunched: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // Everything but the clock is read while the home is started, a panel open or not, so the header has its rows before a panel opens and none
    // arrives once it is shown; nothing is read while the activity is stopped, even with a panel left open.
    val home = started.isAtLeast(Lifecycle.State.STARTED)
    val active = shown && home
    val now by rememberClock(active)
    val battery by rememberBattery(home)
    val phone by rememberPhone(home)
    val counts by NotificationDots.counts.collectAsState()
    // The default phone and messages apps, asked as the home composes the header and each time it starts again, so the capsules' row is there at
    // the header's first measure.
    val dialer = remember(home) { defaultDialerPackage(context) }
    val messages = remember(home) { defaultSmsPackage(context) }
    // Whether an activity answers each tap's Intent, asked at the same time (an element whose Intent no activity answers is not clickable).
    var clockOpens by remember { mutableStateOf(false) }
    var batteryOpens by remember { mutableStateOf(false) }
    var modeOpens by remember { mutableStateOf(false) }
    var calendarOpens by remember { mutableStateOf(false) }
    LaunchedEffect(home) {
        if (home) {
            withContext(Dispatchers.IO) {
                clockOpens = canOpen(context, DEFAULT_CLOCK_INTENT)
                batteryOpens = canOpen(context, POWER_USAGE_INTENT)
                modeOpens = canOpen(context, SOUND_SETTINGS_INTENT)
                calendarOpens = canOpen(context, getOpenCalendarIntent())
            }
        }
    }
    val missed = dialer?.let { counts[it] } ?: 0
    val unread = messages?.let { counts[it] } ?: 0

    val minute = now / 60_000L
    val clock = remember(minute, active, locale) { GlanceDate.clock(context, now, locale) }
    val period = remember(minute, active, locale) { GlanceDate.dayPeriod(context, now, locale) }
    val currentTime = remember(minute) { Date(now) }
    val special = remember(minute, locale, dateMode) { if (dateMode != DateMode.GREGORIAN) GlanceDate.special(now, locale) else null }
    val specialText = special?.let { if (it.number > 0) stringResource(it.name, it.number) else stringResource(it.name) }
    val alarm = if (phone.alarmAt > 0L) stringResource(R.string.header_alarm, GlanceDate.timeOfDay(context, phone.alarmAt, locale)) else null
    val mode = when (phone.mode) {
        PhoneMode.NORMAL -> null
        PhoneMode.VIBRATE -> AppIcons.Vibrate to stringResource(R.string.header_mode_vibrate)
        PhoneMode.SILENT -> AppIcons.SilentRinger to stringResource(R.string.header_mode_silent)
        PhoneMode.DND -> AppIcons.DoNotDisturb to stringResource(R.string.header_mode_dnd)
    }
    val haptics = rememberHaptics()
    val settingsLabel = stringResource(R.string.apps_settings)
    // The taps: each one only while the header is shown and when something answers its Intent (the next alarm's showIntent always does).
    val zone = MaterialTheme.shapes.large
    val nextAlarmIntent = phone.nextAlarmIntent
    val clockTap = shown && (nextAlarmIntent != null || clockOpens)
    val clockLabel = stringResource(R.string.header_tap_clock)
    val alarmLabel = stringResource(R.string.header_tap_alarm)
    val batteryLabel = stringResource(R.string.header_tap_battery)
    val modeLabel = stringResource(R.string.header_tap_mode)
    val dateLabel = stringResource(R.string.header_tap_date)
    // After each launch the panels shut ([onLaunched]): ShadeHeaderController starts its activities through
    // ActivityStarter.postStartActivityDismissingKeyguard, which collapses the shade (launchClockActivity), and HomeScreen's panelActions shuts the
    // panels after every action in the same way.
    val openClock = { haptics.tick(); launchClockActivity(context, nextAlarmIntent); onLaunched() }
    val openBattery = { haptics.tick(); launchAction(context, POWER_USAGE_INTENT, null); onLaunched() }
    val openCalendar = { haptics.tick(); launchAction(context, getOpenCalendarIntent(), null); onLaunched() }

    // SystemUI's ExpandedShadeHeader, the shade header in Compose: a Column, the clock's row (the clock at its start), then a Row with the
    // VariableDayDate at the start and the SystemIconContainer at the end, StatusIcons then BatteryIcon. Each row is at least CollapsedHeight
    // (48 dp, large_screen_shade_header_min_height of qs_header.xml's qs_header_constraint, which is Material's least touch target:
    // LocalMinimumInteractiveComponentSize here); the header is padded by qs_panel_padding at its sides (combined_qs_header.xml), PageGutter here.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/ShadeHeader.kt#ExpandedShadeHeader
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/res/xml/qs_header.xml#qs_header_constraint
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/res/layout/combined_qs_header.xml
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#minimumInteractiveComponentSize
    // Changes: the clock is drawn at its size (TextAppearance.QS.Status's 14 sp times the scale of 2.57: Material's displaySmall, read from the
    // theme) rather than scaled by a graphicsLayer from the QQS one; the date and the system icons share their row in ExpandedContent (below);
    // the Settings button sits at the clock's end, where qs_header.xml puts privacy_container.
    // not ported: ExpandedShadeHeader as a function of its own (its body is PanelHeader's), minimumInteractiveComponentSize (Material's, called)
    // not ported: TextAutoSizeBasicTextSample (a sample: its BasicText call is taken), ShadeCarrierGroup (a home screen has no carrier names)
    // not ported: PrivacyChip (SystemUI's own), defaultMinSize(ExpandedHeight) (each row has its least height instead)
    // not ported: useExpandedFormat (the header is always the expanded one), the Spacer 5 dp wide between the rows (a width in a column)
    val minHeight = LocalMinimumInteractiveComponentSize.current
    Column(
        modifier
            .fillMaxWidth()
            // Clear of a cut-out and the system bars at the top and sides, whether the status bar is shown or hidden.
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = PageGutter)
    ) {
        // Left-handed ([LocalLeftHanded], provided from the store by AppSurface as Dialer's DialerSurface provides it): the gear is laid before the
        // clock, at the start, on the thumb's side, by OneHandedMode as Dialer's SearchPill-like rows lay their buttons; the clock's text and
        // the layout direction stay as they are.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/theme/DialerSurface.kt#DialerSurface
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        val gear: @Composable () -> Unit = {
            if (shown) {
                // The suite's round glass icon button: Material's 48 dp target and 24 dp icon. One tick: BoldIconButton's own.
                BoldIconButton(onClick = onSettings) {
                    Icon(AppIcons.Settings, contentDescription = settingsLabel)
                }
            } else {
                Spacer(modifier = Modifier.minimumInteractiveComponentSize())
            }
        }
        Row(modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = minHeight), verticalAlignment = Alignment.CenterVertically) {
            if (oneHandedMode == OneHandedMode.START) gear()
            // The clock: one string with its seconds and its period, singleLine as SystemUI's Clock, shrunk down to ReadableMinSize when the row is
            // narrow, as TextAutoSizeBasicTextSample sizes a BasicText; its box keeps the style's whole line height, so a shrunk clock never lowers
            // the row (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/TextAutoSizeSample.kt#TextAutoSizeBasicTextSample).
            // Tabular figures, as 23.0's combined_qs_header.xml gives the clock (fontFeatureSettings "tnum"), so the ticking seconds never move the digits:
            // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/res/layout/combined_qs_header.xml
            val style = MaterialTheme.typography.displaySmall.copy(color = LocalContentColor.current, fontFeatureSettings = "tnum")
            val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
            // The tap sits on the digits only, not on the empty width after them.
            Box(modifier = Modifier.weight(1f).defaultMinSize(minHeight = lineHeight), contentAlignment = Alignment.CenterStart) {
                BasicText(
                    clock + GlanceDate.seconds(now, locale) + (period?.let { " $it" } ?: ""),
                    style = style,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = style.fontSize, stepSize = 1.sp),
                    modifier = Modifier.tap(clockTap, clockLabel, zone, openClock)
                )
            }
            if (oneHandedMode == OneHandedMode.END) gear()
        }
        ExpandedContent(
            minHeight = minHeight,
            date = {
                // One tap for the date lines, on the words only: Gregorian, Hijri or both as the setting says, the special day after the Hijri line.
                Column(Modifier.tap(shown && calendarOpens, dateLabel, zone, openCalendar)) {
                    if (dateMode != DateMode.HIJRI) {
                        VariableDayDate(currentTime, locale, hijri = false, special = null)
                    }
                    if (dateMode != DateMode.GREGORIAN) {
                        VariableDayDate(currentTime, locale, hijri = true, special = specialText)
                    }
                }
            }
        ) {
            SystemIconContainer(minHeight) {
                // StatusIcons: the next alarm's icon, its time as its words (it opens what the time opens), then the phone's mode.
                alarm?.let { words ->
                    Box(Modifier.tap(clockTap, alarmLabel, CircleShape, openClock), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Alarm, contentDescription = words)
                    }
                }
                mode?.let { (icon, words) ->
                    Box(Modifier.tap(shown && modeOpens, modeLabel, CircleShape) {
                        haptics.tick()
                        launchAction(context, SOUND_SETTINGS_INTENT, null)
                        onLaunched()
                    }, contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = words)
                    }
                }
                // BatteryIcon, in MODE_ESTIMATE. It takes the room the status icons leave (StatusIcons' weight(1f, fill = false) the other way round:
                // the alarm and the mode are measured first, the estimate yields first).
                battery?.let {
                    BatteryPill(it, locale, Modifier.weight(1f, fill = false).tap(shown && batteryOpens, batteryLabel, zone, openBattery))
                }
            }
        }
        // The capsules fill the width with equal weights, only the ones with something to show; no row at all when there is none.
        val dialerName = dialer
        val messagesName = messages
        val showMissed = missed > 0 && dialerName != null
        val showUnread = unread > 0 && messagesName != null
        if (showMissed || showUnread) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showMissed && dialerName != null) {
                    Capsule(stringResource(R.string.header_missed_calls, missed), shown, Modifier.weight(1f), onClick = { haptics.tick(); onOpen(dialerName) }) {
                        // The capsule is a zone: glass on, its zoneTint over the page's ground; off, the opaque zone tone.
                        val look = LocalGlass.current
                        val scheme = MaterialTheme.colorScheme
                        val under = if (look != null) washedGround(look.ground, look.zoneTint) else scheme.zone
                        Icon(AppIcons.PhoneMissed, contentDescription = null, tint = readableOver(under, scheme.error, scheme.onSurface, SIGN_CONTRAST))
                        Text(countText(missed), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (showUnread && messagesName != null) {
                    Capsule(stringResource(R.string.header_unread_sms, unread), shown, Modifier.weight(1f), onClick = { haptics.tick(); onOpen(messagesName) }) {
                        Icon(AppIcons.Sms, contentDescription = null)
                        Text(countText(unread), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

// Where the fill of the battery ends across a body [width] px wide: the 3 dp inset, then the level of the inner width (the same as BatteryPill draws);
// SystemUI's BatteryMeterView draws its level as a part of the body in the same way
// (https://github.com/LineageOS/android_frameworks_base/blob/lineage-22.2/packages/SystemUI/src/com/android/systemui/battery/BatteryMeterView.java).
private fun fillEdge(density: androidx.compose.ui.unit.Density, width: Float, percent: Int): Float =
    with(density) { 3.dp.toPx() + (width - 6.dp.toPx()) * percent / 100f }

// 99+ past two digits, so a capsule never grows with a long count.
private fun countText(count: Int): String = if (count > 99) "99+" else count.toString()

// One glass capsule of the row: the pane the app uses for what is tapped (ZoneSurface in a circle shape, a stadium), Material's 48 dp target at
// least and as tall as its words need. It answers a tap only while the header is shown ([enabled]); otherwise it is a plain box of the same
// least size, which takes no touch (a Material Surface, even without a click, swallows the touches over it).
@Composable
private fun Capsule(description: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val inner = Modifier.fillMaxWidth().minimumInteractiveComponentSize().padding(horizontal = 12.dp, vertical = 8.dp)
    if (!enabled) {
        Box(modifier.minimumInteractiveComponentSize())
        return
    }
    ZoneSurface(
        modifier = modifier.minimumInteractiveComponentSize().semantics { contentDescription = description },
        shape = CircleShape,
        onClick = onClick
    ) {
        Row(inner, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, content = content)
    }
}

/**
 * The battery, as SystemUI's unified battery draws it (BatteryMeterView with newStatusBarIcons, updatePercentText): the percent inside a rounded
 * body with a small nub at its end, the fill as wide as the level over a faint track, and in MODE_ESTIMATE the estimate in a text after it. The
 * colours are the theme's roles, each fill with its own on-colour for the number: primary while charging (the bolt before it too), tertiary in
 * battery saver, error at 20 % or less (BatteryMeterView's mLevel <= 20), else onSurface; the outline onSurface. The body is a minimum size, as
 * tall as a 24 dp icon: it grows with the number's font.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/battery/BatteryMeterView.java#updatePercentText
 * Changes: BatteryMeterView's estimate is the discharge one (its BatteryEstimateFetcher, which only SystemUI may ask), none while charging; an
 * app has BatteryManager.computeChargeTimeRemaining, so here the estimate is the time to full while charging, and none otherwise.
 */
@Composable
private fun BatteryPill(battery: BatteryState, locale: java.util.Locale, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (wantedFill, wantedOnFill) = when {
        battery.charging -> colors.primary to colors.onPrimary
        battery.saver -> colors.tertiary to colors.onTertiary
        battery.percent <= 20 -> colors.error to colors.onError
        else -> colors.onSurface to colors.surface
    }
    // The header sits straight on the panels' scrim (surfaceDim over the wallpaper): the fill is a sign there, kept while readable, else the
    // better of itself and onSurface (readableOver, U25 a); the number takes its own on-colour only on the role's fill, else the page's surface.
    val grounds = LocalPanelGrounds.current.ifEmpty { listOf(colors.surfaceDim) }
    val fill = readableOverPanel(grounds, wantedFill, colors.onSurface, SIGN_CONTRAST)
    val onFill = if (fill == wantedFill) wantedOnFill else colors.surface
    val outline = colors.onSurface
    val track = outline.copy(alpha = 0.25f)
    val corner = MaterialTheme.shapes.medium.topStart
    val label = NumberFormat.getIntegerInstance(locale).format(battery.percent)
    val numberStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
    // mEstimateText, shown in MODE_ESTIMATE (getBatteryMode of the expanded header): the time to full while charging, Charged once full.
    val estimateText = when {
        getBatteryMode(hasCenterCutout = false, QS_EXPANDED_FRACTION) != MODE_ESTIMATE -> null
        !battery.charging -> null
        battery.charged || battery.percent >= 100 -> stringResource(R.string.header_charged)
        battery.remainingMs > 0L -> stringResource(R.string.header_time_left, GlanceDate.duration(battery.remainingMs, locale))
        else -> null
    }
    val description = stringResource(
        when {
            battery.charging -> R.string.header_battery_charging
            battery.saver -> R.string.header_battery_saver
            else -> R.string.header_battery
        },
        battery.percent
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.semantics { contentDescription = description }) {
        if (battery.charging) Icon(AppIcons.Bolt, contentDescription = null, tint = readableOverPanel(grounds, colors.primary, colors.onSurface, SIGN_CONTRAST))
        Box(
            Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 24.dp)
                .drawBehind {
                    val stroke = 2.dp.toPx()
                    val inset = 3.dp.toPx()
                    val radius = corner.toPx(size, this)
                    // The battery's case, drawn as the battery icon's outline: it is the icon itself, no rim or edge imitating glass, so it stays.
                    drawRoundRect(
                        outline,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(radius),
                        style = Stroke(stroke)
                    )
                    val inner = Size(size.width - 2 * inset, size.height - 2 * inset)
                    val innerRadius = (radius - inset).coerceAtLeast(2.dp.toPx())
                    val body = Path().apply { addRoundRect(RoundRect(inset, inset, inset + inner.width, inset + inner.height, CornerRadius(innerRadius))) }
                    clipPath(body) {
                        drawRect(track, Offset(inset, inset), inner)
                        drawRect(fill, Offset(inset, inset), Size(inner.width * battery.percent / 100f, inner.height))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // The number sizes the body; the two layers over it are cut at the fill's edge.
            Text(label, style = numberStyle, modifier = Modifier.alpha(0f).padding(horizontal = 8.dp))
            Box(
                Modifier.matchParentSize().drawWithContent { clipRect(left = fillEdge(this, size.width, battery.percent)) { this@drawWithContent.drawContent() } },
                contentAlignment = Alignment.Center
            ) { Text(label, style = numberStyle, color = outline) }
            Box(
                Modifier.matchParentSize().drawWithContent { clipRect(right = fillEdge(this, size.width, battery.percent)) { this@drawWithContent.drawContent() } },
                contentAlignment = Alignment.Center
            ) { Text(label, style = numberStyle, color = onFill) }
        }
        Box(Modifier.padding(start = 2.dp).size(width = 3.dp, height = 8.dp).background(outline, CircleShape))
        // The estimate takes the room left after the bolt, the body and its nub, on one line, and is placed only when it fits there, as
        // VariableDayDate places its text (https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/VariableDayDate.kt#VariableDayDate):
        // at a large font beside the date's shorter text it gives way, the battery and the date stay whole.
        estimateText?.let { mEstimateText ->
            Layout(
                content = {
                    Text(
                        text = mEstimateText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                },
                modifier = Modifier.weight(1f, fill = false),
            ) { measureables, constraints ->
                check(measureables.size == 1)

                val placeable = measureables[0].measure(constraints.copy(minWidth = 0))

                // If width < maxWidth (and not <=), we can assume that the text fits.
                if (placeable.width < constraints.maxWidth && placeable.height <= constraints.maxHeight) {
                    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                } else {
                    layout(0, 0) {}
                }
            }
        }
    }
}

/**
 * SystemUI's VariableDayDate: a Layout of the longer and the shorter date texts that places the one that fits, as VariableDateView switches its
 * pattern. The choice is maybeChangeFormat's (above), on each text's width on one line (its max intrinsic width, the measure of
 * StaticLayout.getDesiredWidth), and the texts are this header's: [currentTime] in the Gregorian calendar or, [hijri], in Umm al-Qura, the day's
 * [special] name after it in tertiary.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/VariableDayDate.kt#VariableDayDate
 * Changes: its least width (minIntrinsicWidth) is the shorter text on one line and its widest (maxIntrinsicWidth) the longer one, so
 * [ExpandedContent] keeps that room for it and the date never wraps nor disappears (SystemUI places nothing when neither fits); the colour is the
 * text colour over the panel as 23.0 passes it (textColorPrimary: our readable content colour, below); the texts come from the patterns, which
 * ShadeHeaderViewModel (23.0) builds as longerDateText and shorterDateText.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/src/com/android/systemui/shade/ui/viewmodel/ShadeHeaderViewModel.kt#longerDateText
 */
@Composable
private fun VariableDayDate(currentTime: Date, locale: Locale, hijri: Boolean, special: String?, modifier: Modifier = Modifier) {
    val longerPattern = if (hijri) HIJRI_LONGER_PATTERN else GREGORIAN_LONGER_PATTERN
    val shorterPattern = if (hijri) HIJRI_SHORTER_PATTERN else GREGORIAN_SHORTER_PATTERN
    // On the panels' scrim straight (surfaceDim over the wallpaper), a text: readableOver at LABEL_CONTRAST (U25 a).
    val tertiary = readableOverPanel(
        LocalPanelGrounds.current.ifEmpty { listOf(MaterialTheme.colorScheme.surfaceDim) },
        MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onSurface, LABEL_CONTRAST
    )
    val calendar = remember(locale, hijri) {
        if (hijri) GlanceDate.hijriCalendar(currentTime.time, locale) else GregorianCalendar(ULocale.forLocale(locale))
    }
    val dateText = { pattern: String ->
        buildAnnotatedString {
            append(getTextForFormat(currentTime, getFormatFromPattern(pattern, calendar, locale)))
            if (special != null) {
                append(", ")
                withStyle(SpanStyle(color = tertiary)) { append(special) }
            }
        }
    }
    val longerText = remember(currentTime, calendar, special, tertiary) { dateText(longerPattern) }
    val shorterText = remember(currentTime, calendar, special, tertiary) { dateText(shorterPattern) }

    // A MultiContentMeasurePolicy with its own intrinsic widths (the interface's defaults measure the longer text's words)
    // (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/layout/MultiContentMeasurePolicy.kt#MultiContentMeasurePolicy).
    // not ported: minIntrinsicHeight (the interface's default kept), maxIntrinsicHeight (the interface's default kept)
    val measurePolicy = remember(longerPattern, shorterPattern) {
        object : MultiContentMeasurePolicy {
            override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
                val measureables = measurables
                check(measureables.size == 2)
                check(measureables[0].size == 1)
                check(measureables[1].size == 1)

                val longerMeasurable = measureables[0][0]
                val shorterMeasurable = measureables[1][0]

                val datePattern =
                    maybeChangeFormat(
                        constraints.maxWidth,
                        longerPattern,
                        shorterPattern,
                        getTextForPattern = { pattern -> if (pattern == longerPattern) longerMeasurable else shorterMeasurable },
                        getDesiredWidthForText = { measurable -> measurable.maxIntrinsicWidth(constraints.maxHeight).toFloat() },
                    )
                val placeable = (if (datePattern == longerPattern) longerMeasurable else shorterMeasurable).measure(constraints)

                return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }

            // The least: the shorter text on one line; the widest: the longer one.
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
                measurables[1][0].maxIntrinsicWidth(height)

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
                measurables[0][0].maxIntrinsicWidth(height)
        }
    }

    Layout(
        contents =
            listOf(
                {
                    Text(
                        text = longerText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                },
                {
                    Text(
                        text = shorterText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                },
            ),
        modifier = modifier,
        measurePolicy = measurePolicy,
    )
}

/**
 * The row under the clock, ExpandedShadeHeader's Row (Elements.ExpandedContent): the date at the start, the SystemIconContainer at the end, as
 * qs_header.xml's qs_header_constraint lays out date and shade_header_system_icons (the date wrap_content and singleLine, the system icons "0dp,
 * constraintWidth_default wrap" from the date's end to the parent's end: as wide as its icons, never over the date). Both measured in one Layout,
 * as VariableDayDate measures its texts: the date's least width is kept first (its shorter texts on one line, its minIntrinsicWidth), the system
 * icons take what they need of the rest, then the date has all that is left, where maybeChangeFormat picks the longer text when it fits. Both
 * centred on the row, which is [minHeight] at least (CollapsedHeight).
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/ShadeHeader.kt#ExpandedShadeHeader
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/res/xml/qs_header.xml#qs_header_constraint
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/VariableDayDate.kt#VariableDayDate
 * Changes: the system icons are measured before the date's pattern is chosen (ExpandedShadeHeader caps the date with widthIn(max = 90.dp) and a
 * Spacer of weight 1f instead), so the longer date shows only where the icons leave it room.
 * not ported: ExpandedShadeHeader (its body is PanelHeader's)
 */
@Composable
private fun ExpandedContent(minHeight: Dp, date: @Composable () -> Unit, modifier: Modifier = Modifier, systemIcons: @Composable () -> Unit) {
    Layout(
        contents = listOf(date, systemIcons),
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = minHeight),
    ) { measureables, constraints ->
        check(measureables.size == 2)
        check(measureables[0].size == 1)
        check(measureables[1].size == 1)

        val dateMeasurable = measureables[0][0]
        val systemIconsMeasurable = measureables[1][0]

        val width = constraints.maxWidth
        val dateMinWidth = dateMeasurable.minIntrinsicWidth(constraints.maxHeight)
        val systemIconsPlaceable = systemIconsMeasurable.measure(Constraints(maxWidth = maxOf(0, width - dateMinWidth), maxHeight = constraints.maxHeight))
        val datePlaceable = dateMeasurable.measure(Constraints(maxWidth = width - systemIconsPlaceable.width, maxHeight = constraints.maxHeight))

        val height = maxOf(constraints.minHeight, datePlaceable.height, systemIconsPlaceable.height)
        layout(width, height) {
            datePlaceable.placeRelative(0, (height - datePlaceable.height) / 2)
            systemIconsPlaceable.placeRelative(width - systemIconsPlaceable.width, (height - systemIconsPlaceable.height) / 2)
        }
    }
}

/**
 * SystemUI's SystemIconChip (SystemIconContainer in 22.2): a Row of the status icons and the battery, its items centred, no fixed height.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/compose/features/src/com/android/systemui/shade/ui/composable/ShadeHeader.kt#SystemIconChip
 * Changes: ours keeps a 48 dp least height ([minHeight]) because each icon answers its own tap and keeps its own 48 dp target, so it takes no
 * vertical padding.
 * not ported: backgroundColor and its chip padding (ExpandedShadeHeader passes none), onClick, interactionSource and the hover background
 * (ExpandedShadeHeader passes no click; each icon here answers its own tap).
 */
@Composable
private fun SystemIconContainer(minHeight: Dp, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.defaultMinSize(minHeight = minHeight),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
