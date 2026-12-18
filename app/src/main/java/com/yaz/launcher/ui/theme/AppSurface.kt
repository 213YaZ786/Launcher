package com.yaz.launcher.ui.theme

// Ported from Store (YAZ/Store at HEAD, ui/theme/AppSurface.kt), itself from Files and Calculator (https://github.com/213YaZ786/Calculator, ui/theme/AppSurface.kt), package changed.
// Left out of Store's: the page's ground (glassGround). The home is the wallpaper itself, so nothing is painted under the content.
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.data.settings.ThemeMode
import com.yaz.launcher.feature.home.LocalShowLabels
import com.yaz.launcher.ui.component.LocalLeftHanded
import com.yaz.launcher.ui.glass.LocalGlass
import com.yaz.launcher.ui.glass.rememberGlassLook
import org.koin.compose.koinInject

/**
 * The frame every window of the app draws in: the user's theme and glass over
 * Material You, with the wallpaper showing through.
 */
// Store's AppSurface.
@Composable
fun ComponentActivity.AppSurface(content: @Composable () -> Unit) {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Status and navigation bar icons follow the app's theme, not only the
    // system's, so a forced light theme keeps dark icons.
    DisposableEffect(dark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        )
        onDispose { }
    }

    // A stored step outside TEXT_SCALES (Display.kt; Frontr's 0.9 of before) reads as 1.
    AppTheme(darkTheme = dark, pureBlack = settings.pureBlack, textScale = settings.textScale.takeIf { it in TEXT_SCALES } ?: 1f) {
        // The quiet glass on every surface (Store's AppSurface; base kit, ui/glass/Glass.kt: Haze's materials,
        // https://github.com/chrisbanes/haze/blob/main/haze-materials/src/commonMain/kotlin/dev/chrisbanes/haze/blur/materials/HazeMaterials.kt;
        // the user, 2026-11-01).
        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
        // Text and icons take the theme's colour in every window: without it
        // Compose draws them black, unreadable on a dark ground.
        // LocalLeftHanded provided from the store, as Dialer's DialerSurface provides it, in every window of the app (MainActivity's and
        // SettingsActivity's both draw in this frame); LocalShowLabels the same way, from the model's pref_drawer_show_labels.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/theme/DialerSurface.kt#DialerSurface
        CompositionLocalProvider(
            LocalGlass provides look,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalLeftHanded provides settings.leftHanded,
            LocalShowLabels provides settings.drawerShowLabels
        ) {
            Box(Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}
