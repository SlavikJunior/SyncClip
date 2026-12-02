package io.github.slavikjunior.syncclip.core.lan

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.posix.EINTR
import platform.posix.SO_RCVTIMEO
import platform.posix.SOL_SOCKET
import platform.posix.close
import platform.posix.errno
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.timeval

/** POSIX-сокет в терминах [LanRawStream]. */
@OptIn(ExperimentalForeignApi::class)
internal class IosPosixLanRawStream(
    private val descriptor: Int,
) : LanRawStream {

    override suspend fun readFully(size: Int): ByteArray? = withContext(Dispatchers.Default) {
        val buffer = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val read = buffer.usePinned { pinned ->
                recv(descriptor, pinned.addressOf(offset), (size - offset).toULong(), 0)
            }
            if (read < 0) {
                // Прерванный сигналом вызов — не конец связи: повторяем, иначе
                // кадр «теряется» без причины. Остальные ошибки (в том числе
                // SO_RCVTIMEO/EAGAIN) означают, что данных уже не будет.
                if (errno == EINTR) continue
                return@withContext null
            }
            // 0 — пир закрыл соединение до конца кадра.
            if (read == 0L) return@withContext null
            offset += read.toInt()
        }
        buffer
    }

    override suspend fun write(bytes: ByteArray) {
        withContext(Dispatchers.Default) {
            var offset = 0
            bytes.usePinned { pinned ->
                while (offset < bytes.size) {
                    val written = send(
                        descriptor,
                        pinned.addressOf(offset),
                        (bytes.size - offset).toULong(),
                        0,
                    )
                    if (written <= 0L) {
                        if (written < 0L && errno == EINTR) continue
                        // Короткая/нулевая запись без ошибки не должна
                        // обрывать кадр молча: пир получил бы половину JSON и
                        // ждал остаток до таймаута.
                        error("LAN send failed (errno=${errno})")
                    }
                    offset += written.toInt()
                }
            }
        }
    }

    override suspend fun setReadTimeout(millis: Long) {
        withContext(Dispatchers.Default) {
            memScoped {
                val timeout = alloc<timeval>()
                timeout.tv_sec = millis / 1_000
                timeout.tv_usec = ((millis % 1_000) * 1_000).toInt()
                setsockopt(
                    descriptor,
                    SOL_SOCKET,
                    SO_RCVTIMEO,
                    timeout.ptr,
                    sizeOf<timeval>().toUInt(),
                )
            }
        }
    }

    override suspend fun close() {
        close(descriptor)
    }
}
