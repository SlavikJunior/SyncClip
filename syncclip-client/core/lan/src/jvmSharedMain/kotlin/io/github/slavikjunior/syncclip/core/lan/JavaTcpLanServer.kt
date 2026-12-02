package io.github.slavikjunior.syncclip.core.lan

import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * TCP-сервер на `java.net.ServerSocket` (Desktop и Android).
 *
 * Порт выбирает ОС (`bind(0)`) — фиксированный порт конфликтовал бы с уже
 * запущенным клиентом, а mDNS всё равно публикует фактический.
 *
 * @param serverSocketFactory подменяется в тестах: сбойный `accept` не должен
 *   останавливать приём навсегда.
 */
internal class JavaTcpLanServer(
    private val serverSocketFactory: () -> ServerSocket = { ServerSocket() },
) : LanServer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null

    // Живые клиентские соединения: stop() обязан их закрыть, иначе обработчик
    // висит на чтении до собственного таймаута, а дескрипторы не освобождаются.
    private val clients = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    override suspend fun start(handle: suspend (LanRawStream) -> Unit): Int =
        withContext(Dispatchers.IO) {
            stopInternal()
            val server = serverSocketFactory().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
            serverSocket = server
            AppLog.i("LanServer", "listening", "port" to server.localPort)
            acceptJob = scope.launch {
                while (isActive) {
                    val client = try {
                        server.accept()
                    } catch (_: IOException) {
                        // Сбой отдельного accept (EMFILE, сброс соединения на
                        // уровне ОС) не должен навсегда выключать LAN-приём:
                        // иначе mDNS продолжит анонсировать «живой» порт.
                        if (server.isClosed) {
                            AppLog.d("LanServer", "accept loop ended: socket closed")
                            break
                        }
                        AppLog.w("LanServer", "accept failed, retrying", "delayMs" to ACCEPT_RETRY_DELAY_MILLIS)
                        delay(ACCEPT_RETRY_DELAY_MILLIS)
                        continue
                    }
                    // Соединение — отдельный ребёнок SupervisorJob: падение
                    // обработчика одного пира не должно отменять acceptJob.
                    clients.add(client)
                    AppLog.d(
                        "LanServer",
                        "connection accepted",
                        "remote" to client.remoteSocketAddress?.toString(),
                        "clients" to clients.size,
                    )
                    scope.launch {
                        // `getInputStream()` бросает, если пир закрыл связь сразу
                        // после accept (сканирование портов): сокет закрываем,
                        // иначе теряется дескриптор.
                        val stream = try {
                            JavaLanRawStream(client)
                        } catch (_: Exception) {
                            AppLog.w("LanServer", "stream open failed, closing socket")
                            ignoreFailure("JavaTcpLanServer.accept") { client.close() }
                            clients.remove(client)
                            return@launch
                        }
                        try {
                            handle(stream)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            // Ошибка обработчика одного пира не должна уходить в
                            // scope без обработчика: это UncaughtException → краш
                            // процесса на Android.
                            FailureLog.report("JavaTcpLanServer.handle", error)
                        } finally {
                            clients.remove(client)
                            stream.close()
                            AppLog.d("LanServer", "connection closed", "clients" to clients.size)
                        }
                    }
                }
            }
            server.localPort
        }

    override suspend fun stop() {
        withContext(Dispatchers.IO) { stopInternal() }
    }

    private fun stopInternal() {
        if (serverSocket != null) {
            AppLog.i("LanServer", "stop", "clients" to clients.size)
        }
        acceptJob?.cancel()
        acceptJob = null
        // Сначала закрываем клиентов: их обработчики должны завершиться, а не
        // ждать таймаута чтения.
        clients.forEach { client -> ignoreFailure("JavaTcpLanServer.client") { client.close() } }
        clients.clear()
        ignoreFailure("JavaTcpLanServer.stop") { serverSocket?.close() }
        serverSocket = null
    }

    private companion object {
        const val ACCEPT_RETRY_DELAY_MILLIS = 50L
    }
}
