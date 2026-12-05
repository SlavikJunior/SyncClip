package io.github.slavikjunior.syncclip.core.platform

/**
 * Системное уведомление о событии безопасности (новое устройство, неудачная
 * попытка мастер-пароля).
 *
 * Решение «показывать или нет» принимает платформа-потребитель по настройкам
 * пользователя; этот контракт только отображает. [vibrate] на Desktop
 * игнорируется, но остаётся в подписи ради единого контракта с мобильными
 * реализациями.
 */
public interface SecurityNotifier {

    public fun notify(title: String, body: String, sound: Boolean, vibrate: Boolean)
}

/** Платформа/сборка без системных уведомлений. */
public object NoopSecurityNotifier : SecurityNotifier {

    override fun notify(title: String, body: String, sound: Boolean, vibrate: Boolean) = Unit
}
