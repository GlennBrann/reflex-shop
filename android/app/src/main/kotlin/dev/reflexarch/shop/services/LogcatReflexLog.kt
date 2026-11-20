package dev.reflexarch.shop.services

import android.os.Build
import android.os.Trace
import android.util.Log
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.LogLevel
import dev.reflexarch.shop.core.ReflexLog

/**
 * Core's [ReflexLog] on Android: Logcat for logs, and system trace sections for effects.
 *
 *   Filter:  `make android-logs` (every ReflexShop tag), or the Logcat window
 *            in Android Studio with  tag:ReflexShop
 *   Trace:   record a trace in Android Studio's profiler or Perfetto; each Effect shows
 *            up as a named async section, like os_signpost on iOS.
 *
 * Logcat has no privacy redaction, so [includePayloads] is true only in debug builds.
 */
class LogcatReflexLog(override val includePayloads: Boolean) : ReflexLog {
    override fun log(category: LogCategory, level: LogLevel, message: () -> String) {
        val priority = when (level) {
            LogLevel.Debug -> Log.DEBUG
            LogLevel.Info -> Log.INFO
            LogLevel.Notice -> Log.WARN // Logcat has no "notice"; WARN keeps it visible
            LogLevel.Error -> Log.ERROR
        }
        Log.println(priority, "ReflexShop/$category", message())
    }

    override fun beginSection(name: String, cookie: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Trace.beginAsyncSection(name.take(MAX_NAME), cookie)
    }

    override fun endSection(name: String, cookie: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Trace.endAsyncSection(name.take(MAX_NAME), cookie)
    }

    private companion object {
        const val MAX_NAME = 127 // the system trace's limit for section names
    }
}
