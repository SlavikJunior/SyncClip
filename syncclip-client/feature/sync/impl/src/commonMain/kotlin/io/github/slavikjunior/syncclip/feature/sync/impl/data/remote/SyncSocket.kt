package io.github.slavikjunior.syncclip.feature.sync.impl.data.remote

import kotlinx.coroutines.flow.Flow

/** Текстовый канал до сервера. Транспорт не знает, Ktor это или фейк в тесте. */
internal interface SyncSocket {

    suspend fun send(text: String)

    /** Входящие кадры после рукопожатия (включая initial pending). */
    fun incoming(): Flow<String>

    suspend fun close()

    /**
     * Код и причина закрытия со стороны сервера.
     *
     * Без них в журнале видно только «соединение закрылось», но не видно, кто
     * и почему: 1000 — штатное завершение, 1006 — обрыв транспорта/прокси,
     * 1008 — отказ по политике. Фейки возвращают `null`.
     */
    suspend fun closeDescription(): String? = null
}
