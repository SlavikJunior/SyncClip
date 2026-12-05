package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.ArchiveFormat
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind

internal sealed interface DeviceIntent {

    data object Load : DeviceIntent

    data object RetryPending : DeviceIntent

    data class OpenRename(val deviceId: String) : DeviceIntent

    data class NameChanged(val name: String) : DeviceIntent

    data class IconSelected(val icon: DeviceKind) : DeviceIntent

    data object Save : DeviceIntent

    /** FR-5.4: открыть подтверждение удаления устройства. */
    data class OpenRemoveDevice(val deviceId: String) : DeviceIntent

    data object ConfirmRemoveDevice : DeviceIntent

    data object DismissRemoveDevice : DeviceIntent

    data object DismissDialog : DeviceIntent

    data object DismissError : DeviceIntent

    /** Автозапуск Desktop (FR-3.1); на Android/iOS намерение игнорируется. */
    data object ToggleAutoStart : DeviceIntent

    data class EntriesChanged(val value: String) : DeviceIntent

    data class TtlHoursChanged(val value: String) : DeviceIntent

    data class MaxBytesMbChanged(val value: String) : DeviceIntent

    /** FR-4.3: применить все три лимита истории. */
    data object SaveHistoryLimits : DeviceIntent

    /** US-009: переключатель в секции уведомлений. */
    data class ToggleNotification(val kind: NotificationKind) : DeviceIntent

    /** US-021. */
    data object ToggleAutoClearSensitive : DeviceIntent

    /** US-022: включение/выключение биометрической блокировки. */
    data object ToggleBiometricLock : DeviceIntent

    data class SetBiometricTimeout(val minutes: Int) : DeviceIntent

    /** US-018: диалог выбора формата экспорта. */
    data object OpenExportDialog : DeviceIntent

    data object DismissExportDialog : DeviceIntent

    data class ExportHistory(val format: ArchiveFormat) : DeviceIntent

    /** US-024: выбрать файл и импортировать записи. */
    data object ImportHistory : DeviceIntent

    // ---- Phase 3 (Power User) ----

    /** US-027: скрывать текст в истории до тапа. */
    data object TogglePrivacyMode : DeviceIntent

    /** US-028: автовыход после бездействия. */
    data class SetSessionTimeout(val minutes: Int) : DeviceIntent

    /** FR-11.1: пауза синхронизации на [minutes] минут. */
    data class PauseSync(val minutes: Int) : DeviceIntent

    data object ResumeSync : DeviceIntent

    /** US-023: управление категориями. */
    data class CategoryDraftChanged(val value: String) : DeviceIntent

    data object CreateCategory : DeviceIntent

    data class DeleteCategory(val id: String) : DeviceIntent

    /** US-025: приглашение гостя и QR-код. */
    data object OpenGuestDialog : DeviceIntent

    data object DismissGuestDialog : DeviceIntent

    // ---- Диагностика ----

    /** Минимальный уровень журнала; применяется сразу и сохраняется. */
    data class SetLogLevel(val level: LogLevel) : DeviceIntent

    /** Отправлять журнал на сервер (виден в Grafana). */
    data object ToggleLogSharing : DeviceIntent

    /** Экспорт среза журнала через системный диалог файлов. */
    data object ExportLogs : DeviceIntent
}

/** Какой тумблер уведомлений переключили. */
internal enum class NotificationKind {
    NEW_COPIES,
    NEW_DEVICE,
    FAILED_SIGN_IN,
    SOUND,
    VIBRATION,
}
