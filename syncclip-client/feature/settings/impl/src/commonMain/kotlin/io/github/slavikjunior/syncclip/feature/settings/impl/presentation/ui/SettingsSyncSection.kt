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
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_pause_hint
import syncclip.feature.settings.impl.generated.resources.settings_pause_hours
import syncclip.feature.settings.impl.generated.resources.settings_pause_minutes
import syncclip.feature.settings.impl.generated.resources.settings_pause_title
import syncclip.feature.settings.impl.generated.resources.settings_paused
import syncclip.feature.settings.impl.generated.resources.settings_resume

private const val MINUTES_IN_HOUR = 60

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
                            // Подпись выводится из значения, а не из
                            // захардкоженной пары 15/60: новый вариант паузы
                            // в ClipboardSettings не должен врать на кнопке.
                            Text(
                                text = if (minutes < MINUTES_IN_HOUR) {
                                    pluralStringResource(
                                        Res.plurals.settings_pause_minutes,
                                        minutes,
                                        minutes,
                                    )
                                } else {
                                    val hours = minutes / MINUTES_IN_HOUR
                                    pluralStringResource(
                                        Res.plurals.settings_pause_hours,
                                        hours,
                                        hours,
                                    )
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
