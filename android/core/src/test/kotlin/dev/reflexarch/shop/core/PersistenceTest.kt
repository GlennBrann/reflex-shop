package dev.reflexarch.shop.core

import dev.reflexarch.shop.core.screens.CartViewModel
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.InMemoryCartPersistence
import dev.reflexarch.shop.fixtures.RecordingHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

// The cart survives a relaunch. "Relaunch" = build a new store on the same storage.
// Mirrors ios/ReflexKit/Tests/ReflexCoreTests/PersistenceTests.swift.
class PersistenceTest {
    @Test
    fun cartIsSavedAndRestoredOnNextLaunch() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val disk = InMemoryCartPersistence()

        val firstLaunch = CartStore(disk, runtime)
        firstLaunch.add(FixtureCatalog.PRODUCTS[0], quantity = 2)
        firstLaunch.awaitPendingSave()
        assertEquals(1, disk.savedLines.size)

        val secondLaunch = CartViewModel(CartStore(disk, runtime), RecordingHaptics(), runtime)
        assertEquals(2, secondLaunch.state.value.itemCount)
        assertEquals("$50.00", secondLaunch.state.value.total)
    }

    @Test
    fun aFailingSaveIsLoggedAndTheCartKeepsWorking() = runTest {
        val diskFull = object : CartPersistence {
            override fun load(): List<CartLine> = emptyList()
            override suspend fun save(lines: List<CartLine>) = throw IOException("No space left on device")
        }
        val log = RecordingLog(includePayloads = false)
        // Foreground scope: an exception escaping a save would fail this test.
        val store = CartStore(diskFull, ReflexRuntime(this, log))

        store.add(FixtureCatalog.PRODUCTS[0], quantity = 1)
        store.add(FixtureCatalog.PRODUCTS[1], quantity = 1)
        testScheduler.advanceUntilIdle()

        assertEquals(2, store.itemCount)
        assertTrue(log.lines.any { it.startsWith("Error Persistence") }, "expected the failure to be logged: ${log.lines}")
    }

    /** The FIRST save is the slowest, so without chaining it would finish last and win. */
    private class SlowFirstSave : CartPersistence {
        private var calls = 0
        var saved: List<CartLine> = emptyList()
        override fun load(): List<CartLine> = emptyList()
        override suspend fun save(lines: List<CartLine>) {
            calls++
            delay(if (calls == 1) 100 else 1)
            saved = lines
        }
    }

    @Test
    fun rapidChangesSaveInOrder() = runTest {
        val disk = SlowFirstSave()
        // Saves run in the test's own (foreground) scope, so advanceUntilIdle() below runs
        // ALL of them. Work in backgroundScope is skipped by advanceUntilIdle(), which would
        // hide a stale save.
        val store = CartStore(disk, ReflexRuntime(this))
        FixtureCatalog.PRODUCTS.forEach { store.add(it, quantity = 1) }
        store.remove(productID = "tee")
        store.awaitPendingSave()
        // Let EVERY pending save finish, including a slow stale one, before checking:
        // the bug this guards against is an old snapshot landing after the newest one.
        testScheduler.advanceUntilIdle()

        // The last write wins, never an older snapshot that happened to finish late.
        assertEquals(listOf("mug", "cap", "socks"), disk.saved.map { it.product.id })
    }
}
