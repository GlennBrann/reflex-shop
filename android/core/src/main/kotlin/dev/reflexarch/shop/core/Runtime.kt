package dev.reflexarch.shop.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The JSON settings shared by state encoding, introspection inputs and persistence.
 * They match Swift's JSONEncoder: absent values are left out (never `null`), and fields
 * with default values are always written.
 */
val ReflexJson: Json = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = false
}

/**
 * Counts in-flight Effects so the CLI and tests can wait for the app to "settle" after an
 * action, instead of sleeping for an arbitrary time.
 *
 * Unlike the Swift version (a global), each [ReflexRuntime] owns one. That lets tests run
 * in parallel without waiting on each other's effects.
 *
 * Confined to the ViewModels' thread, like everything else in the tree.
 */
class EffectTracker {
    var pending: Int = 0
        private set

    internal fun begin() {
        pending++
    }

    internal fun end() {
        pending--
    }

    /** Returns false if work was still running when [timeout] expired. */
    suspend fun awaitIdle(timeout: Duration = 5.seconds): Boolean {
        yield() // let freshly launched effects start
        return withTimeoutOrNull(timeout) {
            while (pending > 0) delay(2.milliseconds)
        } != null
    }
}

/**
 * What every ViewModel needs from its surroundings:
 *
 * - [scope] runs Effects. All ViewModel state is confined to ONE thread, the Kotlin
 *   equivalent of Swift's `@MainActor`: `Dispatchers.Main` in the app, a single-thread
 *   dispatcher in the CLI, the test dispatcher in tests.
 * - [log] receives the ViewModel log lines and effect timings.
 * - [tracker] counts in-flight effects.
 */
class ReflexRuntime(
    val scope: CoroutineScope,
    val log: ReflexLog = ReflexLog.None,
    val tracker: EffectTracker = EffectTracker(),
) {
    private val nextCookie = AtomicInteger()

    internal fun newCookie(): Int = nextCookie.incrementAndGet()
}

/** What a reducer returns: the new state, plus the work it wants done. */
data class Next<S, E>(val state: S, val effects: List<E> = emptyList())
