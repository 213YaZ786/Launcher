package com.yaz.launcher.feature.home

// The apps panel, in from the edge its swipe starts at (the right by default). Trebuchet's drawer is a grid of icons with the label under each, in a fixed number of columns
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AllAppsGridAdapter.java and
// DeviceProfile.numShownAllAppsColumns): the same here with three columns, the screen's one icon size (HomeContent's updateAllAppsIconSize), and one continuous
// scroll sideways, no pages, as the Pixel Launcher's drawer and iOS's App Library scroll: Compose's LazyHorizontalGrid, the official
// lists recipe (https://developer.android.com/develop/ui/compose/lists, "Lazy grids"), with as many rows as fit the height and a column a
// third of the pane wide, so the next column starts at the right edge. The order is the model's (most used of the last 7 days, then A to Z).
// The long press is the message menu of every app, the panes kit's PillMenu (SMS's menu; usage as YAZ/Gallery's AlbumsScreen.AlbumCard):
// the app's shortcuts (Trebuchet's PopupPopulator, at most four, counted when the menu opens), Activities (sdex/ActivityManager), App info, Hide (Trebuchet's hidden apps,
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/lineage/trust/HiddenAppsFilter.java) and Uninstall.
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.util.Log
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.yaz.launcher.ui.component.BoldButton
import com.yaz.launcher.ui.component.WholeText
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import com.yaz.launcher.ui.component.EmptyZone
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.yaz.launcher.data.apps.UserProfileManager
import com.yaz.launcher.data.apps.WorkProfileManager
import com.yaz.launcher.ui.component.LinearWavyProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.yaz.launcher.ui.component.LoadingMark
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.AppActions
import com.yaz.launcher.data.apps.AppEntry
import com.yaz.launcher.data.apps.AppShortcuts
import com.yaz.launcher.data.apps.LaunchSource
import com.yaz.launcher.ui.component.PillMenuState
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.apps.ProfileInfo
import com.yaz.launcher.data.apps.ProfileKind
import com.yaz.launcher.ui.component.ZoneSurface
import com.yaz.launcher.ui.component.SIGN_CONTRAST
import com.yaz.launcher.ui.component.readableOver
import com.yaz.launcher.ui.component.washedGround
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.theme.zone
import com.yaz.launcher.ui.icon.PanelIcons
import com.yaz.launcher.ui.icon.toComposeShape
import com.yaz.launcher.ui.component.ShadeInterpolation
import com.yaz.launcher.ui.component.PillItem
import com.yaz.launcher.ui.component.PillMenu
import com.yaz.launcher.ui.component.PillMotion
import com.yaz.launcher.ui.component.PillPlacement
import com.yaz.launcher.ui.component.AutoSizeLineBreakParts
import com.yaz.launcher.ui.component.ReadableMinSize
import com.yaz.launcher.ui.component.lineBreakParts
import com.yaz.launcher.ui.component.navigationBarBottom
import com.yaz.launcher.ui.component.iconClickable
import com.yaz.launcher.ui.component.rememberIconPress
import androidx.compose.foundation.lazy.grid.items
import com.yaz.launcher.ui.component.rememberPillMenu
import com.yaz.launcher.ui.component.softTopEdge
import com.yaz.launcher.ui.icon.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor

// The side panel's columns, DeviceProfile's numShownAllAppsColumns; HomeContent's updateAllAppsIconSize sizes the screen's icons on them.
internal const val COLUMNS = 3

// animateAlphaOfIcons: the alpha of the private items goes 0 to 1 when expanding and 1 to 0 when collapsing, after which the collapse
// (animateCollapseAnimation) takes the items out of the list and the cells after them slide into the place.
// Compose's LazyGrid item animations are that: fadeInSpec, fadeOutSpec and placementSpec of Modifier.animateItem
// (https://developer.android.com/develop/ui/compose/lists#item-animations).
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#animateAlphaOfIcons).
// The timing is the theme's (Material 3 Expressive's motion scheme): the fades on its effects springs, the slide of the cells on its spatial one,
// in place of PrivateProfileManager's 400 ms linear tweens. not ported: APP_OPACITY_DELAY (a spring has no delay; the fade starts with the expansion).
// Recents' cells take the same motion (RecentsPanel.kt), so an app leaving either panel goes the same way.
@Composable
internal fun LazyGridItemScope.animateAlphaOfIcons(): Modifier = Modifier.animateItem(
    fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
    placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
)

/**
 * The panel: the grid laid straight on the scrim, as the Quick Settings shade lays its tiles (no pane), its alpha the shade's content alpha
 * of [progress], the panel's own opening 0 to 1 (SystemUI's ShadeInterpolation.getContentAlpha, ui/component/ShadeInterpolation.kt). [grid] is
 * the grid's state, kept by the screen. On a side ([edge] left or right) it is three columns wide and the panel closes by the drag when the
 * grid is at its edge on the closing side; [close] is the connection that lets the drag the grid cannot use pull the panel shut. At the bottom
 * it is as wide as the screen, shows as many columns as fit and scrolls up and down (a vertical grid, closing by a drag down at its top).
 *
 * The head holds the pinned activities as cells (sdex/ActivityManager's pinned shortcut), the end the work profile and the private space,
 * each opening with a tile that pauses or locks it, as the Pixel Launcher's and Trebuchet's drawer have their button (WorkProfileManager and
 * PrivateProfileManager, https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/WorkProfileManager.java
 * and PrivateProfileManager.java), and below the grid a Settings row.
 */
