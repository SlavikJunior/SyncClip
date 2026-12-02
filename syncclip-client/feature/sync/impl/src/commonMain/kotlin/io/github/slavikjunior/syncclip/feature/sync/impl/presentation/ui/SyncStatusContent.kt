package io.github.slavikjunior.syncclip.feature.sync.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.clipboard.EpochClock
import io.github.slavikjunior.syncclip.core.designsystem.component.ClipboardCard
import io.github.slavikjunior.syncclip.core.designsystem.component.DeviceRow
import io.github.slavikjunior.syncclip.core.designsystem.component.EmptyState
import io.github.slavikjunior.syncclip.core.designsystem.component.SectionHeader
import io.github.slavikjunior.syncclip.core.designsystem.component.StatusPill
import io.github.slavikjunior.syncclip.core.designsystem.component.StatusPillState
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIcon
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncIndicator
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncIndicatorState
import io.github.slavikjunior.syncclip.core.designsystem.preview.FormFactorPreviews
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncConnectionStatus
import io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state.SyncDeviceUi
import io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state.SyncIntent
import io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state.SyncStatusUiState
import io.github.slavikjunior.syncclip.shared.model.DeviceIcon
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.sync.impl.generated.resources.Res
import syncclip.feature.sync.impl.generated.resources.sync_auto_insert
import syncclip.feature.sync.impl.generated.resources.sync_auto_insert_hint
import syncclip.feature.sync.impl.generated.resources.sync_capture_now
import syncclip.feature.sync.impl.generated.resources.sync_devices
import syncclip.feature.sync.impl.generated.resources.sync_devices_count
import syncclip.feature.sync.impl.generated.resources.sync_devices_error
import syncclip.feature.sync.impl.generated.resources.sync_devices_error_hint
import syncclip.feature.sync.impl.generated.resources.sync_done_title
import syncclip.feature.sync.impl.generated.resources.sync_empty
import syncclip.feature.sync.impl.generated.resources.sync_indicator_description
import syncclip.feature.sync.impl.generated.resources.sync_just_now
import syncclip.feature.sync.impl.generated.resources.sync_lan_few
import syncclip.feature.sync.impl.generated.resources.sync_lan_many
import syncclip.feature.sync.impl.generated.resources.sync_lan_one
import syncclip.feature.sync.impl.generated.resources.sync_last_transfer
import syncclip.feature.sync.impl.generated.resources.sync_no_devices
import syncclip.feature.sync.impl.generated.resources.sync_no_devices_hint
import syncclip.feature.sync.impl.generated.resources.sync_offline
import syncclip.feature.sync.impl.generated.resources.sync_offline_title
import syncclip.feature.sync.impl.generated.resources.sync_online
import syncclip.feature.sync.impl.generated.resources.sync_packets_few
import syncclip.feature.sync.impl.generated.resources.sync_packets_many
import syncclip.feature.sync.impl.generated.resources.sync_packets_one
import syncclip.feature.sync.impl.generated.resources.sync_pause
import syncclip.feature.sync.impl.generated.resources.sync_resume
import syncclip.feature.sync.impl.generated.resources.sync_retry
import syncclip.feature.sync.impl.generated.resources.sync_source
import syncclip.feature.sync.impl.generated.resources.sync_subtitle
import syncclip.feature.sync.impl.generated.resources.sync_suspended_hint
import syncclip.feature.sync.impl.generated.resources.sync_suspended_title
import syncclip.feature.sync.impl.generated.resources.sync_this_device
import syncclip.feature.sync.impl.generated.resources.sync_time_days
import syncclip.feature.sync.impl.generated.resources.sync_time_hours
import syncclip.feature.sync.impl.generated.resources.sync_time_minutes
import syncclip.feature.sync.impl.generated.resources.sync_title

@Composable
internal fun SyncStatusContent(
    state: SyncStatusUiState,
    onIntent: (SyncIntent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    LaunchedEffect(Unit) { onIntent(SyncIntent.StartListening) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Верхний инсет — на контенте, нижний — на каркасе навигации:
        // systemBars из Scaffold иначе удвоили бы статус-бар.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    // На широком окне секции не растягиваются на всю ширину.
                    .widthIn(max = SyncClipSpacing.contentMaxWidth)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SyncClipSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.lg),
            ) {
                Spacer(modifier = Modifier.height(SyncClipSpacing.xs))
                SyncHeader()
                SyncHero(state = state, onIntent = onIntent)
                SectionHeader(
                    title = stringResource(Res.string.sync_devices),
                    trailing = stringResource(Res.string.sync_devices_count, state.devices.size),
                )
                SyncDevices(state = state, onIntent = onIntent)
                SectionHeader(title = stringResource(Res.string.sync_last_transfer))
                LastTransfer(state = state)
            }
        }
    }
}

