package io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state

import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncConnectionStatus

internal data class SyncStatusUiState(
    val isOnline: Boolean = true,
    val autoInsert: Boolean = true,
    val lastText: String = "",
    /** Время последнего захвата: по нему экран показывает реальную давность. */
    val lastCaptureAtMillis: Long = 0L,
    /**
     * Сколько устройств аккаунта реально видно в локальной сети.
     *
     * Не путать с размером каталога [devices]: устройство может быть в
     * аккаунте, но выключено или в другой сети.
     */
    val lanPeerCount: Int = 0,
    val packetCount: Int = 0,
    val devices: List<SyncDeviceUi> = emptyList(),
    val isLoadingDevices: Boolean = false,
    /**
     * Каталог не удалось загрузить.
     *
     * Пустой список сам по себе двусмыслен: у аккаунта всегда есть текущее
     * устройство, поэтому пустота означает ошибку сети или сервера, а не
     * «устройств нет». Экран показывает это честно и предлагает повтор.
     */
    val devicesError: Boolean = false,
    /**
     * Состояние WebSocket-соединения (FR-2.3).
     *
     * По умолчанию [SyncConnectionStatus.ONLINE]: до первого события транспорта
     * экран не должен показывать тревогу. `SUSPENDED` — единственное состояние,
     * которое требует действия пользователя, поэтому оно и попадает в UI.
     */
    val connectionStatus: SyncConnectionStatus = SyncConnectionStatus.ONLINE,
)
