package com.yaz.launcher.feature.home

// The Recents panel, up from the bottom: the apps by last use, newest first, icons with labels wrapping in rows.
// - The icons are the screen's one size (HomeContent's updateAllAppsIconSize) and move as the Apps panel's cells (animateAlphaOfIcons on a lazy
//   grid that does not scroll): an icon that leaves fades out, the others and the block slide into place.
// - The list is the model's (Taskbar's recents from UsageStatsManager, https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/ui/TaskbarController.java).
// - An icon swiped up leaves the list: iOS 4's recents bar closed an app's icon with a gesture, and Compose's anchored draggable
//   (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling, "Anchored draggable") gives each icon
//   its own vertical state, two anchors, the icon following the finger and fading as it goes.
// - The long press is the app's one menu (AppsPanel's AppCell: its shortcuts, App info, Hide, Uninstall where allowed) with Remove from this list
//   added; no Force stop (no app can stop another).
// - Without usage access, the "dead end handled" rule: a short title and the button that opens Android's usage access page.
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.yaz.launcher.ui.component.LoadingMark
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.ui.component.EmptyZone
import com.yaz.launcher.ui.component.ShadeInterpolation
import com.yaz.launcher.ui.component.PillItem
import com.yaz.launcher.ui.component.PillMenu
import com.yaz.launcher.ui.component.PillMotion
import com.yaz.launcher.ui.component.PillPlacement
import androidx.compose.ui.platform.LocalContext
import com.yaz.launcher.data.apps.Usage
import com.yaz.launcher.feature.setup.rememberRestrictedTap
import com.yaz.launcher.ui.component.ReadableMinSize
import com.yaz.launcher.ui.component.iconClickable
import com.yaz.launcher.ui.component.rememberIconPress
import androidx.compose.foundation.lazy.grid.items
import com.yaz.launcher.ui.component.lineBreakParts
import com.yaz.launcher.ui.component.rememberHaptics
import com.yaz.launcher.ui.component.rememberPillMenu
import com.yaz.launcher.ui.icon.AppIcons
import com.yaz.launcher.ui.icon.PanelIcons

private enum class Dismiss { REST, GONE }

/**
 * The panel: the icons laid straight on the scrim, as the Quick Settings shade lays its tiles (no pane). It is a full page like the Apps
 * panel, [modifier] giving it the page its edge has (from under the header on), the icons centred in it; its alpha is the shade's content
 * alpha of [progress], the panel's own opening 0 to 1 (SystemUI's ShadeInterpolation.getContentAlpha, ui/component/ShadeInterpolation.kt).
 */
