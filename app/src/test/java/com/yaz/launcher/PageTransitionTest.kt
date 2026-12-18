package com.yaz.launcher

// Point 43: the four platform activity animations as the NavHost plays them, read value for value from
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/anim/activity_open_enter.xml (and its three sisters)
// and the interpolator https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/res/res/interpolator/fast_out_extra_slow_in.xml
import androidx.compose.animation.core.LinearEasing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class PageTransitionTest {

    @Test
    fun activityOpenEnterFadesInAfter50msFor83msAndSlidesFrom96dpFor450ms() {
        assertEquals(50, activity_open_enter_alpha.delay)
        assertEquals(83, activity_open_enter_alpha.durationMillis)
        assertSame(LinearEasing, activity_open_enter_alpha.easing)
        assertEquals(96, activity_open_enter_fromXDelta)
        assertEquals(0, activity_open_enter_toXDelta)
        assertEquals(0, activity_open_enter_translate.delay)
        assertEquals(450, activity_open_enter_translate.durationMillis)
        assertSame(fast_out_extra_slow_in, activity_open_enter_translate.easing)
    }

    @Test
    fun activityOpenExitSlidesTo96dpLeftFor450msAndHoldsItsAlpha() {
        assertEquals(0, activity_open_exit_alpha.delay)
        assertEquals(450, activity_open_exit_alpha.durationMillis)
        assertSame(standard_accelerate, activity_open_exit_alpha.easing)
        assertEquals(0, activity_open_exit_fromXDelta)
        assertEquals(-96, activity_open_exit_toXDelta)
        assertEquals(450, activity_open_exit_translate.durationMillis)
        assertSame(fast_out_extra_slow_in, activity_open_exit_translate.easing)
    }

    @Test
    fun activityCloseEnterSlidesBackFromMinus96dpFor450ms() {
        assertEquals(0, activity_close_enter_alpha.delay)
        assertEquals(450, activity_close_enter_alpha.durationMillis)
        assertSame(LinearEasing, activity_close_enter_alpha.easing)
        assertEquals(-96, activity_close_enter_fromXDelta)
        assertEquals(0, activity_close_enter_toXDelta)
        assertEquals(450, activity_close_enter_translate.durationMillis)
        assertSame(fast_out_extra_slow_in, activity_close_enter_translate.easing)
    }

    @Test
    fun activityCloseExitFadesOutAfter35msFor83msAndSlidesTo96dpFor450ms() {
        assertEquals(35, activity_close_exit_alpha.delay)
        assertEquals(83, activity_close_exit_alpha.durationMillis)
        assertSame(LinearEasing, activity_close_exit_alpha.easing)
        assertEquals(0, activity_close_exit_fromXDelta)
        assertEquals(96, activity_close_exit_toXDelta)
        assertEquals(450, activity_close_exit_translate.durationMillis)
        assertSame(fast_out_extra_slow_in, activity_close_exit_translate.easing)
    }

    @Test
    fun theInterpolatorStartsAtZeroAndEndsAtOneThroughItsPathData() {
        assertEquals(0f, fast_out_extra_slow_in.transform(0f), 0.001f)
        assertEquals(1f, fast_out_extra_slow_in.transform(1f), 0.001f)
        // The curve's first knee, (0.166666, 0.4): fast out.
        assertEquals(0.4f, fast_out_extra_slow_in.transform(0.166666f), 0.02f)
    }
}
