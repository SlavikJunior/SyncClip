package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettings
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceIntent
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_pause_15
import syncclip.feature.settings.impl.generated.resources.settings_pause_60
import syncclip.feature.settings.impl.generated.resources.settings_pause_hint
import syncclip.feature.settings.impl.generated.resources.settings_pause_title
import syncclip.feature.settings.impl.generated.resources.settings_paused
import syncclip.feature.settings.impl.generated.resources.settings_resume

/** FR-11.1: пауза синхронизации на 15 минут или час. */
@Composable
internal fun SettingsSyncSection(
    isPaused: Boolean,
    onIntent: (DeviceIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(SyncClipSpacing.md),
            verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
        ) {
            Text(
                text = if (isPaused) {
                    stringResource(Res.string.settings_paused)
                } else {
                    stringResource(Res.string.settings_pause_title)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.settings_pause_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm)) {
                if (isPaused) {
                    OutlinedButton(onClick = { onIntent(DeviceIntent.ResumeSync) }) {
                        Text(text = stringResource(Res.string.settings_resume))
                    }
                } else {
                    ClipboardSettings.PAUSE_DURATION_MINUTES.forEach { minutes ->
                        OutlinedButton(
                            onClick = { onIntent(DeviceIntent.PauseSync(minutes)) },
                        ) {
                            Text(
                                text = if (minutes == 15) {
                                    stringResource(Res.string.settings_pause_15)
                                } else {
                                    stringResource(Res.string.settings_pause_60)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 420)
@Composable
private fun SettingsSyncSectionPreview() {
    SyncClipTheme {
        SettingsSyncSection(isPaused = false, onIntent = {})
    }
}
