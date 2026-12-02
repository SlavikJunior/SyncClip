package io.github.slavikjunior.syncclip.app.desktop

import com.github.kwhat.jnativehook.GlobalScreen
import com.github.kwhat.jnativehook.keyboard.NativeKeyAdapter
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure

/**
 * Глобальный хоткей через JNativeHook.
 *
 * JVM не умеет слушать клавиатуру вне окна без нативной библиотеки; JNativeHook
 * — минимальное решение для Windows/macOS/Linux. На macOS требуется разрешение
 * «Мониторинг ввода»/Accessibility: без него `start()` вернёт `false`, а трей и
 * остальное приложение продолжат работать.
 */
internal class GlobalHotkey(
    private val onTrigger: () -> Unit,
) {

    private var listener: NativeKeyListener? = null
    private var registered = false

    fun start(): Boolean {
        if (registered) {
            AppLog.d("Hotkey", "start ignored: already registered")
            return true
        }
        return runCatching {
            GlobalScreen.registerNativeHook()
            val keyListener = object : NativeKeyAdapter() {
                override fun nativeKeyPressed(event: NativeKeyEvent) {
                    if (HotkeyMatcher.isOpenHistory(event.modifiers, event.keyCode)) {
                        AppLog.i("Hotkey", "hotkey pressed")
                        onTrigger()
                    }
                }
            }
            GlobalScreen.addNativeKeyListener(keyListener)
            listener = keyListener
            registered = true
            AppLog.i("Hotkey", "global hotkey registered")
            true
        }.getOrElse { error ->
            // На macOS без Accessibility хоткей молча не работает — без этой
            // записи «хоткей не открывает историю» неотличим от сбоя UI.
            AppLog.w("Hotkey", "registration failed", "type" to error::class.simpleName, "message" to error.message)
            false
        }
    }

    fun stop() {
        if (registered) AppLog.i("Hotkey", "stopping")
        listener?.let { GlobalScreen.removeNativeKeyListener(it) }
        listener = null
        if (registered) {
            ignoreFailure("GlobalHotkey.stop") { GlobalScreen.unregisterNativeHook() }
            registered = false
        }
    }
}
