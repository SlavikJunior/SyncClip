package io.github.slavikjunior.syncclip.core.platform

import kotlin.concurrent.Volatile

/**
 * Уровень записи журнала. Порядок объявления задаёт фильтрацию: всё, что ниже
 * [AppLog.minLevel], не форматируется и не пишется.
 */
public enum class LogLevel(public val letter: Char) {
    VERBOSE('V'),
    DEBUG('D'),
    INFO('I'),
    WARN('W'),
    ERROR('E'),
}

/**
 * Приёмник журнала. Реализации платформенные (`:core:platform` → androidMain,
 * jvmMain, iosMain): общий код не знает ни про Logcat, ни про файлы.
 *
 * Реализация обязана быть потокобезопасной: [AppLog] вызывает её из любых
 * корутин и потоков без дополнительной синхронизации.
 */
public fun interface LogSink {

    /**
     * @param section короткая метка источника (`"SyncTransport"`, `"HistoryVM"`).
     * @param message уже отформатированная однострочная запись без префикса
     *   времени — его добавляет приёмник.
     */
    public fun write(level: LogLevel, section: String, message: String)
}

/**
 * Структурный журнал приложения.
 *
 * Задача — восстановить по логу, **как менялось состояние в рантайме**: каждое
 * событие пишется строкой `событие ключ=значение …`, а не свободным текстом.
 * Это позволяет потом грепать (`grep 'session='`) и сравнивать последовательности
 * статусов, не читая код.
 *
 * Правила:
 * - секреты не логируются. Никогда не передавайте сюда пароль, токен, email или
 *   текст буфера. Для строк есть [fingerprint] (`chars=N,hash=…`) и [length].
 * - приёмник ставится один раз на старте процесса ([install]); до установки
 *   работает консольный fallback, поэтому ранние логи не теряются.
 * - логирование не бросает исключений: приёмник пишет best-effort.
 */
public object AppLog {

    /** Префикс, по которому записи SyncClip ищутся в консоли и Logcat. */
    public const val TAG: String = "SyncClip"

    private const val MAX_VALUE_LENGTH: Int = 120
    private const val MAX_MESSAGE_LENGTH: Int = 512

    private val consoleSink: LogSink = LogSink { level, section, message ->
        println("${level.letter}/$TAG/$section: $message")
    }

    @Volatile
    private var sink: LogSink = consoleSink

    /** Минимальный уровень; по умолчанию DEBUG — рантайм-диагностика видна. */
    @Volatile
    public var minLevel: LogLevel = LogLevel.DEBUG

    public fun install(sink: LogSink, minLevel: LogLevel = LogLevel.DEBUG) {
        this.sink = sink
        this.minLevel = minLevel
        i("AppLog", "installed", "sink" to sink::class.simpleName, "minLevel" to minLevel)
    }

    public fun isEnabled(level: LogLevel): Boolean = level.ordinal >= minLevel.ordinal

    public fun log(
        level: LogLevel,
        section: String,
        event: String,
        error: Throwable? = null,
        fields: Array<out Pair<String, Any?>> = emptyArray(),
    ) {
        if (!isEnabled(level)) return
        val message = format(event, fields, error)
        sink.write(level, section, message)
    }

    public fun v(section: String, event: String, vararg fields: Pair<String, Any?>) {
        log(LogLevel.VERBOSE, section, event, error = null, fields = fields)
    }

    public fun d(section: String, event: String, vararg fields: Pair<String, Any?>) {
        log(LogLevel.DEBUG, section, event, error = null, fields = fields)
    }

    public fun i(section: String, event: String, vararg fields: Pair<String, Any?>) {
        log(LogLevel.INFO, section, event, error = null, fields = fields)
    }

    public fun w(section: String, event: String, vararg fields: Pair<String, Any?>) {
        log(LogLevel.WARN, section, event, error = null, fields = fields)
    }

    public fun e(
        section: String,
        event: String,
        error: Throwable? = null,
        vararg fields: Pair<String, Any?>,
    ) {
        log(LogLevel.ERROR, section, event, error, fields)
    }

    /** Явный снимок состояния: `state:<name> ключ=значение …`. */
    public fun state(section: String, name: String, vararg fields: Pair<String, Any?>) {
        log(LogLevel.DEBUG, section, "state:$name", error = null, fields = fields)
    }

    /** Изменение значения: пишет только если новое отличается от предыдущего. */
    public fun <T> transition(section: String, name: String, previous: T?, next: T) {
        if (previous == next) return
        log(
            LogLevel.DEBUG,
            section,
            "transition:$name",
            error = null,
            fields = arrayOf("from" to previous, "to" to next),
        )
    }

    /**
     * Безопасное описание строки: длина и хеш, без содержимого.
     * Хеш стабилен внутри процесса — по нему видно, что пакеты разные/совпадают.
     */
    public fun fingerprint(value: String?): String =
        if (value == null) "null" else "chars=${value.length},hash=${value.hashCode()}"

    /** Длина строки — для мест, где хеш избыточен. */
    public fun length(value: String?): String = "chars=${value?.length ?: -1}"

    private fun format(
        event: String,
        fields: Array<out Pair<String, Any?>>,
        error: Throwable?,
    ): String {
        val raw = buildString(96) {
            append(event)
            fields.forEach { (key, value) ->
                append(' ').append(key).append('=')
                append(formatValue(value))
            }
            if (error != null) {
                append(" error=").append(error::class.simpleName)
                val message = error.message
                if (!message.isNullOrBlank()) append(": ").append(sanitize(message))
            }
        }
        // Приёмники (Ktor-логгер, сторонние сообщения) могут принести переводы
        // строк: журнал обязан оставаться построчным, иначе grep по нему врёт.
        val single = sanitize(raw)
        return if (single.length <= MAX_MESSAGE_LENGTH) single else single.take(MAX_MESSAGE_LENGTH) + "…"
    }

    private fun formatValue(value: Any?): String = when (value) {
        null -> "null"
        is String -> "'" + truncate(sanitize(value)) + "'"
        is Throwable -> value::class.simpleName ?: "Throwable"
        else -> truncate(sanitize(value.toString()))
    }

    // Обрезка помечается «…»: иначе по логу не понять, что значение усечено.
    private fun truncate(text: String): String =
        if (text.length <= MAX_VALUE_LENGTH) text else text.take(MAX_VALUE_LENGTH - 1) + "…" 

    private fun sanitize(text: String): String =
        text.replace('\n', ' ').replace('\r', ' ')
}
