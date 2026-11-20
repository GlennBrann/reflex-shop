package dev.reflexarch.shop.services

import android.util.AtomicFile
import dev.reflexarch.shop.core.CartLine
import dev.reflexarch.shop.core.CartPersistence
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.ReflexJson
import dev.reflexarch.shop.core.ReflexLog
import dev.reflexarch.shop.core.debug
import dev.reflexarch.shop.core.error
import dev.reflexarch.shop.core.notice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.FileNotFoundException

/**
 * Saves the cart as JSON in the app's private files, so it survives relaunches.
 *
 * [AtomicFile] writes to a side file and swaps it in, so a crash mid-write can't leave a
 * half-written cart. Saves run on Dispatchers.IO; CartStore already keeps them in order.
 *
 * Why not Jetpack DataStore? It's the usual choice, but it only reads asynchronously.
 * Core loads the cart synchronously at launch (like iOS), and DataStore would force
 * `runBlocking` at startup or a different restore flow from iOS.
 */
class FileCartPersistence(directory: File, private val log: ReflexLog) : CartPersistence {
    private val file = AtomicFile(File(directory, "cart.json"))
    private val serializer = ListSerializer(CartLine.serializer())

    override fun load(): List<CartLine> = try {
        ReflexJson.decodeFromString(serializer, file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        emptyList() // first launch: nothing saved yet
    } catch (e: Exception) {
        // A corrupt or outdated file shouldn't stop the app. Start with an empty cart.
        log.error(LogCategory.Persistence) { "Couldn't read saved cart: $e" }
        emptyList()
    }

    override suspend fun save(lines: List<CartLine>) = withContext(Dispatchers.IO) {
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite() // can itself fail, e.g. on a full disk
            stream.write(ReflexJson.encodeToString(serializer, lines).encodeToByteArray())
            file.finishWrite(stream)
            log.debug(LogCategory.Persistence) { "Saved cart (${lines.size} lines)" }
        } catch (e: java.io.IOException) {
            stream?.let(file::failWrite)
            log.error(LogCategory.Persistence) { "Couldn't save cart: $e" }
        }
    }

    /** Used by the debug-only `reset_state` launch option. */
    fun deleteSavedCart() {
        file.delete()
        log.notice(LogCategory.Persistence) { "Deleted saved cart (reset_state)" }
    }
}
