package dev.reflexarch.shop.cli

import java.io.IOException
import java.io.PrintStream
import java.net.Socket

/** Minimal blocking TCP client: stdin line → socket, socket line → stdout. */
internal object SocketClient {
    fun run(port: Int, out: PrintStream): Int {
        val socket = try {
            Socket("127.0.0.1", port)
        } catch (_: IOException) {
            return fail(
                "Could not connect to 127.0.0.1:$port. Is the app running (Debug build)?\n" +
                    "  iOS simulator: --connect 9876.  Android emulator: run `adb forward tcp:9877 tcp:9876`, then --connect 9877.",
            )
        }
        socket.use {
            val replies = it.getInputStream().bufferedReader(Charsets.UTF_8)
            val requests = it.getOutputStream().bufferedWriter(Charsets.UTF_8)
            val stdin = System.`in`.bufferedReader(Charsets.UTF_8)
            while (true) {
                val line = stdin.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed == "exit" || trimmed == "quit") break
                requests.write(line)
                requests.write("\n")
                requests.flush()
                val reply = replies.readLine() ?: return fail("connection closed by app")
                out.println(reply)
            }
        }
        return 0
    }

    private fun fail(message: String): Int {
        System.err.println("reflex: $message")
        return 1
    }
}
