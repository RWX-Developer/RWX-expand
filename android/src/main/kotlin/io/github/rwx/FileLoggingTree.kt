package io.github.rwx

import android.util.Log
import io.github.rwx.log.RwxLog
import timber.log.Timber
import java.io.Closeable
import java.io.File
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.*

internal class FileLoggingTree(
    private val logFile: File,
    private val minimumPriority: Int = Log.VERBOSE,
    private val clock: Clock = Clock.systemDefaultZone(),
) : Timber.Tree(), Closeable {

    override fun isLoggable(tag: String?, priority: Int): Boolean = priority >= minimumPriority

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        // RWX：按行前缀分流：战斗/性能/全量/启动日志进各自文件，其余写主日志。
        // 原来所有行都堆在 logs/rwx.log 一个文件里，一场长局把战斗与性能行混在一起。
        val entry = formatEntry(priority, tag, message)
        val category = RwxLog.classify(message)
        if (category == RwxLog.MAIN) {
            RwxLog.writeToFile(logFile, entry)
        } else {
            RwxLog.write(category, entry)
        }
    }

    override fun close() {
        // 每个行写都会 flush，这里没有需要关闭的持有资源。
    }

    private fun formatEntry(priority: Int, tag: String?, message: String): String = buildString {
        append(TIMESTAMP_FORMATTER.format(clock.instant().atZone(clock.zone)))
        append(" [")
        append(Thread.currentThread().name)
        append("] ")
        append(priorityName(priority).padEnd(PRIORITY_WIDTH))
        append(' ')
        append(tag ?: DEFAULT_TAG)
        append(" - ")
        append(message)
        append('\n')
    }

    private fun priorityName(priority: Int): String = when (priority) {
        Log.VERBOSE -> "TRACE"
        Log.DEBUG -> "DEBUG"
        Log.INFO -> "INFO"
        Log.WARN -> "WARN"
        Log.ERROR -> "ERROR"
        Log.ASSERT -> "ASSERT"
        else -> priority.toString()
    }

    private companion object {
        const val DEFAULT_TAG: String = "App"
        const val PRIORITY_WIDTH: Int = 5
        val TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
    }
}
