package io.github.slavikjunior.syncclip.app.desktop

import kotlin.test.Test

/** Без трея уведомление — тихий no-op, а не исключение. */
class DesktopSecurityNotifierTest {

    @Test
    fun `no tray is a no-op`() {
        DesktopSecurityNotifier(isTrayAvailable = { false })
            .notify(title = "SyncClip", body = "body", sound = true, vibrate = false)
    }
}
