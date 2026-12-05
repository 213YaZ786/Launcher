package com.yaz.launcher.ui.component

// The kit's PillMenu placed beside its item (Launcher point 13, Modules point 2): placeBeside, Trebuchet's ArrowPopup.orientAboutObject,
// onLayout and setPivotForOpenCloseAnimation, with getTargetObjectLocation and Launcher.getPopupTarget, called with rects and sizes. Each case
// is the arithmetic of the source worked by hand at density 1, so its dimensions are dimens.xml's dp as pixels: extraVerticalSpace 13
// (popup_arrow_height 10, popup_arrow_vertical_offset -1, popup_vertical_padding 4), xOffset the icon's half width less 26 and the pivot 26 from
// the aligned side (popup_arrow_horizontal_center_offset), 2 between two groups (popup_margin).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/popup/ArrowPopup.java#orientAboutObject
// Robolectric runs android.view.Gravity, which the port keeps.
import android.view.Gravity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class PillPlacementTest {

    private val dimens = PopupDimens.from(Density(1f))

    // A 400 by 900 window, the status bar 24 high, the navigation bar 48, the kit's margin 12 on each side.
    private val dragLayer = IntRect(0, 0, 400, 900)
    private val insets = IntRect(0, 24, 0, 48)

    // Two groups (the actions, then the dangerous one): 300 high before the 2 between them.
    private fun place(icon: IntRect, width: Int = 260, height: Int = 300, rtl: Boolean = false, margin: Int = 12) =
        placeBeside(icon, width, height, 2, dragLayer, insets, margin, rtl, dimens)

    @Test
    fun dimensionsAreTrebuchets() {
        assertEquals(12, dimens.arrowWidth)
        assertEquals(10, dimens.arrowHeight)
        assertEquals(-1, dimens.arrowOffsetVertical)
        assertEquals(20, dimens.arrowOffsetHorizontal)
        assertEquals(2, dimens.childContainerMargin)
        assertEquals(4, dimens.extraVerticalOffset)
        assertEquals(32f, dimens.optionsMenuThumbSize)
        // A 420 dpi phone: getDimensionPixelSize's rounding (12 dp is 31.5 px, 32; -1 dp is -2.625 px, -3).
        val phone = PopupDimens.from(Density(2.625f))
        assertEquals(32, phone.arrowWidth)
        assertEquals(-3, phone.arrowOffsetVertical)
        assertEquals(68 - 16, phone.arrowOffsetHorizontal)
    }

    // Room above and to the right: above the icon, aligned to its left, the arrow's place (26 in) over the icon's middle.
    @Test
    fun aboveStartAligned() {
        val place = place(IntRect(40, 500, 96, 556))
        // x: 40 + (28 - 26); bottom: the icon's top less 13 and the 2 between the groups.
        assertEquals(IntOffset(42, 500 - 13 - 2 - 302), place.offset)
        assertTrue(place.isLeftAligned)
        assertTrue(place.isAboveIcon)
        assertEquals(0, place.gravity)
        // It grows from the arrow's place at its bottom.
        assertEquals(Offset(26f, 302f), place.pivot)
    }

    // Near the far edge it does not fit aligned to the left: aligned to the icon's right instead.
    @Test
    fun endAlignedNearTheFarEdge() {
        val place = place(IntRect(320, 500, 376, 556))
        assertEquals(IntOffset(376 - 260 - 2, 183), place.offset)
        assertFalse(place.isLeftAligned)
        assertTrue(place.isAboveIcon)
        assertEquals(Offset(260f - 26f, 302f), place.pivot)
        // The arrow's place, 26 from its right edge, is over the icon's middle.
        assertEquals(348, place.offset.x + 260 - 26)
    }

    // On the top row there is no room above: below the icon, 13 under it, growing from its top.
    @Test
    fun belowOnTheTopRow() {
        val place = place(IntRect(40, 60, 96, 116))
        assertEquals(IntOffset(42, 116 + 13), place.offset)
        assertTrue(place.isLeftAligned)
        assertFalse(place.isAboveIcon)
        assertEquals(Offset(26f, 0f), place.pivot)
    }

    // Too tall for above or below: centred vertically in the window, beside the icon on its right.
    @Test
    fun centredVerticallyWhenNeitherFits() {
        val place = place(IntRect(40, 400, 96, 456), height = 700)
        assertEquals(Gravity.CENTER_VERTICAL, place.gravity)
        assertEquals(IntOffset(96, 900 / 2 - 702 / 2), place.offset)
        assertTrue(place.isLeftAligned)
        assertTrue(place.isAboveIcon)
        assertEquals(Offset(26f, 702f), place.pivot)
    }

    // Right to left: where both sides fit, aligned to the icon's right first; left to right, to its left.
    @Test
    fun rightToLeftAlignsToTheRightFirst() {
        val icon = IntRect(120, 500, 176, 556)
        val ltr = place(icon, width = 160)
        val rtl = place(icon, width = 160, rtl = true)
        assertEquals(IntOffset(122, 183), ltr.offset)
        assertTrue(ltr.isLeftAligned)
        assertEquals(IntOffset(176 - 160 - 2, 183), rtl.offset)
        assertFalse(rtl.isLeftAligned)
        assertEquals(Offset(160f - 26f, 302f), rtl.pivot)
    }

    // Wider than the room on either side: onLayout centres it across, still above the icon.
    @Test
    fun centredAcrossWhenWiderThanTheRoom() {
        val place = place(IntRect(160, 500, 216, 556), width = 380)
        assertEquals(Gravity.CENTER_HORIZONTAL, place.gravity)
        assertEquals(IntOffset(400 / 2 - 380 / 2, 183), place.offset)
        assertTrue(place.isAboveIcon)
    }

    // The status bar counts: an icon whose menu would reach under it opens below.
    @Test
    fun theStatusBarCounts() {
        val place = place(IntRect(40, 330, 96, 386))
        // 330 - 315 = 15, not under the margin's 12 and the bar's 24.
        assertFalse(place.isAboveIcon)
        assertEquals(IntOffset(42, 386 + 13), place.offset)
    }

    // The margin counts: no group ends on the screen's edge. Trebuchet's placing (margin 0) lets one end 8 from the right edge and 1 under the
    // status bar; with the kit's 12 its canBeLeftAligned fails, it aligns to the icon's right, and its isAboveIcon fails, it opens below.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Trebuchet/lineage-22.2/src/com/android/launcher3/popup/ArrowPopup.java#orientAboutObject
    @Test
    fun theMarginCounts() {
        val targetRect = IntRect(200, 500, 256, 556)
        val trebuchet = place(targetRect, width = 190, margin = 0)
        assertEquals(IntOffset(202, 183), trebuchet.offset)
        assertTrue(trebuchet.isLeftAligned)
        val kit = place(targetRect, width = 190)
        assertEquals(IntOffset(256 - 190 - 2, 183), kit.offset)
        assertFalse(kit.isLeftAligned)
        val underTheBar = IntRect(40, 340, 96, 396)
        // 340 - 315 = 25: past the bar's 24, not past it and the margin.
        assertTrue(place(underTheBar, margin = 0).isAboveIcon)
        val below = place(underTheBar)
        assertFalse(below.isAboveIcon)
        assertEquals(IntOffset(42, 396 + 13), below.offset)
    }

    // The target: the icon the line marked, else the item; a press, Launcher.getPopupTarget's 32 square about it, the window's middle when
    // the press has no place; OptionsPopupView rounds it out.
    @Test
    fun targets() {
        val item = Rect(30f, 480f, 130f, 600f)
        assertEquals(IntRect(52, 486, 108, 542), getTargetObjectLocation(item, Rect(52f, 486f, 108f, 542f), null))
        assertEquals(IntRect(30, 480, 130, 600), getTargetObjectLocation(item, null, null))
        assertEquals(Rect(84f, 184f, 116f, 216f), getPopupTarget(100f, 200f, dragLayer, dimens))
        assertEquals(Rect(184f, 434f, 216f, 466f), getPopupTarget(-1f, -1f, dragLayer, dimens))
        assertEquals(IntRect(84, 183, 117, 216), getTargetObjectLocation(item, null, Rect(84.4f, 183.6f, 116.2f, 216f)))
    }
}
