package com.ryhandd.searchscreenshot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.BuildConfig
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.data.Folder
import com.ryhandd.searchscreenshot.data.MediaScreens.Access
import com.ryhandd.searchscreenshot.security.AppLock

/** First start: what the app does, and the one permission it needs. */
@Composable
fun WelcomeScreen(denied: Boolean, canAsk: Boolean, onAllow: () -> Unit, onPhoneSettings: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp)
            .testTag("welcome"),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(36.dp))
            Example()
            Spacer(Modifier.height(36.dp))
            MarkedText(
                stringResource(R.string.welcome_title),
                stringResource(R.string.welcome_title_marked),
                MaterialTheme.typography.headlineLarge,
            )
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.welcome_offline), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
            Spacer(Modifier.height(20.dp))
        }
        if (denied) {
            Text(
                stringResource(if (canAsk) R.string.welcome_denied else R.string.welcome_blocked),
                Modifier.padding(bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.ink,
            )
        }
        val inSettings = denied && !canAsk
        InkButton(
            stringResource(if (inSettings) R.string.phone_settings else R.string.welcome_button),
            Modifier.fillMaxWidth().testTag("allow"),
            onClick = if (inSettings) onPhoneSettings else onAllow,
        )
        Spacer(Modifier.height(20.dp))
    }
}

/** A made-up result, to show what a search looks like. */
@Composable
private fun Example() {
    val colors = palette
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.line, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val style = MaterialTheme.typography.bodyMedium
        ExampleRow(stringResource(R.string.example_label_1)) {
            Text(stringResource(R.string.example_value_1), style = style, color = colors.ink)
        }
        ExampleRow(stringResource(R.string.example_label_2)) {
            MarkedText(stringResource(R.string.example_value_2), stringResource(R.string.example_marked), style)
        }
        ExampleRow(stringResource(R.string.example_label_3)) {
            Text(stringResource(R.string.example_value_3), style = style, color = colors.ink)
        }
    }
}

@Composable
private fun ExampleRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        value()
    }
}

/** Shown instead of everything else while the app is locked. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    // Ask by itself, but only once per visit: a cancelled prompt must not come straight back.
    var ask by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) {
        ask = true
        onStopOrDispose { }
    }
    LifecycleResumeEffect(Unit) {
        if (ask) {
            ask = false
            onUnlock()
        }
        onPauseOrDispose { }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp)
            .testTag("locked"),
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Lock, null, Modifier.size(44.dp), tint = palette.ink)
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.locked_title), style = MaterialTheme.typography.headlineMedium, color = palette.ink)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.locked_body), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
        Spacer(Modifier.height(24.dp))
        InkButton(stringResource(R.string.unlock), Modifier.testTag("unlock"), onClick = onUnlock)
    }
}

class SettingsActions(
    val back: () -> Unit,
    val lock: (Boolean) -> Unit,
    val phoneSecurity: () -> Unit,
    val access: () -> Unit,
    val cleanup: () -> Unit,
    val source: () -> Unit,
)

@Composable
fun SettingsScreen(vm: MainViewModel, actions: SettingsActions) {
    val theme by vm.looks.theme.collectAsStateWithLifecycle()
    val lockOn by vm.lock.enabled.collectAsStateWithLifecycle()
    val lockDelay by vm.lock.delay.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    // Checked again on every return, because the screen lock is set up in the phone's own settings.
    var canLock by remember { mutableStateOf(vm.lock.available) }
    LifecycleResumeEffect(Unit) {
        canLock = vm.lock.available
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize().background(palette.paper).safeDrawingPadding().testTag("settings_screen")) {
        TopBar(stringResource(R.string.settings), actions.back)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // All choices side by side, because the whole screen shows at once what each of them does.
            Choices(stringResource(R.string.settings_theme)) {
                Segments(Theme.entries, theme, { stringResource(it.label) }, { "theme_${it.name}" }, vm.looks::use)
            }
            Line()
            Toggle(
                stringResource(R.string.settings_lock),
                stringResource(if (canLock) R.string.settings_lock_body else R.string.settings_lock_missing),
                "lock_switch",
                lockOn,
                actions.lock,
                instead = if (canLock) null else actions.phoneSecurity,
            )
            if (lockOn) {
                Choices(stringResource(R.string.settings_lock_delay), Modifier.padding(bottom = 4.dp)) {
                    Segments(AppLock.DELAYS, lockDelay, { delayText(it) }, { "lock_delay_$it" }, vm.lock::setDelay)
                }
            }
            Line()
            Entry(
                stringResource(R.string.settings_access),
                stringResource(
                    when {
                        access != Access.FULL -> R.string.settings_access_partial
                        folders.isEmpty() -> R.string.settings_access_full
                        else -> R.string.settings_access_folders
                    },
                ),
                "access",
                actions.access,
            )
            for (folder in Folder.entries) {
                Line()
                Toggle(
                    stringResource(folder.label),
                    stringResource(if (folder == Folder.WHATSAPP) R.string.folder_whatsapp_body else R.string.folder_download_body),
                    "folder_${folder.name}",
                    folder in folders,
                    { vm.read(folder, it) },
                )
            }
            Line()
            Entry(
                stringResource(if (folders.isEmpty()) R.string.settings_index else R.string.settings_index_mixed),
                stringResource(R.string.settings_index_body, number(scan.done), number(scan.total)),
                "index",
                null,
            )
            Line()
            Entry(stringResource(R.string.cleanup), stringResource(R.string.settings_cleanup_body), "open_cleanup", actions.cleanup)
            Line()
            Entry(stringResource(R.string.settings_offline), stringResource(R.string.settings_offline_body), "offline", null)
            Line()
            Entry(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                stringResource(R.string.settings_source),
                "source",
                actions.source,
            )
        }
    }
}

@Composable
private fun delayText(seconds: Int) =
    if (seconds == 0) stringResource(R.string.lock_delay_none) else stringResource(R.string.lock_delay_minutes, seconds / 60)

@Composable
private fun Line() = HorizontalDivider(color = palette.line)

@Composable
private fun Choices(title: String, modifier: Modifier = Modifier, choices: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = palette.ink)
        Spacer(Modifier.height(10.dp))
        choices()
    }
}

/** Something to switch on and off. When that is not possible, a tap does something else [instead]. */
@Composable
private fun Toggle(title: String, body: String, tag: String, on: Boolean, onChange: (Boolean) -> Unit, instead: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .then(
                if (instead == null) Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)
                else Modifier.clickable(role = Role.Button, onClick = instead),
            )
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texts(title, body, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = on,
            onCheckedChange = null,
            enabled = instead == null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onMarker,
                checkedTrackColor = palette.marker,
                checkedBorderColor = palette.onMarker,
                uncheckedThumbColor = palette.muted,
                uncheckedTrackColor = palette.surface,
                uncheckedBorderColor = palette.muted,
            ),
        )
    }
}

@Composable
private fun Entry(title: String, body: String, tag: String, onClick: (() -> Unit)?) {
    val base = Modifier.fillMaxWidth().testTag(tag)
    Texts(
        title,
        body,
        (if (onClick == null) base else base.clickable(role = Role.Button, onClick = onClick))
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

@Composable
private fun Texts(title: String, body: String, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = palette.ink)
        Spacer(Modifier.height(3.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = palette.muted)
    }
}
