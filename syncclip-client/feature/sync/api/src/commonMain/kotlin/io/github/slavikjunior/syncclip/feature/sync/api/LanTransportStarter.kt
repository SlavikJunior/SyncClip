package io.github.slavikjunior.syncclip.feature.sync.api

/**
 * Публичный вход в LAN-транспорт (INV-27).
 *
 * Запускается composition root на время сессии: поднимает TCP-сервер, NSD-анонс
 * и параллельную отправку пирам с fallback на сервер.
 */
public interface LanTransportStarter {

    public suspend fun run()

    /**
     * Сколько устройств аккаунта видно в локальной сети прямо сейчас.
     *
     * Экран синхронизации показывает это число вместо размера каталога
     * устройств: иначе «N устройств в LAN» означало бы «в аккаунте N устройств»
     * и вводило в заблуждение.
     */
    public val lanPeerCount: kotlinx.coroutines.flow.StateFlow<Int>
}
