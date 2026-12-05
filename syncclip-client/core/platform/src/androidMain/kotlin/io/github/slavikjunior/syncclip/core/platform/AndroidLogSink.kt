package io.github.slavikjunior.syncclip.core.platform

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android-приёмник: каждая запись уходит в Logcat (тег `SyncClip`) и в файл.
 *
 * Файл нужен потому, что Logcat — кольцевой буфер: после часа работы и десятка
 * реконнектов ранние события вытесняются. Файл лежит в
 * `getExternalFilesDir(null)/logs` — его можно забрать `adb pull` без root.
 *
 * Ротация по размеру: `syncclip.log` → `syncclip.1.log` … до [maxFiles].
 * Потокобезопасность — общий `lock`, запись идёт с немедленным flush, чтобы
 * после падения процесса хвост лога был на диске.
 */
public class AndroidLogSink(
    context: Context,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
) : LogSink {

    private val lock = Any()
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val startedUptime = SystemClock.elapsedRealtime()
    private val directory: File? = logDirectory(context)
    private var writer: BufferedWriter? = null
    private var currentFile: File? = directory?.let { File(it, FILE_NAME) }
    private var writtenBytes: Long = currentFile?.length() ?: 0L

    init {
        directory?.mkdirs()
    }

    override fun write(level: LogLevel, section: String, message: String) {
        Log.println(level.toPriority(), AppLog.TAG, "$section: $message")
        val line = formatLine(level, section, message)
        synchronized(lock) {
            appendLocked(line)
        }
    }

    private fun formatLine(level: LogLevel, section: String, message: String): String {
        val wallClock = timeFormat.format(Date())
        val uptimeSeconds = (SystemClock.elapsedRealtime() - startedUptime) / 1000.0
        return "$wallClock +${"%.3f".format(Locale.US, uptimeSeconds)}s " +
            "${level.letter}/$section: $message\n"
    }

    private fun appendLocked(line: String) {
        val bytes = line.toByteArray().size.toLong()
        if (writtenBytes + bytes > maxFileBytes) {
            rotateLocked()
        }
        val target = currentFile ?: return
        val sink = writer ?: runCatching {
            BufferedWriter(FileWriter(target, true)).also { writer = it }
        }.getOrElse { error ->
            // Файл недоступен (например, внешнее хранилище отмонтировано):
            // Logcat уже получил запись, писать больше некуда — не падаем.
            // Логируем напрямую через android.util.Log: AppLog вызвал бы этот
            // же приёмник и ушёл в рекурсию.
            Log.e(AppLog.TAG, "AndroidLogSink: open failed ${target.path}", error)
            return
        }
        runCatching {
            sink.append(line)
            sink.flush()
            writtenBytes += bytes
        }.onFailure { error ->
            Log.e(AppLog.TAG, "AndroidLogSink: write failed ${target.path}", error)
            closeWriterLocked()
        }
    }

    private fun rotateLocked() {
        closeWriterLocked()
        val dir = directory ?: return
        // Удаляем самый старый файл и сдвигаем нумерацию: 2→3, 1→2, 0→1.
        File(dir, rotatedName(maxFiles - 1)).delete()
        for (index in maxFiles - 2 downTo 0) {
            val from = if (index == 0) File(dir, FILE_NAME) else File(dir, rotatedName(index))
            if (from.exists()) {
                from.renameTo(File(dir, rotatedName(index + 1)))
            }
        }
        currentFile = File(dir, FILE_NAME)
        writtenBytes = 0L
    }

    private fun closeWriterLocked() {
        val current = writer ?: return
        writer = null
        runCatching { current.flush() }.onFailure { error ->
            Log.w(AppLog.TAG, "AndroidLogSink: flush failed", error)
        }
        runCatching { current.close() }.onFailure { error ->
            Log.w(AppLog.TAG, "AndroidLogSink: close failed", error)
        }
    }

    private fun rotatedName(index: Int): String = "syncclip.$index.log"

    private fun LogLevel.toPriority(): Int = when (this) {
        LogLevel.VERBOSE -> Log.VERBOSE
        LogLevel.DEBUG -> Log.DEBUG
        LogLevel.INFO -> Log.INFO
        LogLevel.WARN -> Log.WARN
        LogLevel.ERROR -> Log.ERROR
        // OFF не пропускается фильтром AppLog, поэтому сюда не попадает.
        LogLevel.OFF -> Log.VERBOSE
    }

    public companion object {

        public const val FILE_NAME: String = "syncclip.log"

        private const val DEFAULT_MAX_FILE_BYTES: Long = 4L * 1024L * 1024L
        private const val DEFAULT_MAX_FILES: Int = 4

        /** Каталог файловых логов: внешний app-specific (pull без root) или внутренний. */
        public fun logDirectory(context: Context): File? {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "logs")
        }
    }
}
