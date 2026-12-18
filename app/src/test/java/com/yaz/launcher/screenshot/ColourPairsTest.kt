package com.yaz.launcher.screenshot

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion
import com.materialkolor.dynamiccolor.DynamicScheme.Platform
import com.materialkolor.hct.Hct
import com.yaz.launcher.feature.home.calculateMinimumAlpha
import com.yaz.launcher.feature.home.compositeColors
import com.yaz.launcher.feature.home.compositeGrounds
import com.yaz.launcher.feature.home.readableOverPanel
import com.yaz.launcher.feature.home.panelScrimStrength
import com.yaz.launcher.ui.component.LABEL_CONTRAST
import com.yaz.launcher.ui.component.SIGN_CONTRAST
import com.yaz.launcher.ui.component.calculateContrast
import com.yaz.launcher.ui.component.readableOver
import com.yaz.launcher.ui.component.washedGround
import com.yaz.launcher.ui.glass.glassLookOf
import com.yaz.launcher.ui.theme.zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every content colour Launcher draws on the panels' scrim or on a translucent wash, against the composite really under it (requests.md point 47),
 * under the app's baseline palette and the phone's SPEC_2026 schemes (PhoneSchemes): a label reaches 4.5:1, a sign 3:1. The panels' scrim is
 * measured on three wallpapers (light = white, dark = black, busy = yellow, blue and near black), at the strength panelScrimStrength gives
 * from the chosen 54 %; each zone site with glass on (the quiet look of AppSurface) and off. Each site's colour is worked out by the kit's own
 * functions (readableOver, washedGround) from the inputs the site passes them; "before" is the site's colour as it stood in HEAD.
 * Measured by androidx's ColorUtils.calculateContrast (ported in ZoneSurface.kt), as WCAG's contrast ratio.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ColourPairsTest.kt#ColourPairsTest
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#calculateContrast
 * not ported: dialpadSignMonochromeNightBefore, dialpadSignLightSeedNightBefore, oldAccentTint, reportedShort, sosBest (point 47: Dialer's own sites; Launcher has none of them)
 */
class ColourPairsTest {

    /** One pairing: where, the bar, the composite under it, the colour drawn now, the one drawn before, and the composite under it before. */
    private class Pairing(val site: String, val ratio: Double, val under: Color, val after: Color, val before: Color, val underBefore: Color = under)

    private class Wallpaper(val name: String, val colors: List<Color>)

    private val wallpapers = listOf(
        Wallpaper("light", listOf(Color.White)),
        Wallpaper("dark", listOf(Color.Black)),
        Wallpaper("busy", listOf(Color(0xFFFFEB3B), Color(0xFF1B6EF3), Color(0xFF212121)))
    )

    /** The chosen "Background dim": 54 %, the default. */
    private val chosen = 0.54f

    private fun scrimOver(scrim: Color, strength: Float, wallpaper: Color): Color {
        val alpha = Math.round(strength * 255f)
        return Color(compositeColors((scrim.toArgb() and 0x00ffffff) or (alpha shl 24), wallpaper.toArgb()))
    }

    private fun ratio(color: Color, under: Color) = calculateContrast(color, under)

    private fun pairs(s: ColorScheme): List<Pairing> {
        val list = mutableListOf<Pairing>()

        // The panels' scrim (HomeScreen): the scrim's strength, then each text and icon straight on it.
        for (wall in wallpapers) {
            val strength = panelScrimStrength(s.surfaceDim, s.onSurface, wall.colors, chosen)
            // PanelHeader's own colours go through readableOverPanel over the grounds the scrim makes on the wallpaper's colours (LocalPanelGrounds).
            val grounds = compositeGrounds(s.surfaceDim, strength, wall.colors)
            wall.colors.forEachIndexed { i, colour ->
                val where = "${wall.name} ${i + 1}"
                val under = scrimOver(s.surfaceDim, strength, colour)
                val before = scrimOver(s.surfaceDim, chosen, colour)
                list += Pairing("Panel label, $where", LABEL_CONTRAST, under, s.onSurface, s.onSurface, before)
                list += Pairing("Panel sign, $where", SIGN_CONTRAST, under, s.onSurface, s.onSurface, before)
                // PanelHeader's date: the special day in tertiary, a text.
                list += Pairing("Header special day, $where", LABEL_CONTRAST, under, readableOverPanel(grounds, s.tertiary, s.onSurface, LABEL_CONTRAST), s.tertiary, before)
                // PanelHeader's BatteryPill: the fill (and the bolt) a sign on the scrim, in each state.
                listOf(
                    "charging" to s.primary, "saver" to s.tertiary, "low" to s.error, "normal" to s.onSurface
                ).forEach { (state, wanted) ->
                    list += Pairing("Battery $state fill, $where", SIGN_CONTRAST, under, readableOverPanel(grounds, wanted, s.onSurface, SIGN_CONTRAST), wanted, before)
                }
            }
            // The battery's number on its fill, an opaque pair: the role's on-colour on its fill, else the surface on onSurface.
            listOf(
                "charging" to (s.primary to s.onPrimary), "saver" to (s.tertiary to s.onTertiary),
                "low" to (s.error to s.onError), "normal" to (s.onSurface to s.surface)
            ).forEach { (state, pair) ->
                val fill = readableOverPanel(grounds, pair.first, s.onSurface, SIGN_CONTRAST)
                val onFill = if (fill == pair.first) pair.second else s.surface
                list += Pairing("Battery $state number on fill, ${wall.name}", LABEL_CONTRAST, fill.copy(alpha = 1f), onFill, pair.second, pair.first)
            }
        }

        // The sites on a zone, glass on (AppSurface's quiet look) and off.
        listOf(true, false).forEach { glass ->
            val look = glassLookOf(s, quiet = true)
            val under = if (glass) washedGround(look.ground, look.zoneTint) else s.zone
            val on = if (glass) "glass on" else "glass off"
            // AppsPanel's profile tile, not themed: the glyph in primary on the zone.
            list += Pairing("Profile tile glyph ($on)", SIGN_CONTRAST, under, readableOver(under, s.primary, s.onSurface, SIGN_CONTRAST), s.primary)
            // PanelHeader's missed calls capsule: its icon in error on the zone.
            list += Pairing("Missed calls icon ($on)", SIGN_CONTRAST, under, readableOver(under, s.error, s.onSurface, SIGN_CONTRAST), s.error)
            // ActivitiesScreen's pinned mark: primary on the row's zone.
            list += Pairing("Pinned mark ($on)", SIGN_CONTRAST, under, readableOver(under, s.primary, s.onSurface, SIGN_CONTRAST), s.primary)
        }
        // AppsPanel's profile tile, themed: the opaque Material pair stays.
        list += Pairing("Profile tile glyph (themed)", SIGN_CONTRAST, s.primaryContainer, s.onPrimaryContainer, s.onPrimaryContainer)
        // SettingsScreen's chosen icon shape without glass: the ring in primary on the accent zone, primaryContainer.
        list += Pairing("Icon shape ring", SIGN_CONTRAST, s.primaryContainer, readableOver(s.primaryContainer, s.primary, s.onPrimaryContainer, SIGN_CONTRAST), s.primary)
        return list
    }

    /**
     * The table of every pairing, before and after, per scheme, printed to the test's output; the bar held after the point by every one.
     * A pairing no candidate of the rule can bring to its bar is listed by name in [unreachable], printed as SHORT for the report.
     */
    @Test
    fun everyPairingReachesItsRatio() {
        val failures = mutableListOf<String>()
        val short = mutableListOf<String>()
        val table = StringBuilder("scheme | site | bar | before | after\n")
        for (named in allSchemes()) {
            for (p in pairs(named.scheme)) {
                val before = ratio(p.before, p.underBefore)
                val after = ratio(p.after, p.under)
                table.append("${named.name} | ${p.site} | ${p.ratio} | ${"%.2f".format(before)} | ${"%.2f".format(after)}\n")
                if (after < p.ratio) failures += "${named.name}: ${p.site} ${"%.2f".format(after)} < ${p.ratio}"
            }
        }
        println(table)
        println("SHORT:\n" + short.joinToString("\n"))
        assertTrue("Pairings under their ratio:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** The fault seen: the panel label at the chosen strength falls under 4.5:1 on some scheme and wallpaper, and holds after the point. */
    @Test
    fun panelLabelFaultSeen() {
        var seen = 0
        for (named in allSchemes()) {
            for (p in pairs(named.scheme).filter { it.site.startsWith("Panel label") }) {
                if (ratio(p.before, p.underBefore) < LABEL_CONTRAST) seen++
                assertTrue("${named.name} ${p.site}", ratio(p.after, p.under) >= LABEL_CONTRAST)
            }
        }
        println("Panel label under 4.5:1 at the chosen strength: $seen of the scheme and wallpaper pairs")
        assertTrue("the fault is seen", seen > 0)
    }

    /** The pure function: white, black and a saturated mid colour, day and night: the alpha reaches the bar, never under dim, equal to dim when dim reaches it. */
    @Test
    fun scrimStrengthReachesTheBarNeverUnderDim() {
        val mid = Color(0xFF3DDC84)
        for (named in allSchemes()) {
            val s = named.scheme
            for (wall in listOf(Color.White, Color.Black, mid)) {
                for (dim in listOf(0f, 0.2f, chosen, 0.8f, 1f)) {
                    val strength = panelScrimStrength(s.surfaceDim, s.onSurface, listOf(wall), dim)
                    assertTrue("${named.name} $wall $dim: $strength under dim", strength >= dim)
                    val reachedAtDim = ratio(s.onSurface, scrimOver(s.surfaceDim, dim, wall)) >= LABEL_CONTRAST
                    if (reachedAtDim) assertEquals("${named.name} $wall $dim", dim, strength, 0f)
                    val opaqueReaches = ratio(s.onSurface, scrimOver(s.surfaceDim, 1f, wall)) >= LABEL_CONTRAST
                    if (opaqueReaches) {
                        assertTrue(
                            "${named.name} $wall $dim: ${ratio(s.onSurface, scrimOver(s.surfaceDim, strength, wall))}",
                            ratio(s.onSurface, scrimOver(s.surfaceDim, strength, wall)) >= LABEL_CONTRAST
                        )
                    }
                }
                // No wallpaper colour known: dim as it is.
                assertEquals(chosen, panelScrimStrength(s.surfaceDim, s.onSurface, emptyList(), chosen), 0f)
            }
        }
    }

    /** ColorUtils.calculateMinimumAlpha: -1 when even the opaque scrim falls short, else the alpha, one step (precision 1) from the least that reaches the bar. */
    @Test
    fun minimumAlphaSearch() {
        // A grey scrim under a grey text: no alpha reaches 4.5:1 over the same grey.
        val grey = Color(0xFF777777)
        assertEquals(-1, calculateMinimumAlpha(grey, grey, grey, LABEL_CONTRAST))
        // White text, black scrim, white wallpaper: the least alpha is found and is the bar's edge.
        val alpha = calculateMinimumAlpha(Color.Black, Color.White, Color.White, LABEL_CONTRAST)
        assertTrue(alpha in 1..255)
        assertTrue(ratio(Color.White, Color(compositeColors((Color.Black.toArgb() and 0x00ffffff) or (alpha shl 24), Color.White.toArgb()))) >= LABEL_CONTRAST)
        val below = alpha - 2
        assertTrue(ratio(Color.White, Color(compositeColors((Color.Black.toArgb() and 0x00ffffff) or (below shl 24), Color.White.toArgb()))) < LABEL_CONTRAST)
    }

    /**
     * On the app's baseline palette the washes are the same: every site keeps the colour it drew before, but where it was under its bar.
     */
    @Test
    fun baselineKeepsEveryColour() {
        val moved = mutableListOf<String>()
        for (s in listOf(com.yaz.launcher.ui.theme.AppLightColors, com.yaz.launcher.ui.theme.AppDarkColors)) {
            for (p in pairs(s)) {
                // The number follows its fill: it moves with the fill's own pairing, measured there.
                // The header's colours are chosen on the weakest of the wallpaper's colours and over the stronger scrim, so one colour's own
                // before says nothing of the move: their bar is held in everyPairingReachesItsRatio.
                if (p.before == p.after || p.site.startsWith("Header") || p.site.startsWith("Battery")) continue
                val before = ratio(p.before, p.underBefore)
                // readableOver keeps a colour only while it reaches LABEL_CONTRAST (its default keep), a sign included.
                assertTrue("${p.site} moved on the baseline while it held %.2f".format(before), before < LABEL_CONTRAST)
                moved += "${p.site} %.2f -> %.2f".format(before, ratio(p.after, p.under))
            }
        }
        println("Baseline colours changed (under their bar before):\n" + moved.joinToString("\n"))
    }

    /** MaterialKolor's SPEC_2026 primaryContainer is the spec's (ColorSpec2026#primaryContainer, PhoneSchemes.kt). */
    @Test
    fun schemesAreTheSpecs() {
        for (seed in Seed.entries) for (style in ThemeStyle.entries) for (night in listOf(false, true)) {
            val scheme = PhoneColorScheme(seed.argb, night, style).mMaterialScheme
            val tone = Hct.fromInt(scheme.primaryContainer).tone
            // The spec each style really runs, by Material's own rule (maybeFallbackSpecVersion, PhoneSchemes.kt).
            assertEquals("$style", maybeFallbackSpecVersion(SpecVersion.SPEC_2026, style.variant, Platform.PHONE), scheme.specVersion)
            if (style == ThemeStyle.CMF) assertEquals("$seed $style night=$night", primaryContainer(scheme), tone, 1.0)
        }
        // A setting naming a style the phone does not allow system-wide falls back to tonal spot.
        assertEquals(ThemeStyle.MONOCHROMATIC, fetchThemeStyleFromSetting("MONOCHROMATIC"))
        assertEquals(ThemeStyle.TONAL_SPOT, fetchThemeStyleFromSetting("CONTENT"))
        // Monochrome by night (SPEC_2021): a light container under a black content.
        val mono = PhoneColorScheme(Seed.MID.argb, true, ThemeStyle.MONOCHROMATIC).colorScheme
        assertTrue(mono.primaryContainer.luminance() > mono.onPrimaryContainer.luminance())
        // By night the light seed's container is light and its content dark.
        val night = PhoneColorScheme(Seed.LIGHT.argb, true, ThemeStyle.CMF).colorScheme
        assertTrue(night.primaryContainer.luminance() > night.onPrimaryContainer.luminance())
    }
}
