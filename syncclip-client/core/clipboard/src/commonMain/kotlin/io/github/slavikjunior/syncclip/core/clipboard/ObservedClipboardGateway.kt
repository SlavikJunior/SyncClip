package io.github.slavikjunior.syncclip.core.clipboard

import io.github.slavikjunior.syncclip.core.platform.AppLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Окно, в котором системное событие с тем же текстом считается дублем одного
 * копирования, а не новым событием. Системные callback'и иногда приходят
 * дважды на одно изменение; 1 секунды хватает, чтобы это погасить, и мало,
 * чтобы потерять осознанный повтор.
 */
internal const val DEFAULT_DUPLICATE_WINDOW_MILLIS = 1_000L

/**
 * Реализация [ClipboardGateway] поверх платформенного буфера.
 *
 * Правила (в порядке проверки):
 * 1. пустой текст не синхронизируется;
 * 2. текст больше [maxTextBytes] отбрасывается (NFR: 512 КиБ);
 * 3. событие, совпавшее с собственной программной вставкой в пределах
 *    [echoWindowMillis], — это эхо, а не копирование пользователя (FR-2.7).
 *    Окно действует на всю свою длительность и поглощает все callback'и одной
 *    вставки: платформа присылает их несколько (Android — дважды), и
 *    одноразовой метки не хватало — второй callback уходил в сеть эхом;
 * 4. точный повтор уже принятого текста в пределах [duplicateWindowMillis]
 *    не создаёт новое событие (системный callback может прийти дважды).
 *
 * Окно повтора короткое намеренно: осознанное повторное копирование того же
 * текста через несколько секунд — валидное событие, и раньше оно терялось
 * навсегда.
 *
 * Мьютекс нужен потому, что [insert] и системный callback приходят из разных
 * потоков: метка вставки должна быть видна проверке эха атомарно.
 */
internal class ObservedClipboardGateway(
    private val systemClipboard: SystemClipboard,
    private val clock: EpochClock,
    private val echoWindowMillis: Long,
    private val maxTextBytes: Int,
    private val duplicateWindowMillis: Long = DEFAULT_DUPLICATE_WINDOW_MILLIS,
) : ClipboardGateway {

    private val mutex = Mutex()
    private var lastAcceptedText: String? = null
    private var lastAcceptedAtMillis: Long = 0L

    /** `StateFlow` вместо `var`: значение читается из другого потока без гонки. */
    private val lastCaptureMillis = MutableStateFlow(0L)
    private var injectedText: String? = null
    private var injectedAtMillis: Long = 0L

    override fun localCopies(): Flow<ClipboardCapture> =
        systemClipboard.changes().mapNotNull { change -> accept(change) }

    override suspend fun currentText(): String? =
        systemClipboard.read()?.takeIf { it.isNotBlank() }

    override suspend fun insert(text: String) {
        if (text.isBlank()) {
            AppLog.v("Clipboard", "insert skipped: blank")
            return
        }
        AppLog.d("Clipboard", "insert", "text" to AppLog.fingerprint(text))
        val now = clock.nowMillis()
        mutex.withLock {
            injectedText = text
            injectedAtMillis = now
        }
        try {
            systemClipboard.write(text)
        } catch (failure: Throwable) {
            // Запись не удалась — буфера не изменилось, и метки эха быть не
            // должно: иначе следующее РЕАЛЬНОЕ копирование того же текста
            // пользователем было бы отброшено как собственное эхо.
            // Снимаем только СВОЮ метку: параллельный `insert` мог уже поставить
            // свою, и её нельзя терять.
            AppLog.w(
                "Clipboard",
                "insert failed",
                "type" to failure::class.simpleName,
                "message" to failure.message,
            )
            mutex.withLock {
                if (injectedText == text && injectedAtMillis == now) {
                    injectedText = null
                    injectedAtMillis = 0L
                }
            }
            throw failure
        }
    }

    override fun lastLocalCaptureMillis(): Long = lastCaptureMillis.value

    private suspend fun accept(change: ClipboardChange): ClipboardCapture? = mutex.withLock {
        val text = change.text
        if (text.isBlank()) {
            AppLog.v("Clipboard", "ignore: blank")
            return@withLock null
        }
        val bytes = ClipboardLimits.utf8Size(text)
        if (bytes > maxTextBytes) {
            AppLog.d("Clipboard", "ignore: oversize", "bytes" to bytes, "limit" to maxTextBytes)
            return@withLock null
        }

        val now = clock.nowMillis()
        if (isOwnInjection(text, now)) {
            // Метку НЕ снимаем: Android присылает callback на одну программную
            // вставку дважды, и второй приходит уже после того, как первый был
            // погашен. Одноразовая метка пропускала его как «копирование
            // пользователя», и устройство отсылало эхо обратно в сеть
            // (дубль в истории у обоих устройств). Пока действует окно эха,
            // любое число таких callback'ов — это одна и та же вставка.
            // Заодно фиксируем «уже видели»: если платформа пришлёт событие
            // позже окна эха, его погасит окно дублей.
            lastAcceptedText = text
            lastAcceptedAtMillis = now
            AppLog.v("Clipboard", "ignore: own injection echo", "bytes" to bytes)
            return@withLock null
        }
        if (lastAcceptedText == text && now - lastAcceptedAtMillis <= duplicateWindowMillis) {
            AppLog.v(
                "Clipboard",
                "ignore: duplicate within window",
                "elapsedMs" to (now - lastAcceptedAtMillis),
            )
            return@withLock null
        }

        lastAcceptedText = text
        lastAcceptedAtMillis = now
        lastCaptureMillis.value = now
        AppLog.d("Clipboard", "accepted local copy", "bytes" to bytes, "at" to now)
        ClipboardCapture(text = text, capturedAtMillis = now)
    }

    private fun isOwnInjection(text: String, nowMillis: Long): Boolean {
        val injected = injectedText ?: return false
        if (injected != text) return false
        val elapsed = nowMillis - injectedAtMillis
        // Отрицательная разница — часы сдвинулись назад; трактуем как эхо.
        return elapsed <= echoWindowMillis
    }
}
