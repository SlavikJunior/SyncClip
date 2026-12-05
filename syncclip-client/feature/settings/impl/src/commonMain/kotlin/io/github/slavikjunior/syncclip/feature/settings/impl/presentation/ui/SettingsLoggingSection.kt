package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.component.SettingsRow
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceIntent
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_log_export
import syncclip.feature.settings.impl.generated.resources.settings_log_export_action
import syncclip.feature.settings.impl.generated.resources.settings_log_export_hint
import syncclip.feature.settings.impl.generated.resources.settings_log_level
import syncclip.feature.settings.impl.generated.resources.settings_log_level_debug
import syncclip.feature.settings.impl.generated.resources.settings_log_level_error
import syncclip.feature.settings.impl.generated.resources.settings_log_level_hint
import syncclip.feature.settings.impl.generated.resources.settings_log_level_info
import syncclip.feature.settings.impl.generated.resources.settings_log_level_off
import syncclip.feature.settings.impl.generated.resources.settings_log_level_verbose
import syncclip.feature.settings.impl.generated.resources.settings_log_level_warn
import syncclip.feature.settings.impl.generated.resources.settings_log_share
import syncclip.feature.settings.impl.generated.resources.settings_log_share_hint

/**
 * Диагностика: уровень журнала и экспорт файла.
 *
 * Уровень применяется к `AppLog` сразу, без перезапуска: пользователь,
 * воспроизводящий баг, должен увидеть подробный журнал уже следующего действия.
 */
@Composable
internal fun SettingsLoggingSection(
    logLevel: LogLevel,
    logSharingEnabled: Boolean,
    documentsSupported: Boolean,
    isExporting: Boolean,
    onIntent: (DeviceIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            SettingsRow(
                title = stringResource(Res.string.settings_log_level),
                subtitle = stringResource(Res.string.settings_log_level_hint),
                icon = SyncClipIconKind.HISTORY,
                trailing = {
                    Box {
                        TextButton(onClick = { expanded = true }) {
                            Text(text = LogLevelLabel(logLevel))
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            LogLevel.entries.forEach { level ->
                                DropdownMenuItem(
                                    text = { Text(text = LogLevelLabel(level)) },
                                    onClick = {
                                        expanded = false
                                        onIntent(DeviceIntent.SetLogLevel(level))
                                    },
                                )
                            }
                        }
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow(
                title = stringResource(Res.string.settings_log_share),
                subtitle = stringResource(Res.string.settings_log_share_hint),
                icon = SyncClipIconKind.SYNC,
                trailing = {
                    Switch(
                        checked = logSharingEnabled,
                        onCheckedChange = { onIntent(DeviceIntent.ToggleLogSharing) },
                    )
                },
            )
            if (documentsSupported) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    title = stringResource(Res.string.settings_log_export),
                    subtitle = stringResource(Res.string.settings_log_export_hint),
                    icon = SyncClipIconKind.COPY,
                    trailing = {
                        if (isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        } else {
                            TextButton(onClick = { onIntent(DeviceIntent.ExportLogs) }) {
                                Text(text = stringResource(Res.string.settings_log_export_action))
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun LogLevelLabel(level: LogLevel): String = stringResource(
    when (level) {
        LogLevel.VERBOSE -> Res.string.settings_log_level_verbose
        LogLevel.DEBUG -> Res.string.settings_log_level_debug
        LogLevel.INFO -> Res.string.settings_log_level_info
        LogLevel.WARN -> Res.string.settings_log_level_warn
        LogLevel.ERROR -> Res.string.settings_log_level_error
        LogLevel.OFF -> Res.string.settings_log_level_off
    },
)

@Preview(widthDp = 420)
@Composable
private fun SettingsLoggingSectionPreview() {
    SyncClipTheme {
        SettingsLoggingSection(
            logLevel = LogLevel.DEBUG,
            logSharingEnabled = false,
            documentsSupported = true,
            isExporting = false,
            onIntent = {},
        )
    }
}
