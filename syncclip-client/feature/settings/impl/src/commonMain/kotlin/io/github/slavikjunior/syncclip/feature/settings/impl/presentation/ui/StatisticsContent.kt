package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.component.SectionHeader
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIcon
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DailyCopyCount
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateCopy
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateGroup
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsIntent
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsUiState
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_back
import syncclip.feature.settings.impl.generated.resources.settings_cancel
import syncclip.feature.settings.impl.generated.resources.settings_duplicates
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_confirm
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_confirm_text
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_count
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_delete
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_find
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_none
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_local
import syncclip.feature.settings.impl.generated.resources.settings_statistics_average
import syncclip.feature.settings.impl.generated.resources.settings_statistics_average_size
import syncclip.feature.settings.impl.generated.resources.settings_statistics_chart
import syncclip.feature.settings.impl.generated.resources.settings_statistics_error
import syncclip.feature.settings.impl.generated.resources.settings_statistics_title
import syncclip.feature.settings.impl.generated.resources.settings_statistics_top_devices
import syncclip.feature.settings.impl.generated.resources.settings_statistics_total
import androidx.compose.foundation.layout.size
import kotlin.time.Instant

/** US-029/US-030: статистика использования и очистка дубликатов. */
@Composable
internal fun StatisticsContent(
    state: StatisticsUiState,
    onIntent: (StatisticsIntent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        modifier = modifier,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SyncClipSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    SyncClipIcon(
                        kind = SyncClipIconKind.CHEVRON_RIGHT,
                        contentDescription = stringResource(Res.string.settings_back),
                        // «Назад» смотрит влево: отдельного CHEVRON_LEFT в
                        // наборе иконок нет, поэтому стрелка зеркалится.
                        modifier = Modifier.rotate(180f),
                        size = 20.dp,
                    )
                }
                Text(
                    text = stringResource(Res.string.settings_statistics_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onBackground,
                )
            }

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(SyncClipSpacing.xl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            state.error?.let { error ->
                Text(
                    text = stringResource(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }

            StatisticsMetrics(state = state)

            SectionHeader(title = stringResource(Res.string.settings_duplicates))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(SyncClipSpacing.md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
                    ) {
                        Button(
                            onClick = { onIntent(StatisticsIntent.FindDuplicates) },
                            enabled = !state.isLoading,
                        ) {
                            Text(text = stringResource(Res.string.settings_duplicates_find))
                        }
                        if (state.duplicates.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    onIntent(StatisticsIntent.RequestDeleteDuplicates)
                                },
                                enabled = !state.isDeleting,
                            ) {
                                Text(text = stringResource(Res.string.settings_duplicates_delete))
                            }
                        }
                    }
                    if (state.duplicatesLoaded && state.duplicates.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.settings_duplicates_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = SyncClipSpacing.sm),
                        )
                    }
                    state.duplicates.forEachIndexed { index, group ->
                        DuplicateRow(
                            group = group,
                            expanded = group.text == state.expandedText,
                            copies = if (group.text == state.expandedText) {
                                state.copies
                            } else {
                                emptyList()
                            },
                            onClick = { onIntent(StatisticsIntent.ExpandDuplicates(group.text)) },
                        )
                        if (index < state.duplicates.lastIndex) {
                            HorizontalDivider(color = scheme.outlineVariant)
                        }
                    }
                }
            }
            Box(modifier = Modifier.height(SyncClipSpacing.lg))
        }
    }

    if (state.confirmDelete) {
        val removable = state.duplicates.sumOf { it.removableCount }
        AlertDialog(
            onDismissRequest = { onIntent(StatisticsIntent.DismissConfirm) },
            title = { Text(text = stringResource(Res.string.settings_duplicates_confirm)) },
            text = {
                Text(
                    text = stringResource(
                        Res.string.settings_duplicates_confirm_text,
                        removable,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onIntent(StatisticsIntent.ConfirmDeleteDuplicates) },
                ) {
                    Text(text = stringResource(Res.string.settings_duplicates_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { onIntent(StatisticsIntent.DismissConfirm) }) {
                    Text(text = stringResource(Res.string.settings_cancel))
                }
            },
        )
    }
}

@Composable
private fun StatisticsMetrics(state: StatisticsUiState) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(SyncClipSpacing.md),
            verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
        ) {
            MetricRow(
                label = stringResource(Res.string.settings_statistics_total),
                value = state.statistics.totalCopies.toString(),
            )
            MetricRow(
                label = stringResource(Res.string.settings_statistics_average),
                value = formatAverage(state.statistics.averagePerDay),
            )
            MetricRow(
                label = stringResource(Res.string.settings_statistics_average_size),
                value = "${state.statistics.averageBytes} B",
            )
            Text(
                text = stringResource(Res.string.settings_statistics_chart),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            CopyChart(days = state.statistics.lastWeek)
            if (state.statistics.topDevices.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.settings_statistics_top_devices),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                state.statistics.topDevices.forEach { device ->
                    MetricRow(label = device.deviceName, value = device.count.toString())
                }
            }
        }
    }
}

private fun formatAverage(value: Double): String {
    val rounded = (value * 10).toInt()
    return "${rounded / 10}.${rounded % 10}"
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Столбчатый график без внешней библиотеки (US-029).
 *
 * Семь столбцов — семь дней; высота пропорциональна максимуму недели. Своя
 * отрисовка выбрана осознанно: Vico/MPAndroidChart тянет зависимость ради
 * одного экрана и не поддерживает все таргеты CMP одинаково.
 */
@Composable
private fun CopyChart(days: List<DailyCopyCount>) {
    val max = days.maxOfOrNull { it.count } ?: 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEach { day ->
            val fraction = if (max == 0) 0f else day.count.toFloat() / max
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height((8 + 80 * fraction).dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(
                        if (day.count == 0) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    ),
            )
        }
    }
}

@Composable
private fun DuplicateRow(
    group: DuplicateGroup,
    expanded: Boolean,
    copies: List<DuplicateCopy>,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = group.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(Res.string.settings_duplicates_count, group.count),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (expanded) {
            // US-030: все копии с временем и устройством-источником.
            copies.forEach { copy ->
                Text(
                    text = "${Instant.fromEpochMilliseconds(copy.timestampMillis)} · " +
                        (copy.sourceDeviceId ?: stringResource(Res.string.settings_duplicates_local)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(widthDp = 420, heightDp = 900)
@Composable
private fun StatisticsContentPreview() {
    SyncClipTheme {
        StatisticsContent(
            state = StatisticsUiState(
                isLoading = false,
                statistics = io.github.slavikjunior.syncclip.feature.settings.impl.domain.model
                    .HistoryStatistics(
                        totalCopies = 42,
                        averagePerDay = 2.4,
                        averageBytes = 128,
                        lastWeek = listOf(
                            DailyCopyCount(1, 2),
                            DailyCopyCount(2, 5),
                            DailyCopyCount(3, 0),
                            DailyCopyCount(4, 7),
                            DailyCopyCount(5, 1),
                            DailyCopyCount(6, 4),
                            DailyCopyCount(7, 6),
                        ),
                    ),
            ),
            onIntent = {},
            onBack = {},
        )
    }
}