@Composable
private fun SyncHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.sync_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.sync_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SyncHero(
    state: SyncStatusUiState,
    onIntent: (SyncIntent) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // FR-2.3: после пяти неудачных переподключений транспорт уходит в SUSPENDED,
    // и пользователь должен это увидеть — иначе синхронизация «молча» стоит.
    // Пауза самим пользователем (isOnline = false) приоритетнее: это его выбор,
    // и тревожное сообщение здесь было бы ложным.
    val suspended = state.isOnline && state.connectionStatus == SyncConnectionStatus.SUSPENDED
    val title = when {
        suspended -> stringResource(Res.string.sync_suspended_title)
        state.isOnline -> stringResource(Res.string.sync_done_title)
        else -> stringResource(Res.string.sync_offline_title)
    }
    val subtitle = if (suspended) {
        stringResource(Res.string.sync_suspended_hint)
    } else {
        PacketsLabel(state.packetCount)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SyncClipSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.md),
        ) {
            SyncIndicator(
                title = title,
                subtitle = subtitle,
                state = when {
                    suspended -> SyncIndicatorState.ERROR
                    state.isOnline -> SyncIndicatorState.IDLE
                    else -> SyncIndicatorState.OFFLINE
                },
                contentDescription = stringResource(
                    Res.string.sync_indicator_description,
                    title,
                ),
            )
            if (state.isOnline) {
                OutlinedButton(
                    onClick = { onIntent(SyncIntent.ToggleOnline) },
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    SyncClipIcon(
                        kind = SyncClipIconKind.SYNC,
                        contentDescription = null,
                        size = 16.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(Res.string.sync_pause))
                }
            } else {
                Button(
                    onClick = { onIntent(SyncIntent.ToggleOnline) },
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    SyncClipIcon(
                        kind = SyncClipIconKind.SYNC,
                        contentDescription = null,
                        size = 16.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(Res.string.sync_resume))
                }
            }
            StatusPill(
                label = LanLabel(state.lanPeerCount),
                // Наличие пиров честнее показывать трёхзначно: в Offline сеть
                // выключена пользователем, в Online без пиров LAN просто пуст.
                state = when {
                    !state.isOnline -> StatusPillState.OFFLINE
                    state.lanPeerCount > 0 -> StatusPillState.ONLINE
                    else -> StatusPillState.NEUTRAL
                },
                icon = SyncClipIconKind.WIFI,
            )
            HorizontalDivider(color = scheme.outlineVariant)
            AutoInsertRow(
                enabled = state.autoInsert,
                onToggle = { onIntent(SyncIntent.ToggleAutoInsert) },
            )
            OutlinedButton(
                onClick = { onIntent(SyncIntent.CaptureCurrent) },
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                SyncClipIcon(
                    kind = SyncClipIconKind.CLIPBOARD,
                    contentDescription = null,
                    size = 16.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(Res.string.sync_capture_now))
            }
        }
    }
}

/** FR-2.10: переключатель авто-вставки живёт рядом с тумблером Online. */
@Composable
private fun AutoInsertRow(
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.md),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.sync_auto_insert),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.sync_auto_insert_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = { onToggle() },
        )
    }
}

