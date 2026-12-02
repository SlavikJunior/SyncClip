package io.github.slavikjunior.syncclip.core.platform

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.posix.FILE
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.fputs
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.rewind

/**
 * iOS-приёмник: `print` (виден в консоли Xcode и Console.app) + файл в
 * `Documents/logs`. Файл доступен через Xcode → Devices → Download Container,
 * а на симуляторе — прямо в каталоге приложения.
 *
 * Запись через POSIX `fopen/fputs/fflush`: минимум платформенных зависимостей,
 * без cinterop-обёрток Foundation для ввода-вывода. Ротация — по размеру.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosLogSink(
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
) : LogSink {

    private val lock = NSLock()
    private val directory: String = logDirectory()
    private val timeFormatter = NSDateFormatter().apply { dateFormat = "HH:mm:ss.SSS" }
    private var stream: CPointer<FILE>? = null
    private var currentFile: String = "$directory/$FILE_NAME"
    private var writtenBytes: Long = 0

    init {
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = directory,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    override fun write(level: LogLevel, section: String, message: String) {
        val line = "${timeFormatter.stringFromDate(NSDate())} ${level.letter}/$section: $message"
        println(line)
        lock.lock()
        try {
            appendLocked("$line\n")
        } finally {
            lock.unlock()
        }
    }

    private fun appendLocked(line: String) {
        val bytes = line.encodeToByteArray().size.toLong()
        if (writtenBytes + bytes > maxFileBytes) {
            rotateLocked()
        }
        val file = openLocked() ?: return
        fputs(line, file)
        fflush(file)
        writtenBytes += bytes
    }

    private fun openLocked(): CPointer<FILE>? {
        stream?.let { return it }
        val opened = fopen(currentFile, "a") ?: run {
            println("$TAG/IosLogSink: open failed $currentFile")
            return null
        }
        fseek(opened, 0, SEEK_END)
        val size = ftell(opened)
        rewind(opened)
        writtenBytes = if (size > 0) size else 0L
        stream = opened
        return opened
    }

    private fun rotateLocked() {
        stream?.let { fclose(it) }
        stream = null
        val manager = NSFileManager.defaultManager
        manager.removeItemAtPath("$directory/${rotatedName(maxFiles - 1)}", error = null)
        for (index in maxFiles - 2 downTo 0) {
            val from = if (index == 0) currentFile else "$directory/${rotatedName(index)}"
            if (manager.fileExistsAtPath(from)) {
                manager.moveItemAtPath(from, "$directory/${rotatedName(index + 1)}", error = null)
            }
        }
        writtenBytes = 0L
    }

    private fun rotatedName(index: Int): String = "syncclip.$index.log"

    public companion object {

        public const val FILE_NAME: String = "syncclip.log"

        private const val TAG: String = AppLog.TAG
        private const val DEFAULT_MAX_FILE_BYTES: Long = 4L * 1024L * 1024L
        private const val DEFAULT_MAX_FILES: Int = 4

        public fun logDirectory(): String {
            val documents = NSSearchPathForDirectoriesInDomains(
                NSDocumentDirectory,
                NSUserDomainMask,
                true,
            ).firstOrNull() as? String
            val base = documents ?: "."
            return "$base/logs"
        }
    }
}
