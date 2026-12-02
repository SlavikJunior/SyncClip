package io.github.slavikjunior.syncclip.core.platform

/**
 * Журнал сбоев, которые не должны ломать текущий сценарий (INV-21).
 *
 * Раньше это был `println`; теперь запись идёт в общий [AppLog] с уровнем WARN
 * и полями `type`/`message` — так сбой виден и в Logcat, и в файле, который
 * потом забирается с устройства. API оставлен прежним, чтобы не трогать
 * существующие вызовы и `ignoreFailure`.
 */
public object FailureLog {

    /** Префикс, по которому записи SyncClip ищутся в консоли платформы. */
    public const val TAG: String = AppLog.TAG

    public fun report(source: String, error: Throwable) {
        AppLog.w(source, "failure", "type" to error::class.simpleName, "message" to error.message)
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
