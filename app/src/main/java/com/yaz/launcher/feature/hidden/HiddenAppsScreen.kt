package com.yaz.launcher.feature.hidden

// The Hidden and protected apps screen, opened from Settings: Trebuchet's TrustAppsActivity
// (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/TrustAppsActivity.java).
// The lock screen first (LineageUtils.showLockScreen, the platform's BiometricPrompt), then every app A to Z (LoadTrustComponentsTask), each row with
// its Hide and Protect switches (TrustAppsAdapter's ViewHolder.bind); the row itself only switches, it starts nothing. A protected app asks the lock
// screen before it starts (HomeScreen's startAppShortcutOrInfoActivity, ItemClickHandler's protected branch). The help dialog stays out (ui-rules 1),
// the model follows the hidden set and the stores (no reloadIfActive), the mark shows no progress, the switches animate themselves, LazyColumn keys
// its rows by app (no DiffUtil).
// not ported: onCreateOptionsMenu, onOptionsItemSelected, showOnBoarding (point 45)
// not ported: onUpdated (point 45)
// not ported: onLoadListProgress, onLoadCompleted (point 45)
// not ported: setupEdgeToEdge (in app/src/main/java/com/yaz/launcher/feature/common/ListParts.kt#ListFrame)
// not ported: onCreate (in app/src/main/java/com/yaz/launcher/feature/common/ListParts.kt#ListFrame)
// TrustAppsAdapter (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/TrustAppsAdapter.java#onBindViewHolder):
// not ported: update, Callback (point 45)
// not ported: onCreateViewHolder, getItemCount, updateList (point 45)
// not ported: onBindViewHolder (point 45)
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yaz.launcher.R
import com.yaz.launcher.data.apps.LauncherModel
import com.yaz.launcher.data.apps.LauncherState
import com.yaz.launcher.data.settings.SettingsStore
import com.yaz.launcher.feature.common.ListFrame
import com.yaz.launcher.feature.common.ListWidth
import com.yaz.launcher.feature.home.AppIcon
import com.yaz.launcher.feature.home.IconStyle
import com.yaz.launcher.feature.home.LocalIconStyle
import com.yaz.launcher.feature.home.listKey
import com.yaz.launcher.navigation.LocalReadableInset
import com.yaz.launcher.ui.component.GlassSwitch
import com.yaz.launcher.ui.component.ItemLeadingAvatarSize
import com.yaz.launcher.ui.component.ListCapsule
import com.yaz.launcher.ui.component.LoadingMark
import com.yaz.launcher.ui.component.WholeText
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.yaz.launcher.ui.component.navigationBarBottom
import com.yaz.launcher.ui.component.rememberHaptics
import org.koin.compose.koinInject

/**
 * LineageUtils (https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/LineageUtils.java#showLockScreen):
 * the platform's BiometricPrompt, BIOMETRIC_STRONG or DEVICE_CREDENTIAL; no secure lock screen: the toast trust_apps_no_lock_error and the success
 * runs ("Notify the user a secure keyguard is required for protected apps, but allow to set hidden apps"). Added: [onCancel], the model's
 * onAuthenticationError "Do nothing", which here leaves the page. Open, so a test gives its own through [LocalLineageUtils].
 */
open class LineageUtils {

    /** Shows authentication screen to confirm credentials (pin, pattern or password) for the current user of the device. */
    open fun showLockScreen(context: Context, title: String, onCancel: () -> Unit = {}, successRunnable: () -> Unit) {
        if (hasSecureKeyguard(context)) {
            val authenticationCallback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    successRunnable()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onCancel()
                }
            }

            val bp = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                .build()

            val handler = Handler(Looper.getMainLooper())
            bp.authenticate(CancellationSignal(), { runnable -> handler.post(runnable) }, authenticationCallback)
        } else {
            // Notify the user a secure keyguard is required for protected apps,
            // but allow to set hidden apps
            Toast.makeText(context, R.string.trust_apps_no_lock_error, Toast.LENGTH_LONG).show()
            successRunnable()
        }
    }

    open fun hasSecureKeyguard(context: Context): Boolean {
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        return keyguardManager != null && keyguardManager.isKeyguardSecure
    }
}

/** The lock screen the screen and the starts of protected apps ask. */
val LocalLineageUtils = staticCompositionLocalOf { LineageUtils() }

/** TrustAppsAdapter.Listener. */
interface Listener {
    fun onHiddenItemChanged(component: TrustComponent)

    fun onProtectedItemChanged(component: TrustComponent)
}

/**
 * TrustAppsActivity.onHiddenItemChanged and onProtectedItemChanged (its UpdateItemTask), the model's
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/src/com/android/launcher3/lineage/trust/TrustAppsActivity.java#onHiddenItemChanged:
 * the hidden flag goes to the model's set ([hide], [unhide]), the protected flag to SettingsStore, written off the main thread by the store; the
 * model follows (no reloadIfActive).
 */
