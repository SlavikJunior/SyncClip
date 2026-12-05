package io.github.slavikjunior.syncclip.app.desktop

import io.github.slavikjunior.syncclip.core.datastore.NotificationSettings

/** Что делать с событием безопасности: показывать и включать ли звук. */
internal data class NotificationDecision(
    val show: Boolean,
    val sound: Boolean,
)

/**
 * Политика показа Desktop-уведомлений.
 *
 * Тип события выбирает тумблер (`newDevice` / `failedSignIn`), звук берётся из
 * общей настройки [NotificationSettings.sound]. Вибрация на Desktop не
 * используется и в решение не входит.
 */
internal object DesktopNotificationPolicy {

    fun decide(type: String, settings: NotificationSettings): NotificationDecision {
        val show = when (type) {
            TYPE_NEW_DEVICE -> settings.newDevice
            TYPE_MASTER_PASSWORD_FAILED -> settings.failedSignIn
            else -> false
        }
        return NotificationDecision(show = show, sound = show && settings.sound)
    }

    const val TYPE_NEW_DEVICE: String = "new_device"
    const val TYPE_MASTER_PASSWORD_FAILED: String = "master_password_failed"
}
