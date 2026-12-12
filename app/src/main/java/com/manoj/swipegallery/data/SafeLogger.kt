package com.manoj.swipegallery.data

import android.os.Build
import android.util.Log

/**
 * Privacy-conscious structured logger for SwipeGallery.
 * Never logs photo filenames, display names, content URIs, MediaStore IDs,
 * file paths, album names, or raw exception messages that may embed user paths/URIs.
 */
object SafeLogger {

    private const val TAG = "SwipeGallery"

    enum class Level {
        INFO,
        WARN,
        ERROR
    }

    interface LogSink {
        fun log(level: Level, tag: String, message: String)
    }

    private object AndroidLogSink : LogSink {
        override fun log(level: Level, tag: String, message: String) {
            when (level) {
                Level.INFO -> Log.i(tag, message)
                Level.WARN -> Log.w(tag, message)
                Level.ERROR -> Log.e(tag, message)
            }
        }
    }

    @Volatile
    private var sink: LogSink = AndroidLogSink

    private val forbiddenKeys = setOf(
        "uri",
        "contenturi",
        "displayname",
        "filename",
        "name",
        "path",
        "filepath",
        "photoid",
        "photoids",
        "targetids",
        "bucketid",
        "bucketids",
        "albumname",
        "datetaken",
        "timestamp",
        "thumbnail"
    )

    private val uriRegex = Regex("(content|file)://\\S+", RegexOption.IGNORE_CASE)
    private val pathRegex = Regex("(?:/[\\w.\\-]+){2,}")

    fun info(event: String, details: Map<String, Any?> = emptyMap()) {
        emit(Level.INFO, event, details)
    }

    fun warn(event: String, details: Map<String, Any?> = emptyMap()) {
        emit(Level.WARN, event, details)
    }

    fun error(event: String, details: Map<String, Any?> = emptyMap()) {
        emit(Level.ERROR, event, details)
    }

    internal fun setSinkForTesting(testSink: LogSink?) {
        sink = testSink ?: AndroidLogSink
    }

    private fun emit(level: Level, event: String, details: Map<String, Any?>) {
        val formatted = formatEvent(event, details)
        runCatching {
            sink.log(level, TAG, formatted)
        }
    }

    internal fun formatEvent(event: String, details: Map<String, Any?>): String {
        val safeEvent = sanitizeString(event)
        val builder = StringBuilder("event=").append(safeEvent)
            .append(" sdk=").append(Build.VERSION.SDK_INT)

        for ((rawKey, rawValue) in details) {
            val normalizedKey = rawKey.trim().lowercase()
            if (normalizedKey.isEmpty()) continue
            builder.append(' ').append(rawKey.trim()).append('=')
            if (normalizedKey in forbiddenKeys) {
                builder.append("[REDACTED]")
            } else {
                builder.append(sanitizeValue(rawValue))
            }
        }
        return builder.toString()
    }

    private fun sanitizeValue(value: Any?): String = when (value) {
        null -> "null"
        is Throwable -> value::class.java.simpleName.ifEmpty { "Throwable" }
        is Number, is Boolean -> value.toString()
        else -> sanitizeString(value.toString())
    }

    private fun sanitizeString(raw: String): String {
        val withoutUri = uriRegex.replace(raw, "[REDACTED_URI]")
        return pathRegex.replace(withoutUri, "[REDACTED_PATH]")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
    }
}