@Composable
fun AppsPanel(
    state: LauncherState,
    pinned: List<PinnedRow>,
    actions: HomeActions,
    grid: LazyGridState,
    /** The screen's one icon size in px, HomeContent's updateAllAppsIconSize. */
    allAppsIconSizePx: Int,
    modifier: Modifier = Modifier,
    edge: Panel = Panel.RIGHT,
    progress: () -> Float = { 1f },
    close: NestedScrollConnection? = null,
    /** Goes up each time the grid must show the work profile's tile (Launcher.showAllAppsFromIntent with the WORK tab). */
    workScroll: Int = 0
) {
    Box(
        modifier
            .graphicsLayer { alpha = ShadeInterpolation.getContentAlpha(progress()) }
            .then(if (close != null) Modifier.nestedScroll(close) else Modifier)
    ) {
        // setInsets' margins: the panel's content keeps clear of the side bars and the cut-out (the panel itself, with its drag, stays flush).
        BoxWithConstraints(Modifier.fillMaxSize().setInsets()) {
            val density = LocalDensity.current
            val label = MaterialTheme.typography.cellLabel
            val lineHeight = with(density) { label.lineHeight.toDp() }
            // A column is a third of the pane on a side: three show, the fourth starts at the edge once scrolled. At the bottom, as many as fit, the
            // column growing with the names: BOTTOM_COLUMN times the label's drawn size over its size at font scale 1 (its sp converted to dp by
            // the density, which Android 14 does not scale linearly, over its sp value), so 96 dp at font scale 1 whatever the names.
            val labelScale = with(density) { label.fontSize.toDp() }.value / label.fontSize.value
            val columns = if (edge == Panel.BOTTOM) (maxWidth / (BOTTOM_COLUMN * labelScale)).toInt().coerceIn(COLUMNS, 10) else COLUMNS
            val columnWidth = maxWidth / columns
            // One icon size for the screen, HomeContent's (DeviceProfile.updateAllAppsIconSize's allAppsIconSizePx), the cell's width where a
            // cell is narrower (allAppsIconSizeInCell): the cell is the column less CELL_SIDE on each side, in pixels as its padding rounds them.
            val iconSize = with(density) { allAppsIconSizeInCell(allAppsIconSizePx, columnWidth.roundToPx() - CELL_SIDE.roundToPx() * 2).toDp() }
            // A slot holds the icon and the label's two lines, the room of the tallest name drawn (rememberLabelHeight), the parts summed in
            // pixels as the cell's paddings and the icon's size round them, so the label is given all of that room.
            val profileTitles = if (state.profiles.any { it.kind == ProfileKind.WORK || it.kind == ProfileKind.PRIVATE }) listOf(
                stringResource(R.string.apps_work), stringResource(R.string.ps_container_lock_title), stringResource(R.string.apps_private),
                stringResource(R.string.ps_container_settings), stringResource(R.string.ps_add_button_label)
            ) else emptyList()
            // An archived app's name starts with the cloud and a space (setTextWithArchivingIcon's "  " + text).
            val labelHeight = rememberLabelHeight(
                pinned.map { it.pin.label } + (state.apps + state.others).map { if (it.isInactiveArchive()) "  " + it.label else it.label } + profileTitles, label, columnWidth
            )
            val labelGap = labelRoom()
            val rowHeight = with(density) { (CELL_PAD.roundToPx() * 2 + iconSize.roundToPx() + labelGap.roundToPx()).toDp() } + labelHeight
            val usable = maxHeight - TOP - lineHeight
            val rows = (usable / rowHeight).toInt().coerceAtLeast(1)
            // The work profile and the private space, each with its apps (an empty one still shows its title and button).
            // AlphabeticalAppsList.addPrivateSpaceItems: `!isPrivateSpaceHidden() && !mPrivateApps.isEmpty()` adds the private space's header. Here the
            // locked space's apps are not listed (LockedPrivate), so what the list does not know stays shown while the state is not STATE_ENABLED: only an
            // unlocked private space with no app has no header (nor Install apps button).
            // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AlphabeticalAppsList.java#L364-L385)
            val profiles = state.profiles.filter { profile ->
                (profile.kind == ProfileKind.WORK) || (profile.kind == ProfileKind.PRIVATE &&
                    (UserProfileManager.getCurrentState(profile, state.profileStates) != UserProfileManager.STATE_ENABLED || state.others.any { it.userSerial == profile.serial }))
            }
            // WorkProfileManager.shouldShowWorkApps: the work apps of a profile in STATE_DISABLED are not listed (addWorkItems adds the disabled card
            // instead: the tile says so, see ProfileCell). The private space keeps its own rule, its apps leave the model's list while it is locked.
            // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/WorkProfileManager.java#shouldShowWorkApps)
            val currentStates = profiles.map { UserProfileManager.getCurrentState(it, state.profileStates) }
            val others = profiles.mapIndexed { b, profile ->
                val showApps = profile.kind != ProfileKind.WORK || WorkProfileManager.shouldShowWorkApps(currentStates[b])
                state.others.filter { showApps && it.userSerial == profile.serial }
            }
            // PrivateProfileManager.updateView, case STATE_ENABLED: the settings gear is visible when isPrivateSpaceSettingsAvailable; and
            // AlphabeticalAppsList.addPrivateSpaceApps adds addPrivateSpaceInstallAppButton in that state only.
            // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#updateView)
            val isEnabled = profiles.mapIndexed { b, profile -> profile.kind == ProfileKind.PRIVATE && currentStates[b] == UserProfileManager.STATE_ENABLED }
            val settings = isEnabled.map { it && state.privateSpaceSettingsAvailable }
            val install = isEnabled.map { it && state.privateSpaceInstallAvailable }
            val placed = pinned.size + state.apps.size
            // At least two rows, so a title and its button fit in a short list. The empty cells that start each block in a new column
            // are not counted: they only fill what is left of a column.
            // WorkProfileManager.addWorkItems: the disabled card, WorkPausedCard (a title, a body, a button), in place of the work apps; it takes a line of the
            // grid, a whole column of the side panels (the grid's whole height).
            val cards = currentStates.map { WorkProfileManager.addWorkItems(it) }.mapIndexed { b, card -> card && profiles[b].kind == ProfileKind.WORK }
            val count = placed + profiles.indices.sumOf { if (cards[it]) rows else 1 + others[it].size + listOf(settings[it], install[it]).count { added -> added } }
            val shownRows = count.coerceIn(minOf(2, rows), rows)
            val blocks = profileBlocks(placed, if (edge == Panel.BOTTOM) columns else shownRows, others, settings, install, cards)
            // WorkPausedCard.onLayout: the model's card is MATCH_PARENT. On a side it is one column of the sideways grid while the longest word of its
            // title and body at ReadableMinSize, and of its button with the button's own padding, fits there; else as many columns as that word needs,
            // up to the panel's visible width. From the bottom the card takes the whole line, whatever this width.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/WorkPausedCard.java#onLayout
            val cardWidth = if (cards.any { it }) {
                val measurer = rememberTextMeasurer()
                val direction = LocalLayoutDirection.current
                val buttonPadding = ButtonDefaults.ContentPadding.calculateLeftPadding(direction) + ButtonDefaults.ContentPadding.calculateRightPadding(direction)
                val title = widestWordPx(listOf(stringResource(R.string.work_apps_paused_title)), MaterialTheme.typography.titleMedium.copy(fontSize = ReadableMinSize), measurer, density)
                val body = widestWordPx(listOf(stringResource(R.string.work_apps_paused_body)), LocalTextStyle.current.copy(fontSize = ReadableMinSize), measurer, density)
                val button = widestWordPx(listOf(stringResource(R.string.work_apps_enable_btn_text)), MaterialTheme.typography.labelLarge, measurer, density)
                val needed = with(density) { maxOf(title, body, button + buttonPadding.roundToPx()) + CELL_SIDE.roundToPx() * 2 }
                val wide = ceil(needed / with(density) { columnWidth.toPx() }).toInt().coerceAtLeast(1)
                minOf(columnWidth * wide, maxWidth)
            } else columnWidth

            // PrivateProfileManager.reset: `previousState == STATE_DISABLED && updatedState == STATE_ENABLED` is postUnlock, which runs
            // expandPrivateSpace: scrollForHeaderToBeVisibleInContainer scrolls to the itemToScrollTo that shows the header (here the private
            // tile; the apps fade in by animateAlphaOfIcons). A STATE_TRANSITION between is not a state: a refused lock goes ENABLED, TRANSITION,
            // ENABLED and unlocks nothing.
            // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#expandPrivateSpace)
            val itemToScrollTo = profiles.indexOfFirst { it.kind == ProfileKind.PRIVATE }
            val updatedState = if (itemToScrollTo >= 0) currentStates[itemToScrollTo] else UserProfileManager.STATE_UNKNOWN
            var previousState by remember { mutableIntStateOf(UserProfileManager.STATE_UNKNOWN) }
            LaunchedEffect(updatedState) {
                if (updatedState != UserProfileManager.STATE_TRANSITION) {
                    if (previousState == UserProfileManager.STATE_DISABLED && updatedState == UserProfileManager.STATE_ENABLED) {
                        // The index of the tile: the cells before it, each earlier block whole, and the empty cells that start its own.
                        val tileIndex = blocks.take(itemToScrollTo).fold(placed) { index, block -> index + block.padding + 1 + block.apps.size + block.extra }
                        grid.animateScrollToItem(tileIndex + blocks[itemToScrollTo].padding)
                    }
                    previousState = updatedState
                }
            }

            // Launcher.showAllAppsWithSelectedTabFromIntent: mAppsView.switchToTab(WORK) -- here the grid scrolls to the work profile's tile, at once,
            // as the private space's header is scrolled to above.
            // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/Launcher.java#showAllAppsFromIntent)
            val workTile = profiles.indexOfFirst { it.kind == ProfileKind.WORK }
            LaunchedEffect(workScroll) {
                if (workScroll > 0 && workTile >= 0) {
                    grid.scrollToItem(blocks.take(workTile).fold(placed) { index, block -> index + block.padding + 1 + block.apps.size + block.extra } + blocks[workTile].padding)
                }
            }

            // The keys of the cells listed now: a menu whose app leaves them is dismissed (PopupContainerWithArrow.dismissInvalidPopup).
            val listed = remember(pinned, state.apps, others) {
                (pinned.map { "pin/" + it.pin.packageName + "/" + it.pin.className + "/" + it.pin.userSerial } +
                    state.apps.map { it.listKey() } + others.flatten().map { it.listKey() }).toSet()
            }
            // Before the model's first load the mark stands in the middle of the panel (Dialer's RecentsScreen), over the empty grid.
            if (!state.loaded) Box(Modifier.fillMaxSize().testTag("loading"), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
            // Nothing to list once loaded (every app hidden, no pinned activity, no profile): the empty view says why and gives its way out, as
            // WorkPausedCard's empty profile says why and gives its button (title, body, one click that undoes the reason); here the click opens the
            // Hidden apps page, where an app is shown again. With no app hidden either, the phone has none to list: the title alone.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/WorkPausedCard.java#onClick
            val nothingToShow = state.loaded && pinned.isEmpty() && state.apps.isEmpty() && profiles.isEmpty()
            if (nothingToShow) {
                val someHidden = state.hidden.isNotEmpty()
                EmptyZone(
                    title = stringResource(R.string.apps_empty_title),
                    message = if (someHidden) stringResource(R.string.apps_empty_text) else "",
                    modifier = Modifier.fillMaxSize(),
                    iconShape = null,
                    actionLabel = if (someHidden) stringResource(R.string.settings_hidden) else null,
                    onAction = if (someHidden) actions.openHidden else null
                )
            } else CompositionLocalProvider(LocalListedKeys provides listed) {
            if (edge == Panel.BOTTOM) {
                // From the bottom the list goes up and down, as the Pixel Launcher's and Trebuchet's drawer: Compose's LazyVerticalGrid
                // (https://developer.android.com/develop/ui/compose/lists, "Lazy grids"), a profile starting a new row (the rest of the
                // row before it is empty cells), the Settings row the last item over the whole width. The panel closes by a drag down
                // once the grid is at its top (the [close] connection).
                //
                // The panel reaches the screen's bottom and the window's bottom inset is the list's own bottom padding:
                // ActivityAllAppsContainerView#applyAdapterSideAndBottomPaddings, bottomPadding = Math.max(mInsets.bottom, mNavBarScrimHeight), set
                // on the adapter holder, whose applyPadding gives the RecyclerView mPadding.bottom (+ bottomOffset, 0 here: no search bar or tab
                // header under it); the list draws its items into that padding, android:clipToPadding="false" in all_apps_rv_layout.xml (a
                // Compose lazy grid draws into its contentPadding by default). The last row, Settings, then ends above the navigation bar and the
                // apps scroll under it.
                // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java#applyAdapterSideAndBottomPaddings)
                // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/res/layout/all_apps_rv_layout.xml)
                // mNavBarScrimHeight is 0 in the base computeNavBarScrimHeight, so the padding is mInsets.bottom alone.
                // not ported: computeNavBarScrimHeight override (no nav bar scrim of our own), grid.allAppsPadding.left and right (the cells
                // fill the width), the work tab's second AdapterHolder (one grid holds every profile).
                val navigationBarInset = navigationBarBottom()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = grid,
                    contentPadding = PaddingValues(top = TOP, bottom = maxOf(navigationBarInset, 0.dp)),
                    // What scrolls past the panel's top fades out as in SMS (FloatingPane.kt's softTopEdge, the panes kit), its strength the
                    // scroll over the fade length as ScrollView.getTopFadingEdgeStrength
                    // (https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/widget/ScrollView.java).
                    modifier = Modifier
                        .fillMaxSize()
                        .softTopEdge({ 0.dp }) {
                            if (grid.firstVisibleItemIndex > 0) 1f
                            else (grid.firstVisibleItemScrollOffset / with(density) { 16.dp.toPx() }).coerceIn(0f, 1f)
                        }
                ) {
                    appCells(pinned, state, profiles, currentStates, blocks, columnWidth, cardWidth, iconSize, actions)
                }
            } else {
                // The block of rows is centred in the pane; the grid is as tall as its rows, so each track is one row high. The panel on the
                // left is the right one mirrored (reverseLayout, https://developer.android.com/develop/ui/compose/lists): its first apps sit
                // at its right, next to the screen, and a swipe right brings the next columns.
                // The screen's direction turns a horizontal grid round (its start is on the right in Arabic), so reverseLayout is turned
                // round with it: the first apps stay where they are, at the left of the right panel and at the right of the left one, and the
                // drag that closes the panel still starts at the grid's start (HomeContent's gridAtStart is the same in both directions).
                Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
                    val reversed = (edge == Panel.LEFT) != (LocalLayoutDirection.current == LayoutDirection.Rtl)
                    // The grid's start lies on the left when the layout is reversed in right to left, or not reversed in left to right.
                    val startOnLeft = reversed == (LocalLayoutDirection.current == LayoutDirection.Rtl)
                    val lengthPx = with(density) { FADING_EDGE_LENGTH.toPx() }
                    FadedEdgeBox(
                        Modifier.fillMaxWidth().height(rowHeight * shownRows),
                        left = { if (startOnLeft) getLeftFadingEdgeStrength(grid, lengthPx) else getRightFadingEdgeStrength(grid, lengthPx) },
                        right = { if (startOnLeft) getRightFadingEdgeStrength(grid, lengthPx) else getLeftFadingEdgeStrength(grid, lengthPx) }
                    ) {
                        LazyHorizontalGrid(
                            rows = GridCells.Fixed(shownRows),
                            state = grid,
                            reverseLayout = reversed,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            appCells(pinned, state, profiles, currentStates, blocks, columnWidth, cardWidth, iconSize, actions)
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * The length of a fading edge, 12 dp
 * (https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/view/ViewConfiguration.java#L70).
 */
internal val FADING_EDGE_LENGTH = 12.dp

/**
 * The strength of the fade at the grid's start, as the left edge of
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/HorizontalScrollView.java#getLeftFadingEdgeStrength
 * the scroll over the length, 1 past it, 0 at rest. mScrollX is the first column's offset here; no item gives 0 as getChildCount() == 0.
 */
internal fun getLeftFadingEdgeStrength(grid: LazyGridState, length: Float): Float {
    if (grid.layoutInfo.totalItemsCount == 0) return 0.0f
    if (grid.firstVisibleItemIndex > 0) return 1.0f
    if (grid.firstVisibleItemScrollOffset < length) return grid.firstVisibleItemScrollOffset / length
    return 1.0f
}

/**
 * The strength at the grid's end, as the right edge of
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/HorizontalScrollView.java#getRightFadingEdgeStrength
 * the span of content beyond the viewport's end over the length. The items' offsets are in the layout's own direction
 * (LazyGridMeasuredItem.offset, mirrored only when placed), so a reversed grid and a right to left screen read the same. While the last
 * item is not laid out, columns lie beyond: 1.
 */
internal fun getRightFadingEdgeStrength(grid: LazyGridState, length: Float): Float {
    val info = grid.layoutInfo
    if (info.totalItemsCount == 0) return 0.0f
    val visible = info.visibleItemsInfo
    if (visible.isEmpty() || visible.maxOf { it.index } < info.totalItemsCount - 1) return 1.0f
    val rightEdge = info.viewportEndOffset - info.afterContentPadding
    val span = visible.maxOf { it.offset.x + it.size.width } - rightEdge
    if (span < length) return (span / length).coerceAtLeast(0f)
    return 1.0f
}

/**
 * Each side of the box fades where apps lie beyond it: an offscreen layer and a gradient drawn with BlendMode.DstIn, as
 * https://raw.githubusercontent.com/android/snippets/main/compose/snippets/src/main/java/com/example/compose/snippets/graphics/GraphicsModifiersSnippets.kt#FadedEdgeBox
 * with its gradient turned to the horizontal and placed at each end over [FADING_EDGE_LENGTH], its alpha at the edge 1 minus the
 * strength ([left] and [right], 0 to 1, read when drawing, left and right whatever the direction of the screen: the kit's softTopEdge, turned).
 * not ported: FadingLazyComments, ListCommentItem (platform: the snippet's preview content only)
 */
@Composable
internal fun FadedEdgeBox(modifier: Modifier = Modifier, left: () -> Float, right: () -> Float, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val length = FADING_EDGE_LENGTH.toPx()
                val l = left()
                if (l > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 1f - l),
                            1f to Color.Black,
                            startX = 0f,
                            endX = length
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
                val r = right()
                if (r > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black,
                            1f to Color.Black.copy(alpha = 1f - r),
                            startX = size.width - length,
                            endX = size.width
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    ) {
        content()
    }
}

// ActivityAllAppsContainerView.setInsets: `mInsets.set(insets); MarginLayoutParams mlp = (MarginLayoutParams) getLayoutParams();
// mlp.leftMargin = insets.left; mlp.rightMargin = insets.right; setLayoutParams(mlp);` the container is kept clear of the system bars and the
// cut-out on its left and right (a phone on its side: the navigation bar or the camera hole). The insets here are WindowInsets.systemBars and
// displayCutout, the margins are absolute (left and right whatever the direction of the screen, as Rect.left and Rect.right are). Used by the
// Apps and Recents panels, side and bottom.
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/ActivityAllAppsContainerView.java#setInsets)
// not ported: the bottom sheet case (`grid.shouldShowAllAppsOnSheet()` gives 0, the sheet being centred in the screen: our bottom panel is screen
// wide, not a sheet), applyAdapterSideAndBottomPaddings (the bottom padding is AppsPanel's own, 6711c0f), grid.allAppsLeftRightMargin and the top
// padding (the header holds the top), InsettableFrameLayout.dispatchInsets (no child view to inset).
@Composable
internal fun Modifier.setInsets(): Modifier {
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val mInsets = insets
    var mlp = this
    val leftMargin = with(density) { mInsets.getLeft(density, direction).toDp() }
    val rightMargin = with(density) { mInsets.getRight(density, direction).toDp() }
    mlp = mlp.absolutePadding(left = leftMargin, right = rightMargin)
    return mlp
}

// The cells of the grid, the same in both directions: the pinned activities, the apps, then each profile's block. A profile starts a new line
// (a column sideways, a row from the bottom): empty cells fill the rest of the line before it, then its tile is one ordinary cell, drawn like
// an app, and its apps follow.
private fun LazyGridScope.appCells(
    pinned: List<PinnedRow>,
    state: LauncherState,
    profiles: List<ProfileInfo>,
    currentStates: List<Int>,
    blocks: List<ProfileBlock<AppEntry>>,
    columnWidth: Dp,
    cardWidth: Dp,
    iconSize: Dp,
    actions: HomeActions
) {
    items(pinned, key = { row -> "pin/" + row.pin.packageName + "/" + row.pin.className + "/" + row.pin.userSerial }) { row ->
        PinnedCell(row, iconSize, actions, Modifier.width(columnWidth))
    }
    items(state.apps, key = { entry -> entry.listKey() }) { entry ->
        AppCell(entry, iconSize, actions, Modifier.width(columnWidth))
    }
    profiles.forEachIndexed { b, profile ->
        items(blocks[b].padding, key = { "pad/" + profile.serial + "/" + it }) {
            Spacer(Modifier.width(columnWidth))
        }
        if (blocks[b].card) {
            // WorkPausedCard: the whole line, the title, the body and the button that turns the work apps on.
            item(key = "profile/" + profile.serial, span = { GridItemSpan(maxLineSpan) }) {
                WorkPausedCard(profile, actions, Modifier.width(cardWidth).padding(horizontal = CELL_SIDE, vertical = CELL_PAD))
            }
            return@forEachIndexed
        }
        item(key = "profile/" + profile.serial) {
            ProfileCell(profile, currentStates[b], iconSize, actions, Modifier.width(columnWidth))
        }
        // PrivateProfileManager.updateView: the private space's header holds the settings gear next to the lock (PrivateSpaceSettingsButton).
        if (blocks[b].settings) {
            item(key = "ps-settings/" + profile.serial) {
                ProfileCell(
                    profile, currentStates[b], iconSize, actions, Modifier.width(columnWidth).then(animateAlphaOfIcons()),
                    beside = AppIcons.Settings, besideLabel = stringResource(R.string.ps_container_settings), onBesideClick = actions.openPrivateSpaceSettings
                )
            }
        }
        // AlphabeticalAppsList.addPrivateSpaceApps: "Add Install Apps Button first", then the apps
        // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/AlphabeticalAppsList.java#L387-L392).
        if (blocks[b].install) {
            item(key = "ps-install/" + profile.serial) {
                ProfileCell(
                    profile, currentStates[b], iconSize, actions, Modifier.width(columnWidth).then(animateAlphaOfIcons()),
                    beside = PanelIcons.Add, besideLabel = stringResource(R.string.ps_add_button_label), onBesideClick = { actions.installToPrivateSpace(profile) },
                    besideDescription = stringResource(R.string.ps_add_button_content_description)
                )
            }
        }
        items(blocks[b].apps, key = { entry -> entry.listKey() }) { entry ->
            AppCell(entry, iconSize, actions, Modifier.width(columnWidth).then(animateAlphaOfIcons()))
        }
    }
}

// The work profile or the private space as one tile of the grid, drawn like an app: the glass pane of an app icon, in the user's shape and
// size, with a glyph on it, and the name under it. A tap pauses or resumes the work apps, locks or unlocks the private space (Trebuchet's
// WorkProfileManager.setWorkProfileEnabled and PrivateProfileManager.setQuietMode ask Android for quiet mode the same way,
// https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/UserProfileManager.java).
// Compared: Trebuchet's private_space_header.xml (a lock pill beside the title) and the Pixel Launcher (the same pill); the tile in the grid is
// iOS's App Library, where each group is one tile among the others. The cell is AppCell's, the glyph is centred in the pane at 45 % of its size.
@Composable
private fun ProfileCell(
    profile: ProfileInfo,
    currentState: Int,
    iconSize: Dp,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    // The cells beside the private space's tile (the settings gear, the Install apps button) are drawn the same way: their own glyph, label and tap.
    beside: ImageVector? = null,
    besideLabel: String = "",
    onBesideClick: () -> Unit = {},
    besideDescription: String = besideLabel
) {
    val work = profile.kind == ProfileKind.WORK
    // PrivateProfileManager.updateView: the unlocked header's lock pill says its action, ps_container_lock_title ("Lock"), and describes the state,
    // ps_container_unlock_button_content_description ("Private, unlocked."); the locked header is the title ("Private", ps_container_title) with a
    // pill of the icon alone described by ps_container_lock_button_content_description ("Private, locked."): its tap unlocks.
    // (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/PrivateProfileManager.java#L370-L430)
    // The paused work profile is WorkPausedCard (the grid's card), not this tile.
    val title = beside?.let { besideLabel } ?: stringResource(if (work) R.string.apps_work else if (profile.quiet) R.string.apps_private else R.string.ps_container_lock_title)
    val action = if (beside != null) besideDescription else stringResource(
        when {
            work -> R.string.apps_pause
            profile.quiet -> R.string.ps_container_lock_button_content_description
            else -> R.string.ps_container_unlock_button_content_description
        }
    )
    // The glyph shows the state: the private space locked or open, the work apps paused or running. In STATE_TRANSITION there is none: the progress
    // indicator is drawn in its place, as PrivateProfileManager.updateView hides the lock pill and shows the transition view
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/PrivateProfileManager.java#updateView).
    val glyph = when {
        beside != null -> beside
        currentState == UserProfileManager.STATE_TRANSITION -> null
        work && profile.quiet -> PanelIcons.WorkOff
        work -> PanelIcons.Work
        profile.quiet -> PanelIcons.Lock
        else -> PanelIcons.LockOpen
    }
    val style = LocalIconStyle.current
    val shape = style.shape.toComposeShape()
    // Themed icons on: the tile is drawn as a themed icon, the shape filled with primaryContainer and the glyph in onPrimaryContainer, the
    // ground and the tint AppIcon passes to renderThemedIcon (Launcher3's ThemedIconDrawable, themed_icon_background_color and themed_icon_color,
    // https://github.com/LineageOS/android_frameworks_libs_systemui/blob/lineage-22.2/iconloaderlib/src/com/android/launcher3/icons/mono/ThemedIconDrawable.kt).
    val ground = if (style.themed) MaterialTheme.colorScheme.primaryContainer else null
    // Themed: the opaque Material pair stays. Not themed: primary on the zone the tile draws (glass on, zoneTint over the ground; off, the opaque
    // zone tone), a sign kept while readable, else the better of primary and onSurface (readableOver, U25 a).
    val look = LocalGlass.current
    val scheme = MaterialTheme.colorScheme
    val glyphTint = if (style.themed) scheme.onPrimaryContainer
    else readableOver(if (look != null) washedGround(look.ground, look.zoneTint) else scheme.zone, scheme.primary, scheme.onSurface, SIGN_CONTRAST)
    val press = rememberIconPress()
    Box(modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                // No click label (BubbleTextView sets none): the action the tap does is the tile's description.
                .semantics { contentDescription = action }
                // While in STATE_TRANSITION a tap does nothing.
                .iconClickable(press, onClick = {
                    if (beside != null) onBesideClick()
                    else if (currentState != UserProfileManager.STATE_TRANSITION) actions.setQuiet(profile, !profile.quiet)
                })
                .padding(horizontal = CELL_SIDE, vertical = CELL_PAD)
        ) {
            Box(Modifier.size(iconSize).then(press.icon), contentAlignment = Alignment.Center) {
                if (ground != null) {
                    Box(Modifier.size(iconSize).background(ground, shape))
                } else {
                    ZoneSurface(shape = shape, modifier = Modifier.size(iconSize)) { }
                }
                if (glyph != null) {
                    Icon(glyph, contentDescription = null, tint = glyphTint, modifier = Modifier.size(iconSize * 0.45f))
                } else {
                    LinearWavyProgress(Modifier.width(iconSize * 0.5f), color = glyphTint, trackColor = glyphTint.copy(alpha = 0.25f))
                }
            }
            CellLabel(title)
        }
    }
}

private const val TAG = "WorkPausedCard"

/**
 * Work profile toggle switch shown at the bottom of AllApps work tab: the card of a paused work profile, its title, its body and its button, whose
 * click turns the work apps on (WorkProfileManager.setWorkProfileEnabled(true): here [HomeActions.setQuiet] to false). A full line of the grid in
 * portrait (onLayout's MATCH_PARENT), as tall as its content on its side (WRAP_CONTENT).
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/allapps/WorkPausedCard.java)
 * not ported: WorkPausedCard's three constructors (a composable has none), ActivityContext.lookupContext (the context is the composition's)
 * not ported: onFinishInflate (the button's click is BoldButton's onClick, below)
 * not ported: onLayout (its height rule is the `height` below, a modifier)
 * not ported: updateStringFromCache, setWorkProfilePausedResources (StringCache holds a managed device's own strings; the resources' are used)
 * not ported: the stats log LAUNCHER_TURN_ON_WORK_APPS_TAP (nothing is logged here)
 */
@Composable
private fun WorkPausedCard(profile: ProfileInfo, actions: HomeActions, modifier: Modifier = Modifier) {
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-lint/src/main/java/androidx/compose/ui/lint/LocalContextResourcesConfigurationReadDetector.kt#LocalContextConfigurationRead
    val configuration = LocalConfiguration.current
    val title = stringResource(R.string.work_apps_paused_title)
    val body = stringResource(R.string.work_apps_paused_body)
    val mBtn = stringResource(R.string.work_apps_enable_btn_text)
    // onClick: "Log.d(TAG, "WorkPausedCard clicked."); getWorkManager().setWorkProfileEnabled(true)"
    fun onClick() {
        Log.d(TAG, "WorkPausedCard clicked.")
        actions.setQuiet(profile, false)
    }
    // onLayout: "getLayoutParams().height = orientation == ORIENTATION_PORTRAIT ? MATCH_PARENT : WRAP_CONTENT"
    val orientation = configuration.orientation
    val height = if (orientation == Configuration.ORIENTATION_PORTRAIT) Modifier.fillMaxHeight() else Modifier.wrapContentHeight()
    Column(modifier.then(height), Arrangement.Center, Alignment.CenterHorizontally) {
        // A word wider than the card shrinks before it breaks (the kit's WholeText).
        WholeText(title, MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        WholeText(body, LocalTextStyle.current, Modifier.padding(vertical = LABEL_GAP * 2), textAlign = TextAlign.Center)
        BoldButton(::onClick) { Text(mBtn) }
    }
}

// A profile's block of the grid: the empty cells that fill the column before it, and its apps. Trebuchet's AlphabeticalAppsList puts the
// private space's header as one item of the list, before its apps, after the others
// (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/allapps/AlphabeticalAppsList.java).
// The unlocked private space adds a settings cell and an Install cell before its apps (PrivateProfileManager.updateView, addPrivateSpaceApps adds
// the install button first): [settings] and [install] say so, [extra] counts them. A paused work profile is [card]: WorkPausedCard, a whole line.
internal class ProfileBlock<T>(val padding: Int, val apps: List<T>, val settings: Boolean = false, val install: Boolean = false, val card: Boolean = false) {
    val extra: Int get() = (if (settings) 1 else 0) + (if (install) 1 else 0)
}

// The blocks of the work profile and the private space, each starting at the first row of a new column: [placed] cells come before the first,
// the column is [rows] cells high, and what is left of the current column ((rows - placed % rows) % rows cells) is filled with empty cells;
// the block is then its header (one cell) and its apps, the next one counting from there. [apps] is the list of each profile's apps.
// Trebuchet's list order (the profiles' apps after the others, AlphabeticalAppsList) in Compose's LazyHorizontalGrid, which fills a column
// top to bottom then the next (https://developer.android.com/develop/ui/compose/lists, "Lazy grids"); the padding is this app's.
internal fun <T> profileBlocks(
    placed: Int,
    rows: Int,
    apps: List<List<T>>,
    settings: List<Boolean> = emptyList(),
    install: List<Boolean> = emptyList(),
    cards: List<Boolean> = emptyList()
): List<ProfileBlock<T>> {
    var used = placed
    return apps.mapIndexed { b, own ->
        val padding = (rows - used % rows) % rows
        val block = ProfileBlock(padding, own, settings.getOrElse(b) { false }, install.getOrElse(b) { false }, cards.getOrElse(b) { false })
        // The paused work card is a whole line (a column sideways, a row from the bottom): the cells of the line before it are empty, none follows it in it.
        used += padding + if (block.card) rows else 1 + own.size + block.extra
        block
    }
}

// A pinned activity as a cell: the app's icon and the activity's label, a tap starts it, a long press offers Remove (the panes kit's PillMenu,
// as the apps' cells; the pinned activity is sdex/ActivityManager's
// https://github.com/sdex/ActivityManager/blob/main/app/src/main/java/com/sdex/activityrunner/shortcut/ShortcutManager.kt).
@Composable
private fun PinnedCell(row: PinnedRow, iconSize: Dp, actions: HomeActions, modifier: Modifier = Modifier) {
    val remove = stringResource(R.string.menu_remove_shortcut)
    // The app's one menu (AppCell's), with Remove added; a pinned activity of an app that is not active keeps Remove alone. The long click's label for
    // TalkBack is Remove (BubbleTextView.java#L535-L545, as the app cells), the cell says its label alone.
    AppCell(
        row.app, iconSize, actions, modifier,
        label = row.pin.label,
        description = row.pin.label,
        deepShortcut = remove,
        listKey = "pin/" + row.pin.packageName + "/" + row.pin.className + "/" + row.pin.userSerial,
        extra = listOf(PillItem(AppIcons.Close, remove, PillMotion.DROP, danger = true) { actions.unpin(row.pin) }),
        keepExtraWhenInactive = true,
        onClick = { actions.launchPinned(row.pin, it) }
    )
}

// The style of the name under an icon: Material 3's bodyMedium, 14 sp, as Frontr's names (nothing under 14 sp, Suite U1:
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/theme/Type.kt#Typography), centred; a word wider than the
// line breaks with a hyphen, Hyphens.Auto at syllable boundaries with the greedy LineBreak.Simple as the kit's WholeText (ui/component/
// GroupLabelSize.kt: a word is moved whole to the next line, only one wider than a line is split).
// https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/Hyphens.kt#Hyphens
// not ported: None, Unspecified, valueOf, toString (Hyphens' other values and its serialisation: the label takes Auto alone)
// CellLabel draws with it and rememberLabelHeight measures the cells of Apps and Recents with it.
internal val Typography.cellLabel: TextStyle
    get() = bodyMedium.copy(textAlign = TextAlign.Center, lineBreak = LineBreak.Simple, hyphens = Hyphens.Auto)

// WholeText's style for a name (ui/component/GroupLabelSize.kt): the line height kept as a ratio of the size (em), so a shrunk name keeps the
// spacing of its own size rather than that of the larger one. cellLabel already holds WholeText's LineBreak.Simple and Hyphens.Auto. CellLabel
// draws with it, rememberLabelHeight measures with it.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#L228-L236
private fun labelStyle(style: TextStyle): TextStyle {
    val maxFontSize = style.fontSize
    val lineHeight = if (style.lineHeight.isSp && maxFontSize.isSp && maxFontSize.value > 0f) (style.lineHeight.value / maxFontSize.value).em else style.lineHeight
    return style.copy(lineHeight = lineHeight)
}

// The label under an icon, in [cellLabel], drawn as the kit's WholeText draws a name (ui/component/GroupLabelSize.kt): BasicText with
// AutoSizeLineBreakParts, so while one word of the name is wider than the line it shrinks, from the style's size (larger under Settings' Text size)
// down to ReadableMinSize, 14 sp, never under; only then does Hyphens.Auto break the word. The colour falls back to LocalContentColor as Material's
// Text does. Two lines at most (BubbleTextView's android:maxLines="2"), what is left past the second ends in an ellipsis (Suite U1).
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#WholeText
// not ported: WholeText (taken as CellLabel: its modifier the label's gap above it, its color the content colour, its textAlign cellLabel's
// centring, and two lines at most)
@Composable
internal fun CellLabel(text: String, archived: Boolean = false) {
    // The model's pref_drawer_show_labels off: the icon alone, the cell keeping its name as its content description (BubbleTextView's, set by the
    // cell's semantics); no gap and no room is left for the name (labelRoom, rememberLabelHeight).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_drawer_show_labels
    if (!LocalShowLabels.current) return
    val style = MaterialTheme.typography.cellLabel
    val maxFontSize = style.fontSize
    val drawn = labelStyle(style).copy(color = style.color.takeOrElse { LocalContentColor.current })
    val measurer = rememberTextMeasurer()
    val autoSize = remember(measurer, drawn) {
        if (maxFontSize.isSp && maxFontSize.value > ReadableMinSize.value) AutoSizeLineBreakParts(measurer, drawn, ReadableMinSize, maxFontSize, LABEL_STEP) else null
    }
    if (archived) {
        // BubbleTextView.applyLabel: an inactive archive's name starts with the cloud (setTextWithArchivingIcon, HomeParts.kt).
        val (spannable, imageSpan) = setTextWithArchivingIcon(text, drawn.color)
        BasicText(
            spannable,
            modifier = Modifier.padding(top = LABEL_GAP),
            style = drawn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            inlineContent = imageSpan,
            autoSize = autoSize
        )
        return
    }
    BasicText(
        text,
        modifier = Modifier.padding(top = LABEL_GAP),
        style = drawn,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = autoSize
    )
}

// The widest word of [labels] in [style], in pixels, each part on one line with TextMeasurer, as Recents measures its names.
// https://raw.githubusercontent.com/213YaZ786/Launcher/main/app/src/main/java/com/yaz/launcher/feature/home/RecentsPanel.kt#RecentsPanel
// not ported: RecentsPanel (in app/src/main/java/com/yaz/launcher/feature/home/RecentsPanel.kt#RecentsPanel)
private fun widestWordPx(labels: List<String>, style: TextStyle, measurer: TextMeasurer, density: Density): Int =
    labels.flatMap { lineBreakParts(it) }.distinct()
        .map { measurer.measure(it, style, softWrap = false, maxLines = 1, density = density).size.width }
        .maxOrNull() ?: 0

// The height the names take under the icons: the tallest of [labels] laid out as CellLabel lays it out (its style, labelStyle, at the size its
// AutoSizeLineBreakParts gives the name, getFontSize below; softWrap, two maxLines at most, TextOverflow.Ellipsis) within the cell's text width,
// never less than two of the style's lines (Trebuchet's cell keeps the room of its label's lines whatever the name). Some scripts stand taller
// than the style's line height (an Arabic line 57 px where bodyMedium's is 52.5 px) and the 200 % font scales the line height apart from the
// size, so the room is measured on the names themselves: a cell measured on two line heights alone made Compose fit the ellipsis to one line
// (MultiParagraph: "Constraints.maxHeight helps defining the number of lines that fit with ellipsis"). Each name laid out by TextMeasurer.measure
// with the cell's density and layoutDirection, the constraints' maxWidth the cell's width less CELL_SIDE on each side in pixels as the padding
// rounds them; once per list, style and width.
// https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextMeasurer.kt#measure
// not ported: measure (TextMeasurer's own, called as it is)
@Composable
internal fun rememberLabelHeight(labels: List<String>, style: TextStyle, cellWidth: Dp): Dp {
    val showLabels = LocalShowLabels.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    return remember(labels, style, cellWidth, density, layoutDirection, showLabels) {
        if (!showLabels) return@remember 0.dp
        with(density) {
            val constraints = Constraints(maxWidth = (cellWidth.roundToPx() - CELL_SIDE.roundToPx() * 2).coerceAtLeast(0))
            val lines = ceil(style.lineHeight.toPx() * 2).toInt()
            val drawn = labelStyle(style)
            val maxFontSize = style.fontSize
            val tallest = labels.maxOfOrNull { text ->
                // CellLabel's size: its AutoSizeLineBreakParts above ReadableMinSize, the style's size otherwise.
                val fontSize = if (maxFontSize.isSp && maxFontSize.value > ReadableMinSize.value) {
                    getFontSize(textMeasurer, drawn, ReadableMinSize, maxFontSize, LABEL_STEP, constraints, text)
                } else maxFontSize
                textMeasurer.measure(
                    text = text,
                    style = drawn.copy(fontSize = fontSize),
                    overflow = TextOverflow.Ellipsis,
                    softWrap = true,
                    maxLines = 2,
                    constraints = constraints,
                    layoutDirection = layoutDirection,
                    density = density
                ).size.height
            } ?: 0
            maxOf(tallest, lines).toDp()
        }
    }
}

// The size CellLabel's AutoSizeLineBreakParts gives [text] within [constraints], found the same way: its getFontSize, TextAutoSize.StepBased's
// search of the largest size from [minFontSize] by [stepSize] up to [maxFontSize], its overflow a part of the text (lineBreakParts) wider than the
// line (didOverflow). AutoSizeLineBreakParts cannot be asked outside the text's own layout: its receiver, Compose's TextAutoSizeLayoutScope, is
// sealed and only MultiParagraphLayoutCache makes one, so the same search runs here on the Density the label is laid out with (the scope is that
// Density).
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#AutoSizeLineBreakParts
// not ported: equals (nothing kept to compare: CellLabel remembers AutoSizeLineBreakParts itself)
// not ported: hashCode (the same)
private fun Density.getFontSize(
    measurer: TextMeasurer,
    style: TextStyle,
    minFontSize: TextUnit,
    maxFontSize: TextUnit,
    stepSize: TextUnit,
    constraints: Constraints,
    text: String
): TextUnit {
    val parts = lineBreakParts(text)
    val step = stepSize.toPx()
    val smallest = minFontSize.toPx()
    val largest = maxFontSize.toPx()
    if (largest <= smallest || step <= 0f) return maxFontSize
    var min = smallest
    var max = largest

    var current = (min + max) / 2

    while ((max - min) >= step) {
        if (didOverflow(measurer, style, constraints, parts, current.toSp())) {
            max = current
        } else {
            min = current
        }
        current = (min + max) / 2
    }
    // used size minus minFontSize must be divisible by stepSize
    current = (floor((min - smallest) / step) * step + smallest)

    // We have found a size that fits, but we can still try one step up
    if ((current + step) <= largest) {
        if (!didOverflow(measurer, style, constraints, parts, (current + step).toSp())) {
            current += step
        }
    }

    return current.toSp()
}

// AutoSizeLineBreakParts.didOverflow: a part measured on one line, with no width limit, wider than the line the text is given, at the density and
// font scale of the label's own layout.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#AutoSizeLineBreakParts
private fun Density.didOverflow(measurer: TextMeasurer, style: TextStyle, constraints: Constraints, parts: List<String>, fontSize: TextUnit): Boolean {
    if (!constraints.hasBoundedWidth) return false
    val sized = style.copy(fontSize = fontSize)
    return parts.any { measurer.measure(it, sized, softWrap = false, maxLines = 1, density = this).size.width > constraints.maxWidth }
}

/**
 * One app: its icon, its label under it (two lines at most, at 14 sp at least, a long word hyphenated, the rest ellipsized). Tap starts it; a
 * long press opens the menu of the app (PopupContainerWithArrow.showForIcon: its shortcuts, Update in Store, Activities, App info, Hide, Uninstall),
 * the one menu the pinned and Recents cells use too through the parameters: the cell's [label], its [description] for TalkBack, what its [column]
 * adds (Recents' drag), the [longClickLabel], the [extra] rows (Remove, Remove from this list) and what a tap does ([onClick], given the cell's
 * launch source). The rows are known in the long press's frame (populateAndShowRows) and the shortcuts fill theirs after (createUpdateRunnable).
 * Taken from this function of the app's last release, with the rows moved out of the wait for the query:
 * (https://raw.githubusercontent.com/213YaZ786/Launcher/main/app/src/main/java/com/yaz/launcher/feature/home/AppsPanel.kt#AppCell)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppCell(
    entry: AppEntry,
    iconSize: Dp,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    label: String = entry.label,
    // BubbleTextView.applyLabel: the label TalkBack reads, "Chrome, Work" for a work app, "Disabled ..." for a suspended one; the text drawn stays the label.
    description: String = entry.applyContentDescription(),
    column: Modifier = Modifier,
    deepShortcut: String = stringResource(R.string.action_deep_shortcut),
    listKey: String = entry.listKey(),
    extra: List<PillItem> = emptyList(),
    keepExtraWhenInactive: Boolean = false,
    onClick: (LaunchSource?) -> Unit = { actions.launchFrom(entry, it) }
) {
    val menu = rememberPillMenu()
    CloseOnHome(menu)
    val container = remember { PopupContainerWithArrow(menu) }
    val launchSource = rememberLaunchSource()
    val marks = LocalAppMarks.current
    val dragLayer = LocalDragLayer.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge
    val availableWidth = with(LocalDensity.current) { SHORTCUT_TEXT_WIDTH.toPx() }
    val keepExtra = keepExtraWhenInactive && extra.isNotEmpty()
    val supportsShortcuts = supportsShortcuts(entry)
    // BubbleTextView.applyLabel: `infoWithIcon.isInactiveArchive()`; its tap is the normal start (ItemClickHandler.startAppShortcutOrInfoActivity), Android
    // asks to restore the app when LauncherApps.startMainActivity starts an archived one.
    val archived = entry.isInactiveArchive()
    val unarchiving = stringResource(R.string.app_unarchiving_action)
    // PopupPopulator.createUpdateRunnable's query, off the main thread; the cell's coroutine goes with the cell.
    LaunchedEffect(container.update) {
        if (container.update > 0) container.shortcutViews = createUpdateRunnable(entry, actions)
    }
    // PopupContainerWithArrow.dismissInvalidPopup, as the list or the app changes.
    val listed = LocalListedKeys.current
    val isAttachedToWindow = listed == null || listKey in listed
    LaunchedEffect(isAttachedToWindow, supportsShortcuts, keepExtra, menu.shown) {
        container.dismissInvalidPopup(isAttachedToWindow, supportsShortcuts || keepExtra)
    }
    val info = stringResource(R.string.menu_app_info)
    val uninstall = stringResource(R.string.menu_uninstall)
    val hide = stringResource(R.string.menu_hide)
    val activities = stringResource(R.string.menu_activities)
    val updateInStore = stringResource(R.string.menu_update_in_store)
    val shortcuts = container.shortcutViews
    val items = extra + if (!supportsShortcuts) emptyList() else (0 until container.deepShortcutCount).mapNotNull { i ->
        val shortcut = shortcuts?.getOrNull(i)
        when {
            shortcut != null -> PillItem(
                AppIcons.Play,
                applyShortcutInfo(shortcut, availableWidth) { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width.toFloat() },
                PillMotion.BOUNCE
            ) { actions.startShortcut(shortcut, launchSource.getActivityLaunchOptions()) }
            // The row waits for its shortcut (the model's view is there, empty, until the update runnable posts it); once the query is done a
            // row with no shortcut goes.
            shortcuts == null -> PillItem(AppIcons.Play, "", PillMotion.BOUNCE) { }
            else -> null
        }
    } + if (!supportsShortcuts) emptyList() else listOfNotNull(
        // An app of ours with an update waiting: the installer's page of the app (Store's root when it has none).
        if (marks.update(entry)) PillItem(AppIcons.ArrowCircleUp, updateInStore, PillMotion.BOUNCE) { actions.openAppMarket(entry) } else null,
        // The activities of an app of the main profile only: another profile's packages are not visible to this app, and an explicit intent
        // could not start an activity there.
        if (entry.profile == ProfileKind.MAIN) PillItem(PanelIcons.Code, activities, PillMotion.BOUNCE) { actions.openActivities(entry) } else null,
        PillItem(AppIcons.Info, info, PillMotion.WIGGLE) { actions.appInfo(entry, launchSource.getActivityLaunchOptions()) },
        PillItem(PanelIcons.VisibilityOff, hide, PillMotion.WIGGLE) { actions.hide(entry) },
        // SecondaryDropTarget's UNINSTALL for the owner's and the work profile's apps, SystemShortcut.UNINSTALL_APP for the private space's.
        if (container.buttonType == AppActions.UNINSTALL || container.uninstallApp) PillItem(AppIcons.Delete, uninstall, PillMotion.DROP, danger = true) { actions.uninstall(entry) } else null
    )
    val press = rememberIconPress()
    // PopupContainerWithArrow.showForIcon: the menu opens in the long press's frame, with its rows known.
    val showForIcon = { container.showForIcon(entry, dragLayer, marks, actions, keepExtra); Unit }
    // LauncherAccessibilityDelegate.getSupportedActions: Shortcut Menu and Uninstall as TalkBack's custom actions (point 32).
    val supportedActions = getSupportedActions(entry, entry, actions, showForIcon)
    Box(modifier.then(menu.tracker)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .then(column)
                .then(launchSource.cell)
                // BubbleTextView.onInitializeAccessibilityNodeInfo adds the action's label for TalkBack; the long click opens the shortcut menu
                // (R.string.action_deep_shortcut). BubbleTextView sets no click label: the tap says the description alone.
                // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/src/com/android/launcher3/BubbleTextView.java#L535-L545)
                .semantics {
                    contentDescription = description
                    onLongClick(label = deepShortcut, action = null)
                    // BubbleTextView.onInitializeAccessibilityNodeInfo: an inactive archive's click is "download and restore" (ACTION_CLICK's label).
                    if (archived) onClick(label = unarchiving, action = null)
                }
                .then(if (archived) Modifier.testTag(ARCHIVED_TAG) else Modifier)
                .then(supportedActions)
                .iconClickable(
                    press,
                    onLongClick = showForIcon,
                    onClick = { onClick(launchSource.getActivityLaunchOptions()) }
                )
                .padding(horizontal = CELL_SIDE, vertical = CELL_PAD)
        ) {
            AppIcon(entry, iconSize, launchSource.iconBounds.then(menu.iconBounds).then(press.icon), forceHideDot = menu.shown && !menu.leaving)
            CellLabel(label, archived)
        }
        // A home screen's menu: beside the icon, which stays (Trebuchet's PopupContainerWithArrow).
        PillMenu(menu, items, placement = PillPlacement.BESIDE)
    }
}

// The text of a shortcut's row: the menu's pane at its least width (PillMenu's PANE_WIDTH, 260 dp) less its row's paddings, 16 dp each side, the
// icon, 24 dp, and the space between, 12 dp (GlassMenu's DropdownMenuItemContent), in the row's own style (bodyLarge).
private val SHORTCUT_TEXT_WIDTH = 260.dp - 32.dp - 24.dp - 12.dp

/** The test tag of an archived app's cell. */
internal const val ARCHIVED_TAG = "archived"

/**
 * DeepShortcutView.applyShortcutInfo's label: the long label as long as it exists and fits, else the short one. [measureText] is the width of a text
 * in the row's style, [availableWidth] the room the row's text has.
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/shortcuts/DeepShortcutView.java#applyShortcutInfo)
 * not ported: DeepShortcutView (platform: the row is a PillItem)
 * not ported: onFinishInflate (platform: the row is a PillItem)
 * not ported: setBackground (platform: the row is a PillItem)
 * not ported: setBackgroundResource (platform: the row is a PillItem)
 * not ported: tryUpdateTextBackground (platform: the row is a PillItem)
 * not ported: getBubbleText (platform: the row is a PillItem)
 * not ported: setWillDrawIcon (platform: the row has no icon of the shortcut)
 * not ported: willDrawIcon (platform: the row has no icon of the shortcut)
 * not ported: getIconCenter (platform: the row is a PillItem)
 * not ported: getFinalInfo (platform: no workspace to drop the shortcut on)
 * not ported: getIconView (platform: the row has no icon of the shortcut)
 * not ported: getDetail (the row keeps its ShortcutInfo in its action)
 */
internal fun applyShortcutInfo(detail: ShortcutInfo, availableWidth: Float, measureText: (String) -> Float): String {
    // Use the long label as long as it exists and fits.
    val longLabel = detail.longLabel
    val usingLongLabel = !longLabel.isNullOrEmpty() && measureText(longLabel.toString()) <= availableWidth
    return (if (usingLongLabel) longLabel else detail.shortLabel ?: detail.longLabel ?: detail.id).toString()
}

/**
 * PopupPopulator.createUpdateRunnable: the shortcuts of [originalInfo]'s activity in its user, `withContainer(activity)` and PUBLISHED, sorted and
 * cut by sortAndFilterShortcuts (all behind [HomeActions.shortcuts]), off the main thread; the caller applies them to its [shortcutViews]' rows.
 * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/PopupPopulator.java#createUpdateRunnable)
 * not ported: sortAndFilterShortcuts (in data/apps/AppShortcuts#sortAndFilter)
 */
internal suspend fun createUpdateRunnable(originalInfo: AppEntry, actions: HomeActions): List<ShortcutInfo> {
    val shortcuts = actions.shortcuts(originalInfo)
    return shortcuts
}

/**
 * PopupContainerWithArrow, the state of an app's menu: the rows of its [menu] are known in the long press's frame (the count of deep shortcut rows
 * and the system shortcuts' answers), the shortcuts fill their rows after.
 */
internal class PopupContainerWithArrow(val menu: PillMenuState) {
    var deepShortcutCount by mutableIntStateOf(0)
    var buttonType by mutableIntStateOf(AppActions.INVALID)
    var uninstallApp by mutableStateOf(false)

    /** The shortcuts of the deep shortcut rows: null until the update runnable is done. */
    var shortcutViews by mutableStateOf<List<ShortcutInfo>?>(null)

    /** Goes up each time the rows are to be filled. */
    var update by mutableIntStateOf(0)

    /**
     * Shows a popup with shortcuts associated with a Launcher icon: none when another menu is open (getOpen) or when the app is not active
     * (ShortcutUtil.supportsShortcuts); else the rows are counted and decided at once (populateAndShowRows) and the menu opens, without a second
     * haptic (View.performLongClick's was given before). [keepExtra]: the cell's own rows stay for an app that is not active.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/PopupContainerWithArrow.java#showForIcon)
     * @return the container if shown or null.
     * not ported: PopupContainerWithArrow (platform: the menu is the kit's PillMenu)
     * not ported: getAccessibilityInitialFocusView (platform: PillMenu's own semantics)
     * not ported: getAccessibilityDelegate (platform: PillMenu's own semantics)
     * not ported: onInterceptTouchEvent (platform: PillMenu's own touches)
     * not ported: isOfType (platform: one type of floating view here)
     * not ported: getItemClickListener (platform: each PillItem has its action)
     * not ported: setPopupItemDragHandler (platform: no drag out of the menu, nothing to drop on)
     * not ported: getItemDragHandler (platform: no drag out of the menu, nothing to drop on)
     * not ported: onControllerInterceptTouchEvent (platform: no touch controller)
     * not ported: canShow (platform: the menu is shown as soon as it is opened)
     * not ported: configureForLauncher (platform: no drag controller, no live update handler)
     * not ported: loadAppShortcuts (in AppsPanel.kt#rememberAppPopup)
     * not ported: addAllShortcuts (in AppsPanel.kt#rememberAppPopup)
     * not ported: getWidgetShortcut (platform: no widgets)
     * not ported: getNonWidgetSystemShortcuts (in AppsPanel.kt#rememberAppPopup)
     * not ported: addSystemShortcuts (in AppsPanel.kt#rememberAppPopup)
     * not ported: addSystemShortcutsIconsOnly (platform: no icons only layout)
     * not ported: addDeepShortcuts (in AppsPanel.kt#rememberAppPopup)
     * not ported: getOriginalIcon (platform: the cell's icon is marked by PillMenuState.iconBounds)
     * not ported: getSystemShortcutContainer (platform: the rows are one list)
     * not ported: getWidgetContainer (platform: no widgets)
     * not ported: setWidgetContainer (platform: no widgets)
     * not ported: getTitleForAccessibility (platform: PillMenu's own semantics)
     * not ported: getTargetObjectLocation (platform: PillMenu's placeBeside)
     * not ported: updateHiddenShortcuts (platform: no shortcut hidden under a drag)
     * not ported: initializeWidgetShortcut (platform: no widgets)
     * not ported: initializeSystemShortcut (platform: the rows are PillItems)
     * not ported: createPreDragCondition (platform: no drag out of the menu)
     * not ported: onDropCompleted (platform: no drag out of the menu)
     * not ported: onDragStart (platform: no drag out of the menu)
     * not ported: onDragEnd (platform: no drag out of the menu)
     * not ported: onCreateCloseAnimation (platform: PillMenu's own exit)
     * not ported: closeComplete (platform: PillMenu's own exit)
     * not ported: getOpen (in feature/home/HomeParts.kt#getOpenView)
     */
    fun showForIcon(icon: AppEntry, dragLayer: BaseDragLayer?, popupDataProvider: AppMarks, actions: HomeActions, keepExtra: Boolean): PopupContainerWithArrow? {
        if (getOpenView(dragLayer) != null) {
            // There is already an items container open, so don't open this one.
            return null
        }
        val item = icon
        val active = supportsShortcuts(item)
        if (!active && !keepExtra) {
            return null
        }
        val deepShortcutCount = if (active) minOf(popupDataProvider.getShortcutCountForItem(item), AppShortcuts.MAX_SHORTCUTS) else 0
        // The system shortcuts: Uninstall's answers, asked here on the main thread as the model asks them (SecondaryDropTarget.setupItemInfo).
        buttonType = if (active) actions.setupItemInfo(item) else AppActions.INVALID
        uninstallApp = active && actions.uninstallApp(item)
        this.deepShortcutCount = deepShortcutCount
        shortcutViews = null
        if (deepShortcutCount > 0) update++
        menu.open(haptic = false)
        return this
    }

    /**
     * Dismisses the popup if it is no longer valid: its app is no longer in the panel's list, or no longer supports shortcuts.
     * (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/popup/PopupContainerWithArrow.java#dismissInvalidPopup)
     */
    fun dismissInvalidPopup(isAttachedToWindow: Boolean, supportsShortcuts: Boolean) {
        val popup = this
        if (popup.menu.shown && (!isAttachedToWindow || !supportsShortcuts)) {
            popup.menu.close()
        }
    }
}

private val TOP = 14.dp
internal val CELL_PAD = 6.dp
internal val CELL_SIDE = 2.dp
internal val LABEL_GAP = 4.dp

/**
 * Whether the names are drawn under the icons of Apps and Recents: the model's pref_drawer_show_labels, default true, provided by AppSurface from
 * the settings' drawerShowLabels.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/res/xml/launcher_preferences.xml#pref_drawer_show_labels
 */
val LocalShowLabels = staticCompositionLocalOf { true }

/** The gap between an icon and its name: none while the names are hidden. */
@Composable
internal fun labelRoom(): Dp = if (LocalShowLabels.current) LABEL_GAP else 0.dp
// AutoSizeLineBreakParts' own stepSize (GroupLabelSize.kt), given to CellLabel's autoSize and to getFontSize alike.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GroupLabelSize.kt#AutoSizeLineBreakParts
private val LABEL_STEP = 0.5.sp

/** About as wide as a column at the bottom. */
private val BOTTOM_COLUMN = 96.dp
