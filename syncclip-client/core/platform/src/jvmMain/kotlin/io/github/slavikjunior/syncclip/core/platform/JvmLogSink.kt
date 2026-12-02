package io.github.slavikjunior.syncclip.core.platform

import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Desktop-приёмник: консоль процесса + файл в пользовательском каталоге логов.
 *
 * macOS: `~/Library/Logs/SyncClip/syncclip.log`, Windows:
 * `%LOCALAPPDATA%\SyncClip\logs\syncclip.log`, остальные: `~/.syncclip/logs`.
 * Консоль видна при запуске из терминала/Gradle, файл переживает перезапуск.
 *
 * Ротация та же, что на Android: не больше [maxFiles] файлов по [maxFileBytes].
 */
public class JvmLogSink(
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
    private val echoToConsole: Boolean = true,
) : LogSink {

    private val lock = Any()
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val directory: File = logDirectory()
    private var writer: BufferedWriter? = null
    private var currentFile: File = File(directory, FILE_NAME)
    private var writtenBytes: Long = currentFile.length()

    init {
        directory.mkdirs()
    }

    override fun write(level: LogLevel, section: String, message: String) {
        val line = "${LocalTime.now().format(timeFormat)} ${level.letter}/$section: $message"
        if (echoToConsole) {
            println(line)
        }
        synchronized(lock) {
            appendLocked("$line\n")
        }
    }

    private fun appendLocked(line: String) {
        val bytes = line.toByteArray().size.toLong()
        if (writtenBytes + bytes > maxFileBytes) {
            rotateLocked()
        }
        val sink = writer ?: runCatching {
            BufferedWriter(FileWriter(currentFile, true)).also { writer = it }
        }.getOrElse { error ->
            // Файл недоступен (нет прав, read-only home) — консоль уже получила
            // запись, падать из-за журнала нельзя.
            System.err.println("$TAG/JvmLogSink: open failed ${currentFile.path}: ${error.message}")
            return
        }
        runCatching {
            sink.append(line)
            sink.flush()
            writtenBytes += bytes
        }.onFailure { error ->
            System.err.println("$TAG/JvmLogSink: write failed ${currentFile.path}: ${error.message}")
            closeWriterLocked()
        }
    }

    private fun rotateLocked() {
        closeWriterLocked()
        File(directory, rotatedName(maxFiles - 1)).delete()
        for (index in maxFiles - 2 downTo 0) {
            val from = if (index == 0) File(directory, FILE_NAME) else File(directory, rotatedName(index))
            if (from.exists()) {
                from.renameTo(File(directory, rotatedName(index + 1)))
            }
        }
        writtenBytes = 0L
    }

    private fun closeWriterLocked() {
        val current = writer ?: return
        writer = null
        runCatching { current.flush() }.onFailure { error ->
            System.err.println("$TAG/JvmLogSink: flush failed: ${error.message}")
        }
        runCatching { current.close() }.onFailure { error ->
            System.err.println("$TAG/JvmLogSink: close failed: ${error.message}")
        }
    }

    private fun rotatedName(index: Int): String = "syncclip.$index.log"

    public companion object {

        public const val FILE_NAME: String = "syncclip.log"

        private const val TAG: String = AppLog.TAG
        private const val DEFAULT_MAX_FILE_BYTES: Long = 4L * 1024L * 1024L
        private const val DEFAULT_MAX_FILES: Int = 4

        /** Каталог файловых логов Desktop-приложения. */
        public fun logDirectory(): File {
            val home = System.getProperty("user.home") ?: "."
            val os = System.getProperty("os.name").orEmpty().lowercase()
            return when {
                os.contains("mac") -> File(home, "Library/Logs/SyncClip")
                os.contains("win") -> {
                    val localAppData = System.getenv("LOCALAPPDATA")
                    if (localAppData.isNullOrBlank()) {
                        File(home, ".syncclip/logs")
                    } else {
                        File(localAppData, "SyncClip/logs")
                    }
                }
                else -> File(home, ".syncclip/logs")
            }
        }
    }
}
