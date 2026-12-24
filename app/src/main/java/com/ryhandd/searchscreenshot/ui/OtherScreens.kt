package com.ryhandd.searchscreenshot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.BuildConfig
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.data.MediaScreens.Access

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
            if (inSettings) onPhoneSettings else onAllow,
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
        InkButton(stringResource(R.string.unlock), Modifier.testTag("unlock"), onUnlock)
    }
}

class SettingsActions(
    val back: () -> Unit,
    val lock: (Boolean) -> Unit,
    val phoneSecurity: () -> Unit,
    val access: () -> Unit,
    val source: () -> Unit,
)

@Composable
fun SettingsScreen(vm: MainViewModel, actions: SettingsActions) {
    val theme by vm.looks.theme.collectAsStateWithLifecycle()
    val lockOn by vm.lock.enabled.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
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
            ThemeChoice(theme, vm.looks::use)
            HorizontalDivider(color = palette.line)
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag("lock_switch")
                    .then(
                        if (canLock) Modifier.toggleable(lockOn, role = Role.Switch, onValueChange = actions.lock)
                        else Modifier.clickable(role = Role.Button, onClick = actions.phoneSecurity),
                    )
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Texts(
                    stringResource(R.string.settings_lock),
                    stringResource(if (canLock) R.string.settings_lock_body else R.string.settings_lock_missing),
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(16.dp))
                Switch(
                    checked = lockOn,
                    onCheckedChange = null,
                    enabled = canLock,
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
            HorizontalDivider(color = palette.line)
            Entry(
                stringResource(R.string.settings_access),
                stringResource(if (access == Access.FULL) R.string.settings_access_full else R.string.settings_access_partial),
                "access",
                actions.access,
            )
            HorizontalDivider(color = palette.line)
            Entry(
                stringResource(R.string.settings_index),
                stringResource(R.string.settings_index_body, number(scan.done), number(scan.total)),
                "index",
                null,
            )
            HorizontalDivider(color = palette.line)
            Entry(stringResource(R.string.settings_offline), stringResource(R.string.settings_offline_body), "offline", null)
            HorizontalDivider(color = palette.line)
            Entry(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                stringResource(R.string.settings_source),
                "source",
                actions.source,
            )
        }
    }
}

/** All choices side by side, because the whole screen shows at once what each of them does. */
@Composable
private fun ThemeChoice(selected: Theme, onSelect: (Theme) -> Unit) {
    val colors = palette
    val frame = RoundedCornerShape(14.dp)
    val field = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall, color = colors.ink)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(frame)
                .background(colors.surface)
                .border(1.dp, colors.line, frame)
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (theme in Theme.entries) {
                val active = theme == selected
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(field)
                        .then(if (active) Modifier.background(colors.marker).border(1.6.dp, colors.onMarker, field) else Modifier)
                        .testTag("theme_${theme.name}")
                        .selectable(active, role = Role.RadioButton) { onSelect(theme) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(theme.label),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (active) colors.onMarker else colors.muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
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