@Composable
fun RecentsPanel(
    state: LauncherState,
    actions: HomeActions,
    /** The screen's one icon size in px, HomeContent's updateAllAppsIconSize (BubbleTextView's DISPLAY_PREDICTION_ROW takes allAppsIconSizePx too). */
    allAppsIconSizePx: Int,
    modifier: Modifier = Modifier,
    progress: () -> Float = { 1f }
) {
    // Restricted settings (point 41): back from usage access without it while Android guards the app, the words under the title, then App info.
    val context = LocalContext.current
    val usageTap = rememberRestrictedTap(!state.usageGranted, { !Usage.granted(context) }, actions.allowUsage)
    Box(modifier.graphicsLayer { alpha = ShadeInterpolation.getContentAlpha(progress()) }) {
        // ActivityAllAppsContainerView.setInsets' margins (AppsPanel.kt's setInsets): the icons keep clear of the side bars and the cut-out.
        BoxWithConstraints(Modifier.fillMaxSize().setInsets(), contentAlignment = Alignment.Center) {
            when {
                // Recents has no load of its own: the model's one load carries the usage rows too, so its `loaded` is the panel's. Before it the
                // mark stands in the middle, not the empty state (Dialer's RecentsScreen).
                !state.loaded -> Box(Modifier.fillMaxSize().testTag("loading"), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
                // The title alone and its button (an empty message draws nothing), as Frontr's EmptyZone with its action.
                !state.usageGranted -> EmptyZone(
                    title = stringResource(R.string.recents_usage_title),
                    message = if (usageTap.notice) stringResource(R.string.restricted_settings_app_info) else "",
                    iconShape = null,
                    actionLabel = stringResource(R.string.recents_usage_allow),
                    onAction = usageTap.onTap
                )
                state.recents.isEmpty() -> EmptyZone(
                    title = stringResource(R.string.recents_empty_title),
                    message = stringResource(R.string.recents_empty_text),
                    iconShape = null
                )
                else -> {
                    val density = LocalDensity.current
                    val label = MaterialTheme.typography.cellLabel
                    val measurer = rememberTextMeasurer()
                    // The widest word of the names at the floor a name may shrink to, ReadableMinSize in the label's own style, measured as the
                    // kit's groupLabelSize measures a group's words (lineBreakParts, each on one line with TextMeasurer): a cell is 84 dp, or that
                    // word and the cell's two sides when wider, so a word that fits a line at 14 sp gets one; 3 to 6 columns. A word wider at
                    // 14 sp than the line of a 3-column cell is left out: it is hyphenated whatever the columns, and must not cost the other names
                    // theirs.
                    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#groupLabelSize
                    // not ported: groupLabelSize's ladder of sizes (the columns count on the floor alone; CellLabel's AutoSizeLineBreakParts
                    // gives each name its size)
                    val labels = state.recents.map { it.label }
                    val limit = with(density) { ((maxWidth - SIDE * 2) / 3).roundToPx() - CELL_SIDE.roundToPx() * 2 }
                    val wordPx = remember(labels, label, measurer, density, limit) {
                        labels.flatMap { lineBreakParts(it) }.distinct()
                            .map { measurer.measure(it, label.copy(fontSize = ReadableMinSize), softWrap = false, maxLines = 1, density = density).size.width }
                            .filter { it <= limit }
                            .maxOrNull() ?: 0
                    }
                    val cell = maxOf(84.dp, with(density) { (wordPx + CELL_SIDE.roundToPx() * 2).toDp() })
                    val columns = ((maxWidth - SIDE * 2) / cell).toInt().coerceIn(3, 6)
                    // The screen's one icon size (DeviceProfile.updateAllAppsIconSize's allAppsIconSizePx), the cell's width where a column is narrower
                    // (allAppsIconSizeInCell): the column less CELL_SIDE on each side, in pixels as the cell's padding rounds them.
                    val iconSize = with(density) { allAppsIconSizeInCell(allAppsIconSizePx, ((maxWidth - SIDE * 2) / columns).roundToPx() - CELL_SIDE.roundToPx() * 2).toDp() }
                    // The room of the tallest name in the label's own style (AppsPanel.kt's cellLabel and rememberLabelHeight), summed in pixels as
                    // the Apps panel sums its cells.
                    val labelHeight = rememberLabelHeight(labels, label, (maxWidth - SIDE * 2) / columns)
                    val labelGap = labelRoom()
                    val rowHeight = with(density) { (CELL_PAD.roundToPx() * 2 + iconSize.roundToPx() + labelGap.roundToPx()).toDp() } + labelHeight
                    // Rows are not scrolled: what does not fit on the page shows when a row above leaves.
                    val rows = ((maxHeight - TOP - BOTTOM) / rowHeight).toInt().coerceAtLeast(1)
                    val shown = state.recents.take(rows * columns)
                    // The cells on Compose's lazy grid, each keyed item with the Apps panel's item motion (AppsPanel.kt's animateAlphaOfIcons:
                    // Modifier.animateItem, the fades on the theme's effects springs, the placement on its spatial one), so a removed icon fades
                    // out and the later ones slide to their place. The grid never scrolls (userScrollEnabled false, the rows that fit as before)
                    // and centres its rows inside the same paddings (verticalArrangement Center), so the block slides to its new centre when a
                    // row empties. Each slot is at least rowHeight high, its cell at the top in the middle, as the rows before laid them.
                    // https://developer.android.com/develop/ui/compose/lists#item-animations
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/layout/LazyLayoutItemAnimator.kt#startPlacementAnimationsIfNeeded
                    // (any change of an item's offset is animated, the arrangement's included)
                    // The icons listed now: a menu whose app leaves them is dismissed (PopupContainerWithArrow.dismissInvalidPopup).
                    val listed = remember(shown) { shown.map { it.listKey() }.toSet() }
                    CompositionLocalProvider(LocalListedKeys provides listed) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = SIDE, end = SIDE, top = TOP, bottom = BOTTOM),
                            verticalArrangement = Arrangement.Center,
                            userScrollEnabled = false
                        ) {
                            items(shown, key = { entry -> entry.listKey() }) { entry ->
                                Box(animateAlphaOfIcons().fillMaxWidth().heightIn(min = rowHeight), contentAlignment = Alignment.TopCenter) {
                                    RecentCell(entry, iconSize, actions, Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One recent app. Tap starts it again; dragged up past half its height it leaves the list, following the finger and fading; a long
 * press opens the menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCell(entry: AppEntry, iconSize: Dp, actions: HomeActions, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    // BubbleTextView.applyLabel: the label TalkBack reads (the profile named, "Disabled ..." for a suspended app); the text drawn stays the label.
    val description = entry.applyContentDescription()
    val drag = remember { AnchoredDraggableState(Dismiss.REST) }
    var height by remember { mutableIntStateOf(0) }
    // The anchors are set once the cell has a size: resting at 0, gone one cell height up (the recipe's onSizeChanged way).
    LaunchedEffect(height) {
        if (height > 0) drag.updateAnchors(DraggableAnchors { Dismiss.REST at 0f; Dismiss.GONE at -height.toFloat() })
    }
    LaunchedEffect(drag.settledValue) {
        if (drag.settledValue == Dismiss.GONE) {
            haptics.done()
            actions.removeFromRecents(entry)
        }
    }
    val remove = stringResource(R.string.menu_remove_recent)
    // The app's one menu (AppsPanel's AppCell, as the model has one menu for an icon wherever it shows), with "Remove from this list" added, never red:
    // it removes nothing from the phone, and no Force stop (no app can stop another). The cell drags up to leave the list.
    AppCell(
        entry, iconSize, actions,
        modifier
            .onSizeChanged { height = it.height }
            .graphicsLayer {
                val offset = drag.offsetOrZero()
                translationY = offset
                alpha = if (height > 0) (1f + offset / height).coerceIn(0f, 1f) else 1f
            },
        description = description,
        column = Modifier.anchoredDraggable(drag, Orientation.Vertical),
        deepShortcut = stringResource(R.string.menu_options),
        extra = listOf(PillItem(AppIcons.Close, remove, PillMotion.DROP) { actions.removeFromRecents(entry) })
    )
}

private val SIDE = 8.dp
private val TOP = 14.dp
private val BOTTOM = 10.dp
// CELL_PAD and LABEL_GAP are AppsPanel.kt's (the same cell in both panels).
