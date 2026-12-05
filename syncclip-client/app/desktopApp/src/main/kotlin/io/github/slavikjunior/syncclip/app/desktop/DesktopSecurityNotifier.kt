package io.github.slavikjunior.syncclip.app.desktop

import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.SecurityNotifier
import java.awt.Color
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * Desktop-реализация [SecurityNotifier] через системный трей.
 *
 * Compose `Tray` не отдаёт созданный им `TrayIcon`, поэтому сначала берём уже
 * добавленную иконку, а если её ещё нет (сервис стартует раньше UI) — создаём
 * свою. В headless-окружении и без трея уведомление тихо игнорируется: тесты и
 * CI не должны падать из-за отсутствия GUI.
 */
internal class DesktopSecurityNotifier(
    private val isTrayAvailable: () -> Boolean = {
        !GraphicsEnvironment.isHeadless() && SystemTray.isSupported()
    },
) : SecurityNotifier {

    private val lock = Any()
    private var ownedTrayIcon: TrayIcon? = null

    override fun notify(title: String, body: String, sound: Boolean, vibrate: Boolean) {
        try {
            if (!isTrayAvailable()) return
            resolveTrayIcon()?.displayMessage(title, body, TrayIcon.MessageType.INFO)
            if (sound) Toolkit.getDefaultToolkit().beep()
        } catch (error: Throwable) {
            AppLog.w(
                "DesktopNotifications",
                "notify failed",
                "type" to error::class.simpleName,
                "message" to error.message,
            )
        }
    }

    private fun resolveTrayIcon(): TrayIcon? = synchronized(lock) {
        ownedTrayIcon?.let { return it }

        val systemTray = SystemTray.getSystemTray()
        systemTray.trayIcons.firstOrNull()?.let { return it }

        val icon = TrayIcon(trayImage(), "SyncClip")
        icon.isImageAutoSize = true
        systemTray.add(icon)
        ownedTrayIcon = icon
        icon
    }

    private fun trayImage(): Image {
        val size = 16
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(0x1A, 0x6A, 0x8C)
            graphics.fillRoundRect(0, 0, size, size, 6, 6)
            graphics.color = Color.WHITE
            graphics.fillRoundRect(3, 4, 10, 2, 2, 2)
            graphics.fillRoundRect(3, 7, 10, 2, 2, 2)
            graphics.fillRoundRect(3, 10, 10, 2, 2, 2)
        } finally {
            graphics.dispose()
        }
        return image
    }
}
