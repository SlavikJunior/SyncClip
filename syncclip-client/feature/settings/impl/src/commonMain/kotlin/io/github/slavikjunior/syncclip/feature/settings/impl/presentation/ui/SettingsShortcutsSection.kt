package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_copy
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_delete
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_escape
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_keys
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_pin
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_search
import syncclip.feature.settings.impl.generated.resources.settings_shortcut_window
import syncclip.feature.settings.impl.generated.resources.settings_shortcuts
import syncclip.feature.settings.impl.generated.resources.settings_shortcuts_hint

/** US-026: таблица горячих клавиш Desktop в настройках. */
@Composable
internal fun SettingsShortcutsSection(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(SyncClipSpacing.md)) {
            Text(
                text = stringResource(Res.string.settings_shortcuts_hint),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            ShortcutRow("Ctrl/Cmd+Shift+V", Res.string.settings_shortcut_window)
            ShortcutRow("Ctrl/Cmd+F", Res.string.settings_shortcut_search)
            ShortcutRow("Ctrl/Cmd+1…9", Res.string.settings_shortcut_copy)
            ShortcutRow("Ctrl/Cmd+P", Res.string.settings_shortcut_pin)
            ShortcutRow("Delete", Res.string.settings_shortcut_delete)
            ShortcutRow("Esc", Res.string.settings_shortcut_escape)
            HorizontalDivider(color = scheme.outlineVariant)
            Text(
                text = stringResource(Res.string.settings_shortcut_keys),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SyncClipSpacing.xs),
            )
        }
    }
}

@Composable
private fun ShortcutRow(keys: String, action: org.jetbrains.compose.resources.StringResource) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
    ) {
        Text(
            text = keys,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(action),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(widthDp = 420)
@Composable
private fun SettingsShortcutsSectionPreview() {
    SyncClipTheme {
        SettingsShortcutsSection()
    }
}
