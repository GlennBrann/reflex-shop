package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.ReflexLog
import dev.reflexarch.shop.core.error
import dev.reflexarch.shop.core.info
import dev.reflexarch.shop.core.notice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * A tiny localhost TCP server that exposes the Introspector of a *real, running* app. It
 * talks to the exact same ViewModels the screens are bound to.
 *
 * The Android app only starts it from `src/debug`, so it isn't compiled into release
 * builds at all. Protocol: newline-delimited commands in, one line of JSON out each.
 *
 * Several clients may connect, but commands run one at a time, each on the ViewModels'
 * thread ([vmDispatcher], the main thread in the app).
 */
class DebugServer(
    private val introspector: Introspector,
    private val vmDispatcher: CoroutineDispatcher,
    private val port: Int = DEFAULT_PORT,
    private val log: ReflexLog = ReflexLog.None,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val oneCommandAtATime = Mutex()

    /** The port actually bound (useful when [port] is 0 in tests). */
    val boundPort: Int get() = serverSocket?.localPort ?: -1

    /** Binds immediately; accepts on [ioScope], which should use Dispatchers.IO. */
    fun start(ioScope: CoroutineScope) {
        val socket = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        log.notice(LogCategory.Introspection) { "Debug server listening on 127.0.0.1:${socket.localPort}" }
        acceptJob = ioScope.launch {
            while (isActive) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    if (!socket.isClosed) log.error(LogCategory.Introspection) { "Debug server failed: $e" }
                    break
                }
                launch { serve(client) }
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        serverSocket?.close()
        serverSocket = null
    }

    private suspend fun serve(client: Socket) {
        log.info(LogCategory.Introspection) { "CLI connected" }
        try {
            client.use {
                val writer = it.getOutputStream().bufferedWriter(Charsets.UTF_8)
                for (line in completeLines(it.getInputStream().reader(Charsets.UTF_8))) {
                    val response = oneCommandAtATime.withLock {
                        withContext(vmDispatcher) { introspector.handle(line) }
                    }
                    writer.write(response)
                    writer.write("\n")
                    writer.flush()
                }
            }
            log.info(LogCategory.Introspection) { "CLI disconnected" }
        } catch (e: IOException) {
            log.info(LogCategory.Introspection) { "CLI connection closed: ${e.message}" }
        }
    }

    companion object {
        const val DEFAULT_PORT = 9876

        /**
         * The lines that END with "\n", one at a time, as they arrive. Text after the last
         * newline when the client disconnects is dropped, never run: a client that dies
         * mid-command must not trigger half of what it meant. (`BufferedReader.readLine`
         * would return that tail, so it isn't used here.) Matches the iOS DebugServer.
         */
        internal fun completeLines(reader: java.io.Reader): Sequence<String> = sequence {
            val pending = StringBuilder()
            val chunk = CharArray(4096)
            while (true) {
                val count = reader.read(chunk)
                if (count < 0) return@sequence // disconnected: drop any unterminated tail
                pending.append(chunk, 0, count)
                var newline = pending.indexOf("\n")
                while (newline >= 0) {
                    yield(pending.substring(0, newline))
                    pending.deleteRange(0, newline + 1)
                    newline = pending.indexOf("\n")
                }
            }
        }
    }
}
