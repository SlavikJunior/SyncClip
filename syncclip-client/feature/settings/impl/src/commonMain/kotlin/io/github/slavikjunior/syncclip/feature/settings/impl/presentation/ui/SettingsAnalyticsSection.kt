package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.component.SettingsRow
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_duplicates
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_hint
import syncclip.feature.settings.impl.generated.resources.settings_statistics
import syncclip.feature.settings.impl.generated.resources.settings_statistics_hint

/** US-029/US-030: вход в статистику и поиск дубликатов. */
@Composable
internal fun SettingsAnalyticsSection(
    onOpenStatistics: () -> Unit,
    onOpenDuplicates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            SettingsRow(
                title = stringResource(Res.string.settings_statistics),
                subtitle = stringResource(Res.string.settings_statistics_hint),
                icon = SyncClipIconKind.HISTORY,
                showChevron = true,
                onClick = onOpenStatistics,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow(
                title = stringResource(Res.string.settings_duplicates),
                subtitle = stringResource(Res.string.settings_duplicates_hint),
                icon = SyncClipIconKind.COPY,
                showChevron = true,
                onClick = onOpenDuplicates,
            )
        }
    }
}

@Preview(widthDp = 420)
@Composable
private fun SettingsAnalyticsSectionPreview() {
    SyncClipTheme {
        SettingsAnalyticsSection(onOpenStatistics = {}, onOpenDuplicates = {})
    }
}
