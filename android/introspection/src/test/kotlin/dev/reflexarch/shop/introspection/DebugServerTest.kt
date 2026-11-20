package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.fixtures.fixtureDependencies
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// The debug socket under rough use: a client that disconnects mid-command must not break
// the server for the next one. Uses real threads and a real socket on a free port.
class DebugServerTest {
    @Test
    @Timeout(20, unit = TimeUnit.SECONDS)
    fun survivesAClientThatDisconnectsMidCommand() = runBlocking {
        val main = Executors.newSingleThreadExecutor { Thread(it, "fake-main") }.asCoroutineDispatcher()
        val failures = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + main + CoroutineExceptionHandler { _, e -> failures += e })
        try {
            val app = withContext(main) { AppRoot(fixtureDependencies(), scope) }
            withContext(main) { app.runtime.tracker.awaitIdle() }
            val server = DebugServer(Introspector.forApp(app), main, port = 0)
            server.start(CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> failures += e }))

            // Client A: one full command, then a command WITHOUT its newline, then gone.
            // A command only counts once its line ends (like iOS), so the unterminated one
            // must not run, even though it's complete and valid.
            Socket("127.0.0.1", server.boundPort).use { a ->
                a.getOutputStream().write("ls\n".toByteArray())
                val first = a.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
                assertTrue(first.contains("\"screen\":\"ProductList\""), first)
                a.getOutputStream().write("do selectProduct {\"id\":\"tee\"}".toByteArray())
            }

            // Client B: still served normally, and nothing from client A's half-sent line ran.
            Socket("127.0.0.1", server.boundPort).use { b ->
                val replies = b.getInputStream().bufferedReader(Charsets.UTF_8)
                b.getOutputStream().write("ls\n".toByteArray())
                val stillOnList = replies.readLine()
                assertTrue(stillOnList.contains("\"screen\":\"ProductList\""), stillOnList)

                b.getOutputStream().write("do selectProduct {\"id\":\"tee\"}\n".toByteArray())
                val reply = replies.readLine()
                assertTrue(reply.contains("\"screen\":\"ProductDetail\""), reply)
            }

            server.stop()
            assertTrue(failures.isEmpty(), "unexpected failures: $failures")
        } finally {
            scope.cancel()
            main.close()
        }
    }
}
