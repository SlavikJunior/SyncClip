package io.github.slavikjunior.syncclip.core.platform

/**
 * Журнал сбоев, которые не должны ломать текущий сценарий (INV-21).
 *
 * Отдельной logging-зависимости в проекте нет (AGENTS.md: новые зависимости —
 * только с апрувом), поэтому сообщение уходит в стандартный вывод платформы:
 * Logcat видит `System.out`, Desktop — консоль, iOS — лог Xcode. Этого
 * достаточно, чтобы best-effort сбой не исчезал молча, но приложение
 * продолжало работать.
 */
public object FailureLog {

    /** Префикс, по которому сообщения SyncClip ищутся в консоли платформы. */
    public const val TAG: String = "SyncClip"

    public fun report(source: String, error: Throwable) {
        println("$TAG/$source: ${error::class.simpleName}: ${error.message ?: error}")
    }
}

/**
 * Выполняет best-effort действие: сбой пишется в [FailureLog] и не пробрасывается.
 *
 * Нужен там, где по контракту сценария отказ не критичен (закрытие сокета, запись
 * настройки, регистрация push-токена), но и терять его молча нельзя: иначе
 * непонятно, почему тумблер «не запомнился» или пакет не дошёл.
 *
 * `source` — короткая метка места (`"LanSyncTransport.start"`), чтобы в логе было
 * видно, чей сбой.
 */
public inline fun ignoreFailure(source: String, block: () -> Unit) {
    runCatching(block).onFailure { error -> FailureLog.report(source, error) }
}
