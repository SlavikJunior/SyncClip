package io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncPacket
import kotlinx.coroutines.flow.Flow

internal interface ClipboardPacketSource {
    /**
     * Пакеты, ожидающие отправки.
     *
     * Поток доставляет всё, что было скопировано до подписки: транспорт может
     * подключаться позже (старт приложения, переподключение). Поэтому у потока
     * ровно один потребитель — транспорт, который раскладывает пакеты по
     * каналам доставки.
     */
    fun outgoingPackets(): Flow<SyncPacket>
}
