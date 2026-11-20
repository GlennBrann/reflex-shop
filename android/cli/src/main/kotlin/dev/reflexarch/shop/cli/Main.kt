package dev.reflexarch.shop.cli

import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.LogLevel
import dev.reflexarch.shop.core.ReflexLog
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.fixtureDependencies
import dev.reflexarch.shop.introspection.DebugServer
import dev.reflexarch.shop.introspection.Introspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.util.concurrent.Executors
import kotlin.system.exitProcess

// MARK: - The CLI (Pillar 4)
//
// Two transports, one protocol, and the same flags as the Swift CLI:
//
//   reflex [--catalog standard|empty|failing|flaky] [--pretty] [--verbose]
//       HEADLESS. Builds the real AppRoot in this process with fixture services and reads
//       commands from stdin. No emulator, no Android SDK, no Compose.
//
//   reflex --connect [port]
//       REAL BUILD. Forwards the same commands to the debug socket inside the running app.
//       For the Android emulator: `adb forward tcp:9877 tcp:9876`, then `--connect 9877`.
//
// Commands:  ls | do <action> [json] | tree | help
// Deliberately boring output: one JSON line per command, no colours, no spinners.

private const val USAGE = """usage:
  reflex [--catalog standard|empty|failing|flaky] [--pretty] [--verbose]   headless core with fixtures
  reflex --connect [port]                                                  drive the running app (default 9876)

then type commands on stdin:
  ls                      what's on screen, its state, and what you can do
  do <action> [json]      e.g.  do selectProduct {"id":"tee"}
  tree                    every node from the root to the focused screen"""

fun main(args: Array<String>) {
    // stdout is the protocol: always UTF-8 (so "×" and "—" survive any locale), one line
    // per response, flushed immediately so a program reading the pipe never waits.
    val out = PrintStream(FileOutputStream(FileDescriptor.out), true, Charsets.UTF_8)

    fun valueAfter(flag: String): String? = args.indexOf(flag).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }

    if ("--help" in args || "-h" in args) {
        out.println(USAGE)
        exitProcess(0)
    }

    if ("--connect" in args) {
        val port = valueAfter("--connect")?.toIntOrNull() ?: DebugServer.DEFAULT_PORT
        exitProcess(SocketClient.run(port, out))
    }

    val scenario = valueAfter("--catalog")?.let(FixtureCatalog.Scenario::parse) ?: FixtureCatalog.Scenario.STANDARD
    val pretty = "--pretty" in args
    val log = if ("--verbose" in args) StderrLog else ReflexLog.None

    // All ViewModel state lives on ONE thread, the CLI's stand-in for Android's main thread.
    val vmThread = Executors.newSingleThreadExecutor { Thread(it, "reflex-main").apply { isDaemon = true } }
        .asCoroutineDispatcher()

    runBlocking(vmThread) {
        val app = AppRoot(fixtureDependencies(scenario, log = log), this)
        val introspector = Introspector.forApp(app)
        app.runtime.tracker.awaitIdle() // let the initial product fetch finish

        val stdin = System.`in`.bufferedReader(Charsets.UTF_8)
        while (true) {
            // Read off the ViewModel thread so in-flight effects can keep running meanwhile.
            val line = withContext(Dispatchers.IO) { stdin.readLine() } ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed == "exit" || trimmed == "quit") break
            out.println(introspector.handle(line, pretty))
        }
        coroutineContext.cancelChildren()
    }
    vmThread.close()
}

/** `--verbose`: logs go to stderr, never stdout, which belongs to the protocol. */
private object StderrLog : ReflexLog {
    override val includePayloads = true

    override fun log(category: LogCategory, level: LogLevel, message: () -> String) {
        System.err.println("[ReflexShop/$category] ${level.name.uppercase()} ${message()}")
    }
}
