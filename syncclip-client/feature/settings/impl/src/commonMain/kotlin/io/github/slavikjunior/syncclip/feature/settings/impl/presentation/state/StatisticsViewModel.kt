package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.HistoryInsightsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_duplicates_deleted
import syncclip.feature.settings.impl.generated.resources.settings_statistics_error

internal class StatisticsViewModel(
    private val repository: HistoryInsightsRepository,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(StatisticsUiState())

    /** Текущее чтение копий дубликата: новое отменяет предыдущее. */
    private var expandJob: Job? = null

    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    private val _effect = Channel<StatisticsEffect>(Channel.BUFFERED)
    val effect: Flow<StatisticsEffect> =
        _effect.receiveAsFlow().onEach {
            AppLog.d(SECTION, "effect", "type" to it::class.simpleName)
        }

    init {
        state.onEach { snapshot ->
            // Сами тексты дублей не пишем — только размеры групп.
            AppLog.state(
                SECTION,
                "ui",
                "totalCopies" to snapshot.statistics.totalCopies,
                "averagePerDay" to snapshot.statistics.averagePerDay,
                "week" to snapshot.statistics.lastWeek.size,
                "topDevices" to snapshot.statistics.topDevices.size,
                "averageBytes" to snapshot.statistics.averageBytes,
                "duplicates" to snapshot.duplicates.size,
                "expanded" to AppLog.fingerprint(snapshot.expandedText),
                "copies" to snapshot.copies.size,
                "loading" to snapshot.isLoading,
                "deleting" to snapshot.isDeleting,
                "duplicatesLoaded" to snapshot.duplicatesLoaded,
                "confirmDelete" to snapshot.confirmDelete,
                "error" to (snapshot.error != null),
            )
        }.launchIn(viewModelScope)
    }

    fun handleIntent(intent: StatisticsIntent) {
        AppLog.d(SECTION, "intent", "type" to intent::class.simpleName)
        when (intent) {
            StatisticsIntent.Load -> load()
            StatisticsIntent.FindDuplicates -> findDuplicates()
            is StatisticsIntent.ExpandDuplicates -> expandDuplicates(intent.text)
            StatisticsIntent.RequestDeleteDuplicates -> {
                if (_state.value.duplicates.isNotEmpty()) {
                    _state.update { it.copy(confirmDelete = true) }
                }
            }

            StatisticsIntent.ConfirmDeleteDuplicates -> deleteDuplicates()
            StatisticsIntent.DismissConfirm -> _state.update { it.copy(confirmDelete = false) }
            StatisticsIntent.DismissError -> _state.update { it.copy(error = null) }
        }
    }

    private fun load() {
        viewModelScope.launch {
            AppLog.d(SECTION, "load start")
            _state.update { it.copy(isLoading = true) }
            val statistics = runCatching { repository.statistics(nowMillis()) }.getOrNull()
            if (statistics == null) {
                AppLog.w(SECTION, "load failed")
            } else {
                AppLog.d(SECTION, "load done")
            }
            _state.update {
                it.copy(
                    statistics = statistics ?: it.statistics,
                    isLoading = false,
                    error = if (statistics == null) {
                        Res.string.settings_statistics_error
                    } else {
                        null
                    },
                )
            }
        }
    }

    private fun findDuplicates() {
        viewModelScope.launch {
            AppLog.d(SECTION, "findDuplicates start")
            _state.update { it.copy(isLoading = true, expandedText = null, copies = emptyList()) }
            val duplicates = runCatching { repository.duplicates() }.getOrNull()
            if (duplicates == null) {
                AppLog.w(SECTION, "findDuplicates failed")
            } else {
                AppLog.i(SECTION, "findDuplicates done", "groups" to duplicates.size)
            }
            _state.update {
                it.copy(
                    duplicates = duplicates.orEmpty(),
                    duplicatesLoaded = duplicates != null,
                    isLoading = false,
                    error = if (duplicates == null) {
                        Res.string.settings_statistics_error
                    } else {
                        null
                    },
                )
            }
        }
    }

    private fun expandDuplicates(text: String) {
        // Быстрые повторные тапы запускали несколько чтений: последний ответ
        // мог прийти раньше предыдущего и показать копии чужой группы.
        expandJob?.cancel()
        if (_state.value.expandedText == text) {
            AppLog.d(SECTION, "expandDuplicates collapse", "text" to AppLog.fingerprint(text))
            _state.update { it.copy(expandedText = null, copies = emptyList()) }
            return
        }
        expandJob = viewModelScope.launch {
            val copies = runCatching { repository.copies(text) }.getOrNull().orEmpty()
            AppLog.d(
                SECTION,
                "expandDuplicates done",
                "text" to AppLog.fingerprint(text),
                "copies" to copies.size,
            )
            _state.update { it.copy(expandedText = text, copies = copies) }
        }
    }

    private fun deleteDuplicates() {
        viewModelScope.launch {
            AppLog.i(SECTION, "deleteDuplicates start")
            _state.update { it.copy(confirmDelete = false, isDeleting = true) }
            val removed = runCatching { repository.deleteDuplicates() }.getOrNull()
            if (removed == null) {
                FailureLog.report(
                    "StatisticsViewModel.deleteDuplicates",
                    IllegalStateException("duplicate cleanup failed"),
                )
            } else {
                AppLog.i(SECTION, "deleteDuplicates done", "removed" to removed)
            }
            _state.update { it.copy(isDeleting = false) }
            if (removed != null) {
                _effect.send(
                    StatisticsEffect.ShowMessage(
                        message = Res.string.settings_duplicates_deleted,
                        args = listOf(removed),
                    ),
                )
                // Список пересобирается: после удаления дублей статистика другая.
                findDuplicates()
                load()
            }
        }
    }

    private companion object {
        const val SECTION = "StatisticsVM"
    }
}
