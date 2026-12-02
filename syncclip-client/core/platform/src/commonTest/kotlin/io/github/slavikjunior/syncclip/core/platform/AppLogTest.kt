package io.github.slavikjunior.syncclip.core.platform

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Журнал — инструмент диагностики рантайма, а не украшение: тесты фиксируют
 * формат (по нему строятся grep-запросы в собранных логах) и гарантию, что
 * секреты и многострочный текст не ломают разбор.
 */
class AppLogTest {

    private val records = mutableListOf<Triple<LogLevel, String, String>>()

    private fun installCollector(minLevel: LogLevel = LogLevel.VERBOSE) {
        records.clear()
        AppLog.install(
            sink = LogSink { level, section, message -> records += Triple(level, section, message) },
            minLevel = minLevel,
        )
        // Запись об установке приёмника в проверках не участвует.
        records.clear()
    }

    @AfterTest
    fun restoreDefaults() {
        AppLog.install(
            sink = LogSink { _, _, _ -> },
            minLevel = LogLevel.DEBUG,
        )
    }

    @Test
    fun formatsEventWithFieldsAsSingleLine() {
        installCollector()
        AppLog.i("SyncTransport", "connected", "attempt" to 2, "status" to "ONLINE")

        val (level, section, message) = records.single()
        assertEquals(LogLevel.INFO, level)
        assertEquals("SyncTransport", section)
        assertEquals("connected attempt=2 status='ONLINE'", message)
    }

    @Test
    fun flattensMultilineValues() {
        installCollector()
        AppLog.w("Incoming", "packet", "text" to "a\nb\rc")

        // Построчный анализ лога не должен разваливаться на многострочном тексте.
        assertFalse(records.single().third.contains('\n'))
        assertFalse(records.single().third.contains('\r'))
    }

    @Test
    fun filtersBelowMinLevel() {
        installCollector(minLevel = LogLevel.INFO)
        AppLog.d("SyncTransport", "hidden")
        AppLog.i("SyncTransport", "visible")

        assertEquals(listOf("visible"), records.map { it.third })
    }

    @Test
    fun stateSnapshotUsesStatePrefix() {
        installCollector()
        AppLog.state("Session", "change", "from" to "Loading", "to" to "SignedIn")

        assertTrue(records.single().third.startsWith("state:change "))
    }

    @Test
    fun transitionIsSilentWhenValueUnchanged() {
        installCollector()
        AppLog.transition("SyncTransport", "status", "ONLINE", "ONLINE")
        assertTrue(records.isEmpty())

        AppLog.transition("SyncTransport", "status", "ONLINE", "OFFLINE")
        assertEquals("transition:status from='ONLINE' to='OFFLINE'", records.single().third)
    }

    @Test
    fun fingerprintDoesNotLeakContent() {
        val secret = "super-secret-clipboard-text"
        val fingerprint = AppLog.fingerprint(secret)

        assertFalse(fingerprint.contains(secret))
        assertTrue(fingerprint.startsWith("chars=${secret.length}"))
        assertEquals("null", AppLog.fingerprint(null))
        assertEquals("chars=-1", AppLog.length(null))
    }

    @Test
    fun rendersErrorTypeAndMessage() {
        installCollector()
        AppLog.e("SyncTransport", "socket failed", IllegalStateException("boom"), "attempt" to 1)

        val message = records.single().third
        assertTrue(message.startsWith("socket failed attempt=1 error=IllegalStateException: boom"))
    }

    @Test
    fun capsVeryLongMessages() {
        installCollector()
        AppLog.i("App", "long", "value" to "x".repeat(2_000))

        val message = records.single().third
        assertTrue(message.contains("…"), "message не помечает обрезку: $message")
        assertTrue(message.length <= 513, "length=${message.length} message=$message")
    }
}
