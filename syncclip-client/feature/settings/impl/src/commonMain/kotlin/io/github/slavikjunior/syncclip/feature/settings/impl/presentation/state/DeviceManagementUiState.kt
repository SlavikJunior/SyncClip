package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import io.github.slavikjunior.syncclip.core.datastore.AppSettings
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettings
import io.github.slavikjunior.syncclip.core.datastore.NotificationSettings
import io.github.slavikjunior.syncclip.core.datastore.SecuritySettings
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.CategoryItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.GuestInvite
import org.jetbrains.compose.resources.StringResource

internal data class DeviceManagementUiState(
    val devices: List<DeviceItem> = emptyList(),
    val isLoading: Boolean = false,
    val pendingCount: Int = 0,
    val editingDeviceId: String? = null,
    val draftName: String = "",
    val draftIcon: DeviceKind = DeviceKind.DESKTOP,
    val error: StringResource? = null,
    /** FR-5.4: устройство, ожидающее подтверждения удаления. */
    val removeDevice: DeviceItem? = null,
    val isRemoving: Boolean = false,
    val autoStartSupported: Boolean = false,
    val autoStartEnabled: Boolean = false,
    val isAutoStartBusy: Boolean = false,
    val maxEntriesInput: String = ClipboardSettings.DEFAULT_MAX_ENTRIES.toString(),
    val ttlHoursInput: String = ClipboardSettings.DEFAULT_TTL_HOURS.toString(),
    val maxBytesMbInput: String = (ClipboardSettings.DEFAULT_MAX_BYTES / MEBIBYTE).toString(),
    val limitsError: StringResource? = null,
    val isLimitsSaving: Boolean = false,
    // ---- Phase 2: уведомления, приватность, безопасность, архив ----
    val notifications: NotificationSettings = NotificationSettings(),
    val autoClearSensitive: Boolean = false,
    /** US-022: есть ли на устройстве настроенная биометрия. */
    val biometricAvailable: Boolean = false,
    val biometricLock: Boolean = false,
    val biometricTimeoutMinutes: Int = SecuritySettings.DEFAULT_TIMEOUT_MINUTES,
    /** US-018/US-024: платформа умеет открывать системный диалог файлов. */
    val documentsSupported: Boolean = false,
    val isArchiveBusy: Boolean = false,
    val exportDialogVisible: Boolean = false,
    // ---- Phase 3: приватность, сессия, пауза, категории, гость ----
    /** US-027. */
    val privacyMode: Boolean = false,
    /** US-028: 0 / 15 / 30 / 60. */
    val sessionTimeoutMinutes: Int = AppSettings.DEFAULT_SESSION_TIMEOUT_MINUTES,
    /** FR-11.1: синхронизация приостановлена до этого момента. */
    val pauseUntilMillis: Long? = null,
    val isPaused: Boolean = false,
    /** US-023. */
    val categories: List<CategoryItem> = emptyList(),
    val categoryDraft: String = "",
    val categoryError: StringResource? = null,
    val isCategoryBusy: Boolean = false,
    /** US-025: активное приглашение и его QR. */
    val guestInvite: GuestInvite? = null,
    val isGuestBusy: Boolean = false,
    val guestError: StringResource? = null,
    // ---- Диагностика ----
    val logLevel: LogLevel = AppSettings.DEFAULT_LOG_LEVEL,
    val logSharingEnabled: Boolean = false,
    val isLogExporting: Boolean = false,
) {
    private companion object {
        const val MEBIBYTE = 1024L * 1024L
    }
}
