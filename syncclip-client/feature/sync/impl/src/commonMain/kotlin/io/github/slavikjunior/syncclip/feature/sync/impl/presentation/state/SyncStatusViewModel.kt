package io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.sync.api.ClipboardCaptureStarter
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncConnectionStatus
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardCaptureFeed
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardPacketSource
import io.github.slavikjunior.syncclip.shared.model.DeviceDirectory
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Статус синхронизации.
 *
 * Тумблеры не дублируются в состоянии: источник правды — [ClipboardSettingsStore],
 * а [SyncStatusUiState] показывает его снимок. Иначе после перезапуска
 * приложения UI показывал бы прошлое значение.
 */
internal class SyncStatusViewModel(
    private val captures: ClipboardCaptureFeed,
    private val settings: ClipboardSettingsStore,
    private val starter: ClipboardCaptureStarter,
    private val deviceDirectory: DeviceDirectory? = null,
    private val connection: StateFlow<SyncConnectionStatus>? = null,
    private val lanPeerCount: StateFlow<Int>? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SyncStatusUiState())
    val state: StateFlow<SyncStatusUiState> = _state.asStateFlow()

    private val _effect = Channel<SyncEffect>(Channel.BUFFERED)
    val effect: Flow<SyncEffect> = _effect.receiveAsFlow()

    private var devicesLoading = false
    private var devicesLoadedOnce = false

    init {
        viewModelScope.launch {
            settings.state.collect { current ->
                _state.update {
                    it.copy(isOnline = current.isOnline, autoInsert = current.autoInsert)
                }
            }
        }
        viewModelScope.launch {
            captures.captures().collect { packet ->
                // Счётчик считается по локальным захватам: исходящая очередь
                // транспорта — однопотребительский канал, и второй подписчик
                // «съедал» бы пакеты у доставки.
                _state.update {
                    it.copy(
                        lastText = packet.text,
                        lastCaptureAtMillis = packet.copiedAtMillis,
                        packetCount = it.packetCount + 1,
                    )
                }
            }
        }
        // FR-2.3: состояние соединения показывается пользователю. Подписка
        // живёт столько же, сколько экран; транспорт — `single`, поэтому
        // исключение из его потока не может уронить подписчика.
        connection?.let { status ->
            viewModelScope.launch {
                status.collect { value -> _state.update { it.copy(connectionStatus = value) } }
            }
        }
        lanPeerCount?.let { peers ->
            viewModelScope.launch {
                peers.collect { value -> _state.update { it.copy(lanPeerCount = value) } }
            }
        }
    }

    fun handleIntent(intent: SyncIntent) {
        when (intent) {
            SyncIntent.ToggleOnline -> toggleOnline()
            SyncIntent.ToggleAutoInsert -> toggleAutoInsert()
            SyncIntent.CaptureCurrent -> viewModelScope.launch { starter.captureCurrent() }
            SyncIntent.StartListening -> loadDevices()
            SyncIntent.RetryDevices -> loadDevices(force = true)
        }
    }

    private fun toggleOnline() {
        val online = !_state.value.isOnline
        viewModelScope.launch {
            // Сбой записи DataStore (переполненный диск, повреждённый файл) не
            // должен выбрасывать исключение в viewModelScope: приложение упало
            // бы на простом тапе по тумблеру. Экран следует за store, поэтому
            // при неудаче переключатель остаётся в прежнем положении.
            val applied = runCatching { settings.setOnline(online) }.isSuccess
            if (!applied) return@launch
            // Подтверждение нужно в обе стороны: без него пользователь не
            // понимает, применилось ли переключение.
            _effect.send(if (online) SyncEffect.SyncResumed else SyncEffect.SyncPaused)
        }
    }

    private fun toggleAutoInsert() {
        val autoInsert = !_state.value.autoInsert
        viewModelScope.launch {
            // См. [toggleOnline]: ошибка записи — не повод падать.
            ignoreFailure("SyncStatusViewModel.autoInsert") { settings.setAutoInsert(autoInsert) }
        }
    }

    /**
     * Загружает каталог устройств.
     *
     * Загрузка повторяется: сразу после входа сессия и сеть ещё «прогреваются»,
     * и одиночный сбой оставлял экран с пустым списком до перезапуска
     * приложения. Пустой ответ считается ошибкой: у аккаунта всегда есть хотя
     * бы текущее устройство, поэтому «пусто» — это не «устройств нет».
     */
    private fun loadDevices(force: Boolean = false) {
        val directory = deviceDirectory ?: return
        if (devicesLoading) return
        if (!force && devicesLoadedOnce) return
        devicesLoading = true
        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoadingDevices = true, devicesError = false) }
                var loaded: List<SyncDeviceUi>? = null
                var attempt = 0
                while (loaded == null && attempt < DEVICE_LOAD_ATTEMPTS) {
                    val devices = runCatching { directory.devices() }
                        .getOrDefault(emptyList())
                        .map { device ->
                            SyncDeviceUi(
                                id = device.id,
                                name = device.name,
                                icon = device.icon,
                                isCurrent = device.isCurrent,
                            )
                        }
                    if (devices.isNotEmpty()) {
                        loaded = devices
                    } else if (attempt < DEVICE_LOAD_ATTEMPTS - 1) {
                        delay(DEVICE_RETRY_BASE_MILLIS * (attempt + 1))
                    }
                    attempt++
                }
                val devices = loaded.orEmpty()
                devicesLoadedOnce = devices.isNotEmpty()
                _state.update {
                    it.copy(
                        devices = devices,
                        isLoadingDevices = false,
                        devicesError = devices.isEmpty(),
                    )
                }
            } finally {
                devicesLoading = false
            }
        }
    }

    private companion object {
        /** Первый запрос + два повтора: сеть после входа успевает подняться. */
        const val DEVICE_LOAD_ATTEMPTS = 3

        /** Пауза между повторами растёт линейно, чтобы не долбить сервер. */
        const val DEVICE_RETRY_BASE_MILLIS = 1_000L
    }
}
