package io.github.slavikjunior.syncclip.app.desktop

import io.github.slavikjunior.syncclip.core.datastore.NotificationSettings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Политика Desktop-уведомлений: тип события + настройки пользователя. */
internal class DesktopNotificationPolicyTest {

    private val defaults = NotificationSettings()

    @Test
    fun `new device follows the newDevice toggle`() {
        val enabled = DesktopNotificationPolicy.decide(
            DesktopNotificationPolicy.TYPE_NEW_DEVICE,
            defaults.copy(newDevice = true),
        )
        assertTrue(enabled.show)

        val disabled = DesktopNotificationPolicy.decide(
            DesktopNotificationPolicy.TYPE_NEW_DEVICE,
            defaults.copy(newDevice = false),
        )
        assertFalse(disabled.show)
    }

    @Test
    fun `failed master password follows the failedSignIn toggle`() {
        val enabled = DesktopNotificationPolicy.decide(
            DesktopNotificationPolicy.TYPE_MASTER_PASSWORD_FAILED,
            defaults.copy(failedSignIn = true),
        )
        assertTrue(enabled.show)

        val disabled = DesktopNotificationPolicy.decide(
            DesktopNotificationPolicy.TYPE_MASTER_PASSWORD_FAILED,
            defaults.copy(failedSignIn = false),
        )
        assertFalse(disabled.show)
    }

    @Test
    fun `unknown event type is never shown`() {
        val decision = DesktopNotificationPolicy.decide(
            type = "something_else",
            settings = defaults.copy(newDevice = true, failedSignIn = true),
        )
        assertFalse(decision.show)
        assertFalse(decision.sound)
    }

    @Test
    fun `sound follows the shared sound toggle only for shown events`() {
        assertTrue(
            DesktopNotificationPolicy.decide(
                DesktopNotificationPolicy.TYPE_NEW_DEVICE,
                defaults.copy(newDevice = true, sound = true),
            ).sound,
        )
        assertFalse(
            DesktopNotificationPolicy.decide(
                DesktopNotificationPolicy.TYPE_NEW_DEVICE,
                defaults.copy(newDevice = true, sound = false),
            ).sound,
        )
        assertFalse(
            DesktopNotificationPolicy.decide(
                DesktopNotificationPolicy.TYPE_NEW_DEVICE,
                defaults.copy(newDevice = false, sound = true),
            ).sound,
            "скрытое уведомление не должно звучать",
        )
    }

    @Test
    fun `vibration does not affect desktop visibility`() {
        val decision = DesktopNotificationPolicy.decide(
            DesktopNotificationPolicy.TYPE_MASTER_PASSWORD_FAILED,
            defaults.copy(failedSignIn = true, vibration = false),
        )
        assertTrue(decision.show)
    }
}
