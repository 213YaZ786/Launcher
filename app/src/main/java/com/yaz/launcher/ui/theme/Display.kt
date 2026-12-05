package com.yaz.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.yaz.launcher.R

// Settings' text size, ported from Frontr's Display.kt (TEXT_SCALES, textScaleLabel):
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/theme/Display.kt#TEXT_SCALES
// The labels are string resources, as every word of Launcher is: read in composition as Launcher's themeLabel reads its own,
// https://github.com/213YaZ786/Launcher/blob/main/app/src/main/java/com/yaz/launcher/feature/settings/SettingsScreen.kt#themeLabel
// not ported: DisplayPrefs, LocalDisplayPrefs (Frontr's compact posts and square avatars: Launcher draws no posts)
// not ported: scaled (Typography.scaled is already in Theme.kt, taken from Store)
// not ported: themeLabel (only its way of reading a label from strings.xml is taken)

/**
 * Text size steps offered in Settings. Applied on top of Android's own font size. Without Frontr's 0.9 "Small": no text
 * under 14 sp (Suite U1). A stored value not in the list reads as 1 (AppSurface and Settings).
 */
val TEXT_SCALES = listOf(1f, 1.15f, 1.3f)

@Composable
fun textScaleLabel(scale: Float): String = when (scale) {
    1f -> stringResource(R.string.settings_text_default)
    1.15f -> stringResource(R.string.settings_text_large)
    1.3f -> stringResource(R.string.settings_text_largest)
    else -> stringResource(R.string.settings_panel_opacity_value, (scale * 100).toInt())
}
