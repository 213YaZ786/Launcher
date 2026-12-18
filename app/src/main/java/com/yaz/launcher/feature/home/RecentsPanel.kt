package com.yaz.launcher.feature.home

// The Recents panel, up from the bottom: the apps by last use, newest first, icons with labels wrapping in rows.
// - The icons are the screen's one size (HomeContent's updateAllAppsIconSize) and move as the Apps panel's cells (animateAlphaOfIcons on a lazy
//   grid that does not scroll): an icon that leaves fades out, the others and the block slide into place.
// - The list is the model's (Taskbar's recents from UsageStatsManager, https://github.com/farmerbb/Taskbar/blob/master/app/src/main/java/com/farmerbb/taskbar/ui/TaskbarController.java).
// - An icon swiped up leaves the list: iOS 4's recents bar closed an app's icon with a gesture, and Compose's anchored draggable
//   (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling, "Anchored draggable") gives each icon
//   its own vertical state, two anchors, the icon following the finger and fading as it goes.
// - The long press is the panes kit's PillMenu (SMS's message menu): Remove from list, Hide (Trebuchet's hidden apps, same as the apps panel), Force stop (Android's App info, where the
//   button is; no app can stop another).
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
import androidx.compose.ui.res.stringResource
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
    Box(modifier.graphicsLayer { alpha = ShadeInterpolation.getContentAlpha(progress()) }) {
        // ActivityAllAppsContainerView.setInsets' margins (AppsPanel.kt's setInsets): the icons keep clear of the side bars and the cut-out.
        BoxWithConstraints(Modifier.fillMaxSize().setInsets(), contentAlignment = Alignment.Center) {
            when {
                // The title alone and its button (an empty message draws nothing), as Frontr's EmptyZone with its action.
                !state.usageGranted -> EmptyZone(
                    title = stringResource(R.string.recents_usage_title),
                    message = "",
                    iconShape = null,
                    actionLabel = stringResource(R.string.recents_usage_allow),
                    onAction = actions.allowUsage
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
                    val rowHeight = with(density) { (CELL_PAD.roundToPx() * 2 + iconSize.roundToPx() + LABEL_GAP.roundToPx()).toDp() } + labelHeight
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

/**
 * One recent app. Tap starts it again; dragged up past half its height it leaves the list, following the finger and fading; a long
 * press opens the menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCell(entry: AppEntry, iconSize: Dp, actions: HomeActions, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val menu = rememberPillMenu()
    CloseOnHome(menu)
    val launchSource = rememberLaunchSource()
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
    val options = stringResource(R.string.menu_options)
    val remove = stringResource(R.string.menu_remove_recent)
    val stop = stringResource(R.string.menu_force_stop)
    val hide = stringResource(R.string.menu_hide)
    val updateInStore = stringResource(R.string.menu_update_in_store)
    val items = listOfNotNull(
        PillItem(AppIcons.Close, remove, PillMotion.DROP) { actions.removeFromRecents(entry) },
        if (LocalAppMarks.current.update(entry)) PillItem(AppIcons.ArrowCircleUp, updateInStore, PillMotion.BOUNCE) { actions.openStore() } else null,
        PillItem(PanelIcons.VisibilityOff, hide, PillMotion.WIGGLE) { actions.hide(entry) },
        PillItem(AppIcons.Warning, stop, PillMotion.WIGGLE, danger = true) { actions.appInfo(entry, launchSource.getActivityLaunchOptions()) }
    )
    val press = rememberIconPress()
    // LauncherAccessibilityDelegate.getSupportedActions: the cell's custom actions (point 32).
    val supportedActions = getSupportedActions(entry, entry, actions) { menu.open() }
    Box(
        modifier
            .onSizeChanged { height = it.height }
            .graphicsLayer {
                val offset = drag.offsetOrZero()
                translationY = offset
                alpha = if (height > 0) (1f + offset / height).coerceIn(0f, 1f) else 1f
            }
            .then(menu.tracker)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .anchoredDraggable(drag, Orientation.Vertical)
                .then(launchSource.cell)
                // The long click's label for TalkBack, as BubbleTextView.onInitializeAccessibilityNodeInfo gives an app's one; the action is
                // iconClickable's, with no click label as BubbleTextView sets none (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#L535-L545).
                .semantics { contentDescription = description; onLongClick(label = options, action = null) }
                .then(supportedActions)
                .iconClickable(press, onLongClick = menu::open, onClick = { actions.launchFrom(entry, launchSource.getActivityLaunchOptions()) })
                .padding(horizontal = CELL_SIDE, vertical = CELL_PAD)
        ) {
            AppIcon(entry, iconSize, launchSource.iconBounds.then(menu.iconBounds).then(press.icon), forceHideDot = menu.shown && !menu.leaving)
            // BubbleTextView.applyLabel / the label's two lines (android:maxLines="2"): AppsPanel's CellLabel, the same label as the Apps panel's cell, so a long name
            // never makes the row taller than rowHeight
            // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#applyLabel).
            CellLabel(entry.label)
        }
        // A home screen's menu: beside the icon, which stays (Trebuchet's PopupContainerWithArrow); its rows are known before it opens.
        PillMenu(menu, items, placement = PillPlacement.BESIDE)
    }
}

private val SIDE = 8.dp
private val TOP = 14.dp
private val BOTTOM = 10.dp
// CELL_PAD and LABEL_GAP are AppsPanel.kt's (the same cell in both panels).
