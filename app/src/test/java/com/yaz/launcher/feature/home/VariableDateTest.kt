package com.yaz.launcher.feature.home

// The date pattern's choice of the panels' header, VariableDateViewController.maybeChangeFormat's rule
// (https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-22.2/packages/SystemUI/src/com/android/systemui/statusbar/policy/VariableDateViewController.kt#maybeChangeFormat):
// the longer pattern while its text fits the width, else the shorter; when neither fits, the shorter stays (it wraps, nothing hidden). Then the
// texts themselves through getFormatFromPattern, in the Gregorian calendar and in Umm al-Qura, on Robolectric's ICU.
import android.icu.util.GregorianCalendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.data.glance.GlanceDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Date
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class VariableDateTest {

    private val longer = "EEEEdMMMM"
    private val shorter = "EEEMMMd"

    // Each pattern's text is as wide as the width given here, so the choice depends on the width only.
    private fun choose(availableWidth: Int, longerWidth: Float, shorterWidth: Float): String =
        maybeChangeFormat(
            availableWidth,
            longer,
            shorter,
            getTextForPattern = { it },
            getDesiredWidthForText = { if (it == longer) longerWidth else shorterWidth }
        )

    @Test
    fun theLongerPatternWhileItFits() {
        assertEquals(longer, choose(availableWidth = 200, longerWidth = 150f, shorterWidth = 80f))
        // VariableDateViewController's "length <= availableWidth": a text exactly as wide as the room fits.
        assertEquals(longer, choose(availableWidth = 150, longerWidth = 150f, shorterWidth = 80f))
    }

    @Test
    fun theShorterPatternOnceTheLongerDoesNotFit() {
        assertEquals(shorter, choose(availableWidth = 149, longerWidth = 150f, shorterWidth = 80f))
    }

    @Test
    fun theShorterPatternStaysWhenNothingFits() {
        assertEquals(shorter, choose(availableWidth = 40, longerWidth = 150f, shorterWidth = 80f))
    }

    // 2026-11-01 14:32 UTC, the moment the header's pictures show (Glance.kt's INSPECTION_NOW).
    private val now = Date(1_793_543_527_000L)

    @Test
    fun theGregorianTextsOfBothPatterns() {
        val calendar = GregorianCalendar(ULocale.US).apply { timeZone = TimeZone.GMT_ZONE }
        val longerText = getTextForFormat(now, getFormatFromPattern(longer, calendar, Locale.US).apply { timeZone = TimeZone.GMT_ZONE })
        val shorterText = getTextForFormat(now, getFormatFromPattern(shorter, calendar, Locale.US).apply { timeZone = TimeZone.GMT_ZONE })
        assertEquals("Sunday, November 1", longerText)
        assertEquals("Sun, Nov 1", shorterText)
    }

    @Test
    fun theHijriTextsAreShorterInTheShorterPattern() {
        val calendar = GlanceDate.hijriCalendar(now.time, Locale.US)
        val longerText = getTextForFormat(now, getFormatFromPattern("dMMMMy", calendar, Locale.US))
        val shorterText = getTextForFormat(now, getFormatFromPattern("dMMM", calendar, Locale.US))
        assertTrue(longerText, longerText.contains("1448"))
        assertTrue("$shorterText is not shorter than $longerText", shorterText.length < longerText.length)
    }

    // CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE: a weekday written in lower case in French starts the line with a capital.
    @Test
    fun theLineStartsWithACapital() {
        val calendar = GregorianCalendar(ULocale.FRANCE).apply { timeZone = TimeZone.GMT_ZONE }
        val text = getTextForFormat(now, getFormatFromPattern(longer, calendar, Locale.FRANCE).apply { timeZone = TimeZone.GMT_ZONE })
        assertEquals("Dimanche 1 novembre", text)
    }
}
