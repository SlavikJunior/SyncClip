package io.github.slavikjunior.syncclip.shared.network

/**
 * Точка вывода сетевой диагностики `shared:network`.
 *
 * Модуль не зависит от `:core:platform` (направление зависимостей не должно
 * разворачиваться), поэтому приложение при старте подменяет [writer] на
 * `AppLog`, чтобы HTTP-события попадали в общий файл логов. Без подмены
 * сообщения идут в консоль — их всё равно видно в logcat под тегом
 * `System.out`.
 *
 * Тела запросов и ответов сюда не попадают (SEC-06): только метод, путь,
 * статус и длительность.
 */
public object NetworkLog {

    /** Куда писать; `null` — стандартный поток вывода. */
    public var writer: ((String) -> Unit)? = null

    internal fun write(message: String) {
        val target = writer
        if (target == null) {
            println("SyncClip HTTP: $message")
        } else {
            target(message)
        }
    }
}