internal class TrustAppsActivity(
    private val store: SettingsStore,
    private val hide: (String) -> Unit,
    private val unhide: (String) -> Unit
) : Listener {
    override fun onHiddenItemChanged(component: TrustComponent) {
        if (component.isHidden) hide(component.packageName) else unhide(component.packageName)
    }

    override fun onProtectedItemChanged(component: TrustComponent) {
        store.update {
            it.copy(protectedApps = if (component.isProtected) it.protectedApps + component.packageName else it.protectedApps - component.packageName)
        }
    }
}

@Composable
fun HiddenAppsScreen(onLeave: () -> Unit = {}) {
    val model: LauncherModel = koinInject()
    val store: SettingsStore = koinInject()
    val state by model.state.collectAsState()
    val settings by store.settings.collectAsState()
    val context = LocalContext.current
    val lineageUtils = LocalLineageUtils.current
    // The lock screen before the page shows (Settings' KEY_TRUST_APPS click: showLockScreen, then the page); kept over a turn of the phone.
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.hidden_title)
    LaunchedEffect(Unit) {
        if (!unlocked) lineageUtils.showLockScreen(context, title, onCancel = onLeave) { unlocked = true }
    }
    val listener = remember(model, store) { TrustAppsActivity(store, model::hide, model::unhide) }
    CompositionLocalProvider(LocalIconStyle provides IconStyle(settings.iconShape, settings.themedIcons)) {
        HiddenAppsContent(
            // Before the user is in, the page shows its mark and nothing of the apps.
            state = if (unlocked) state else LauncherState(),
            protectedApps = settings.protectedApps,
            hasSecureKeyguard = remember(context, lineageUtils) { lineageUtils.hasSecureKeyguard(context) },
            listener = listener
        )
    }
}

// The screen without the model, so the screenshot test draws it from fixed data: the route reads the state, the screen only draws it.
@Composable
fun HiddenAppsContent(
    state: LauncherState,
    protectedApps: Set<String>,
    hasSecureKeyguard: Boolean,
    listener: Listener
) {
    val list = rememberLazyListState()
    ListFrame(stringResource(R.string.hidden_title), list) { padding ->
        Box(Modifier.fillMaxSize()) {
            if (!state.loaded) {
                // The mark in the middle before the model has loaded, 72 dp (point 56).
                Box(Modifier.fillMaxSize().testTag("loading"), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
            } else {
                val components = remember(state, protectedApps) { LoadTrustComponentsTask.doInBackground(state, protectedApps) }
                val inset = LocalReadableInset.current
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = inset + 16.dp,
                        end = inset + 16.dp,
                        top = padding.calculateTopPadding() + 4.dp,
                        bottom = navigationBarBottom() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    items(components, key = { it.entry.listKey() }) { component ->
                        ViewHolder(component, hasSecureKeyguard, listener)
                    }
                }
            }
        }
    }
}

// TrustAppsAdapter.ViewHolder.bind: the icon, the label, the hidden switch, the protected switch shown only with a secure lock; a switch inverts its
// flag ([TrustComponent.invertVisibility], [TrustComponent.invertProtection]) and tells the listener. The line is every list's capsule, the kit's
// ListCapsule, the icon as its face; the capsule itself does nothing: the switches alone tap.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
// not ported: CallLine (in app/src/main/java/com/yaz/launcher/ui/component/ListCapsule.kt#ListCapsule)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewHolder(component: TrustComponent, hasSecureKeyguard: Boolean, listener: Listener) {
    val haptics = rememberHaptics()
    ListCapsule(
        modifier = Modifier.widthIn(max = ListWidth).fillMaxWidth(),
        onClick = null,
        face = { AppIcon(component.entry, ItemLeadingAvatarSize) }
    ) {
        // The switches, one group, go under the name at the end of the row when the name's longest word does not fit beside them; else they stay
        // beside it, the name keeping the free width.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/FlowLayout.kt#FlowRow
        // not ported: FlowRow (platform: androidx library function)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            // As high as its line, so the name centres in the row's whole height, to the pixel.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).fillMaxRowHeight()) {
                // A word wider than its line shrinks before it breaks: the kit's WholeText, BasicText's own parameters.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/BasicText.kt#BasicText
                // not ported: BasicText (in app/src/main/java/com/yaz/launcher/ui/component/GroupLabelSize.kt#WholeText)
                WholeText(component.label, MaterialTheme.typography.titleMedium, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasSecureKeyguard) {
                    TrustSwitch(stringResource(R.string.hidden_protect), component, component.isProtected, "protect:" + component.packageName) {
                        haptics.done()
                        listener.onProtectedItemChanged(component.invertProtection())
                    }
                }
                TrustSwitch(stringResource(R.string.menu_hide), component, component.isHidden, "hide:" + component.packageName) {
                    haptics.done()
                    listener.onHiddenItemChanged(component.invertVisibility())
                }
            }
        }
    }
}

@Composable
private fun TrustSwitch(name: String, component: TrustComponent, checked: Boolean, tag: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 12.dp)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        GlassSwitch(
            checked = checked,
            onCheckedChange = { onClick() },
            modifier = Modifier.testTag(tag).semantics { contentDescription = name + ", " + component.label }
        )
    }
}
