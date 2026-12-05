package io.github.slavikjunior.syncclip.feature.history.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.clipboard.ClipboardGateway
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntryType
import io.github.slavikjunior.syncclip.feature.history.impl.domain.repository.HistoryRepository
import io.github.slavikjunior.syncclip.shared.model.DeviceDirectory
import io.github.slavikjunior.syncclip.shared.model.deviceName
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class HistoryDetailViewModel(
    private val eventId: String,
    private val repository: HistoryRepository,
    private val deviceDirectory: DeviceDirectory? = null,
    private val gateway: ClipboardGateway? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(HistoryDetailUiState())
    val state: StateFlow<HistoryDetailUiState> = _state.asStateFlow()

    private val _effect = Channel<HistoryDetailEffect>(Channel.BUFFERED)
    val effect: Flow<HistoryDetailEffect> = _effect.receiveAsFlow()

    init {
        state.onEach { snapshot ->
            val entry = snapshot.entry
            AppLog.state(
                SECTION,
                "ui",
                "entry" to entry?.id,
                "text" to AppLog.fingerprint(entry?.text),
                "type" to entry?.type,
                "pinned" to (entry?.isPinned ?: false),
                "favorite" to (entry?.isFavorite ?: false),
                "source" to entry?.sourceDeviceId,
                "loading" to snapshot.isLoading,
                "categories" to snapshot.categories.size,
                "assigned" to snapshot.assignedCategoryIds.size,
            )
        }.launchIn(viewModelScope)
    }

    fun handleIntent(intent: HistoryDetailIntent) {
        AppLog.d(SECTION, "intent", "type" to intent::class.simpleName)
        when (intent) {
            HistoryDetailIntent.Load -> load()
            HistoryDetailIntent.Delete -> delete()
            HistoryDetailIntent.TogglePin -> togglePin()
            HistoryDetailIntent.Copy -> copy()
            is HistoryDetailIntent.ToggleCategory -> toggleCategory(intent.categoryId)
            HistoryDetailIntent.Back -> viewModelScope.launch {
                _effect.send(HistoryDetailEffect.NavigateBack)
            }
        }
    }

    /**
     * `LaunchedEffect(Unit)` в экране перезапускается при каждой новой
     * композиции (поворот, смена размера окна), а ViewModel переживает её.
     * Без флага подписки на категории множатся и переживают экран.
     */
    private var observersStarted = false

    private fun load() {
        if (observersStarted) {
            AppLog.d(SECTION, "load ignored: observers already started")
            return
        }
        observersStarted = true
        AppLog.d(SECTION, "load start")
        viewModelScope.launch {
            // Сбой чтения (повреждённая БД, нет места) — это «запись не
            // найдена», а не падение экрана: исключение ушло бы в
            // viewModelScope и убило приложение.
            val entry = runCatching { repository.findById(eventId) }.getOrNull()
            if (entry == null) {
                AppLog.w(SECTION, "load: entry not found")
            } else {
                AppLog.d(SECTION, "load: entry found", "entry" to entry.id, "text" to AppLog.fingerprint(entry.text))
            }
            val deviceName = deviceDirectory?.deviceName(entry?.sourceDeviceId)
            _state.update { state ->
                state.copy(
                    entry = entry?.let {
                        HistoryEntryUi(
                            id = it.id,
                            text = it.text,
                            timestampMillis = it.timestampMillis,
                            sourceDeviceId = it.sourceDeviceId,
                            isPinned = it.isPinned,
                            sourceDeviceName = deviceName,
                            type = HistoryEntryType.fromText(it.text),
                            isFavorite = it.isFavorite,
                            expiresAtMillis = it.expiresAtMillis,
                        )
                    },
                    isLoading = false,
                )
            }
        }
        // US-023: категории и их назначение — отдельные потоки: назначение
        // меняется в UI, а список категорий — в настройках.
        viewModelScope.launch {
            repository.observeCategories()
                .catch { emit(emptyList()) }
                .collect { categories -> _state.update { it.copy(categories = categories) } }
        }
        viewModelScope.launch {
            repository.observeCategoryIds(eventId)
                .catch { emit(emptyList()) }
                .collect { ids ->
                    _state.update { it.copy(assignedCategoryIds = ids.toSet()) }
                }
        }
    }

    private fun toggleCategory(categoryId: String) {
        viewModelScope.launch {
            val assigned = categoryId in _state.value.assignedCategoryIds
            val target = !assigned
            // Сбой записи не меняет состояние: список остаётся правдой БД.
            if (runCatching { repository.setCategory(eventId, categoryId, target) }.isFailure) {
                AppLog.w(SECTION, "toggleCategory failed", "category" to categoryId, "target" to target)
                return@launch
            }
            AppLog.d(SECTION, "toggleCategory", "category" to categoryId, "assigned" to target)
            _state.update { state ->
                state.copy(
                    assignedCategoryIds = if (target) {
                        state.assignedCategoryIds + categoryId
                    } else {
                        state.assignedCategoryIds - categoryId
                    },
                )
            }
        }
    }

    private fun delete() {
        viewModelScope.launch {
            val entry = _state.value.entry
            if (entry == null) {
                AppLog.w(SECTION, "delete ignored: entry not loaded")
                return@launch
            }
            if (entry.isPinned) {
                AppLog.i(SECTION, "delete ignored: entry pinned")
                return@launch
            }
            // Удаление не удалось — экран остаётся, запись видна: пользователь
            // может повторить, и приложение не падает.
            if (runCatching { repository.delete(entry.id) }.isFailure) {
                AppLog.w(SECTION, "delete failed")
                return@launch
            }
            AppLog.i(SECTION, "delete done", "entry" to entry.id)
            AppLog.d(SECTION, "effect", "type" to HistoryDetailEffect.NavigateBack::class.simpleName)
            _effect.send(HistoryDetailEffect.NavigateBack)
        }
    }

    /**
     * US-020: вставка идёт через gateway, чтобы наблюдатель буфера не принял
     * её за новое пользовательское копирование (иначе в истории появляется
     * дубль только что открытой записи).
     */
    private fun copy() {
        val entry = _state.value.entry
        if (entry == null) {
            AppLog.w(SECTION, "copy ignored: entry not loaded")
            return
        }
        val target = gateway
        if (target == null) {
            AppLog.w(SECTION, "copy ignored: clipboard gateway missing")
            return
        }
        AppLog.d(SECTION, "copy", "entry" to entry.id, "text" to AppLog.fingerprint(entry.text))
        viewModelScope.launch { ignoreFailure("HistoryDetailViewModel.copy") { target.insert(entry.text) } }
    }

    private fun togglePin() {
        viewModelScope.launch {
            val entry = _state.value.entry
            if (entry == null) {
                AppLog.w(SECTION, "togglePin ignored: entry not loaded")
                return@launch
            }
            val pinned = !entry.isPinned
            if (runCatching { repository.setPinned(entry.id, pinned) }.isFailure) {
                AppLog.w(SECTION, "togglePin failed", "pinned" to pinned)
                return@launch
            }
            AppLog.i(SECTION, "togglePin", "entry" to entry.id, "pinned" to pinned)
            _state.update { it.copy(entry = it.entry?.copy(isPinned = pinned)) }
        }
    }

    private companion object {
        const val SECTION = "HistoryDetailVM"
    }
}