@Composable
private fun SyncDevices(state: SyncStatusUiState, onIntent: (SyncIntent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    when {
        state.isLoadingDevices -> {
            Box(
                modifier = Modifier.fillMaxWidth().padding(SyncClipSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }

        // Пустой каталог у аккаунта с текущим устройством — это сбой загрузки,
        // а не «устройств нет». Показываем честно и даём повторить, иначе
        // пользователь видит пустой список до перезапуска приложения.
        state.devicesError -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(SyncClipSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.md),
                ) {
                    Text(
                        text = stringResource(Res.string.sync_devices_error),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.sync_devices_error_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { onIntent(SyncIntent.RetryDevices) },
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        Text(text = stringResource(Res.string.sync_retry))
                    }
                }
            }
        }

        state.devices.isEmpty() -> {
            EmptyState(
                title = stringResource(Res.string.sync_no_devices),
                message = stringResource(Res.string.sync_no_devices_hint),
                icon = SyncClipIconKind.DEVICES,
            )
        }

        else -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column {
                    state.devices.forEachIndexed { index, device ->
                        val current = device.isCurrent
                        DeviceRow(
                            name = device.name,
                            subtitle = if (current) {
                                stringResource(Res.string.sync_this_device)
                            } else {
                                null
                            },
                            icon = device.icon.toSyncClipIcon(),
                            // Сервер не сообщает наличие каждого устройства:
                            // раньше «Online» рисовалось для всех, и
                            // пользователь ждал синхронизации с выключенным
                            // ноутбуком. Статус показываем только для себя.
                            statusLabel = if (current) {
                                if (state.isOnline) {
                                    stringResource(Res.string.sync_online)
                                } else {
                                    stringResource(Res.string.sync_offline)
                                }
                            } else {
                                null
                            },
                            status = when {
                                !current -> StatusPillState.NEUTRAL
                                state.isOnline -> StatusPillState.ONLINE
                                else -> StatusPillState.OFFLINE
                            },
                        )
                        if (index < state.devices.lastIndex) {
                            HorizontalDivider(color = scheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LastTransfer(state: SyncStatusUiState) {
    if (state.lastText.isBlank()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = stringResource(Res.string.sync_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(SyncClipSpacing.lg),
            )
        }
    } else {
        // Время обновляется раз в полминуты: подпись «только что» навсегда
        // была бы ложью, а тикать чаще на этом экране незачем.
        val nowMillis by produceState(
            initialValue = EpochClock.System.nowMillis(),
            state.lastCaptureAtMillis,
        ) {
            while (true) {
                delay(TIME_LABEL_REFRESH_MILLIS)
                value = EpochClock.System.nowMillis()
            }
        }
        ClipboardCard(
            text = AnnotatedString(state.lastText),
            sourceLabel = stringResource(Res.string.sync_source),
            sourceIcon = SyncClipIconKind.CLIPBOARD,
            timeLabel = TransferTimeLabel(state.lastCaptureAtMillis, nowMillis),
        )
    }
}

/** Относительная давность последней передачи, без ложного «только что». */
@Composable
private fun TransferTimeLabel(timestampMillis: Long, nowMillis: Long): String {
    val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
    return when {
        // 0 — время неизвестно (старое состояние/восстановленный процесс).
        timestampMillis <= 0L || diff < MINUTE_MILLIS -> stringResource(Res.string.sync_just_now)
        diff < HOUR_MILLIS -> stringResource(
            Res.string.sync_time_minutes,
            (diff / MINUTE_MILLIS).toInt(),
        )
        diff < DAY_MILLIS -> stringResource(
            Res.string.sync_time_hours,
            (diff / HOUR_MILLIS).toInt(),
        )
        else -> stringResource(Res.string.sync_time_days, (diff / DAY_MILLIS).toInt())
    }
}

private const val TIME_LABEL_REFRESH_MILLIS = 30_000L
private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MILLIS = 60 * MINUTE_MILLIS
private const val DAY_MILLIS = 24 * HOUR_MILLIS

private fun DeviceIcon.toSyncClipIcon(): SyncClipIconKind = when (this) {
    DeviceIcon.PHONE -> SyncClipIconKind.PHONE
    DeviceIcon.TABLET -> SyncClipIconKind.TABLET
    DeviceIcon.LAPTOP -> SyncClipIconKind.LAPTOP
    DeviceIcon.DESKTOP -> SyncClipIconKind.DESKTOP
    DeviceIcon.WATCH -> SyncClipIconKind.WATCH
    DeviceIcon.TV -> SyncClipIconKind.TV
}

@Composable
private fun PacketsLabel(count: Int): String = when (pluralIndex(count)) {
    0 -> stringResource(Res.string.sync_packets_one, count)
    1 -> stringResource(Res.string.sync_packets_few, count)
    else -> stringResource(Res.string.sync_packets_many, count)
}

@Composable
private fun LanLabel(count: Int): String = when (pluralIndex(count)) {
    0 -> stringResource(Res.string.sync_lan_one, count)
    1 -> stringResource(Res.string.sync_lan_few, count)
    else -> stringResource(Res.string.sync_lan_many, count)
}

private fun pluralIndex(count: Int): Int {
    val mod100 = count % 100
    val mod10 = count % 10
    return when {
        mod100 in 11..14 -> 2
        mod10 == 1 -> 0
        mod10 in 2..4 -> 1
        else -> 2
    }
}

@FormFactorPreviews
@Composable
private fun SyncStatusContentPreview() {
    SyncClipTheme {
        SyncStatusContent(
            state = SyncStatusUiState(
                isOnline = true,
                packetCount = 3,
                devices = listOf(
                    SyncDeviceUi("1", "MacBook Pro", DeviceIcon.LAPTOP, isCurrent = true),
                    SyncDeviceUi("2", "iPhone 15 Pro", DeviceIcon.PHONE),
                    SyncDeviceUi("3", "Pixel 9", DeviceIcon.PHONE),
                ),
            ),
            onIntent = {},
        )
    }
}
