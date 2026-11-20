package dev.reflexarch.shop.core

/**
 * Core's logging and tracing, as an interface.
 *
 * Core can't call `android.util.Log` or `android.os.Trace` (it must run on a plain JVM),
 * so it declares what it needs and the outside world provides it, exactly like the
 * other services:
 *
 *   Android app → LogcatReflexLog: Logcat (tag "ReflexShop/<Category>") + Perfetto sections
 *   CLI         → stderr, only with --verbose (stdout is the protocol)
 *   tests       → ReflexLog.None, or a recording log
 *
 * This is the Kotlin twin of iOS's `Log` enum around `os.Logger`.
 */
interface ReflexLog {
    /**
     * Whether messages may include user data (action arguments, state JSON).
     *
     * Logcat has no privacy redaction like `os.Logger`'s `.private`, so the Android app
     * sets this only in debug builds. Case names and ids are always fine to log.
     */
    val includePayloads: Boolean

    /** [message] is only evaluated if this log will actually record it. */
    fun log(category: LogCategory, level: LogLevel, message: () -> String)

    /** Start a timed section (an Effect). Shows up in Perfetto / the Android Studio profiler. */
    fun beginSection(name: String, cookie: Int) {}

    fun endSection(name: String, cookie: Int) {}

    companion object {
        /** Logs nothing. */
        val None: ReflexLog = object : ReflexLog {
            override val includePayloads = false
            override fun log(category: LogCategory, level: LogLevel, message: () -> String) = Unit
        }
    }
}

/** One category per area, so logs can be filtered (e.g. `adb logcat -s ReflexShop/Cart`). */
enum class LogCategory { ViewModel, Navigation, Cart, Persistence, Network, Introspection }

/**
 *   Debug   chatty detail (messages, state)
 *   Info    the story of a session (actions, navigation, requests)
 *   Notice  noteworthy events (server started, order placed)
 *   Error   something failed and the user may notice
 */
enum class LogLevel { Debug, Info, Notice, Error }

fun ReflexLog.debug(category: LogCategory, message: () -> String) = log(category, LogLevel.Debug, message)
fun ReflexLog.info(category: LogCategory, message: () -> String) = log(category, LogLevel.Info, message)
fun ReflexLog.notice(category: LogCategory, message: () -> String) = log(category, LogLevel.Notice, message)
fun ReflexLog.error(category: LogCategory, message: () -> String) = log(category, LogLevel.Error, message)
