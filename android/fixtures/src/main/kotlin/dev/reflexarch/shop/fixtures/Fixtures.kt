package dev.reflexarch.shop.fixtures

import dev.reflexarch.shop.core.CartLine
import dev.reflexarch.shop.core.CartPersistence
import dev.reflexarch.shop.core.CatalogError
import dev.reflexarch.shop.core.CatalogService
import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.core.Haptics
import dev.reflexarch.shop.core.Product
import dev.reflexarch.shop.core.ReflexLog
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration

/**
 * Stand-ins for everything outside the process. Picking a scenario is how you simulate
 * edge cases: no mocking library, just a different constructor argument.
 *
 * Products and scenarios match the Swift `FixtureCatalog` exactly (docs/contract.md),
 * because the contract test feeds both CLIs the same script.
 */
class FixtureCatalog(
    val scenario: Scenario = Scenario.STANDARD,
    val latency: Duration = Duration.ZERO,
) : CatalogService {
    enum class Scenario {
        STANDARD, // 4 products
        EMPTY,    // 0 products
        FAILING,  // always errors
        FLAKY;    // errors once, then succeeds (exercise "Retry")

        companion object {
            /** CLI spelling: `--catalog flaky`. */
            fun parse(name: String): Scenario? = entries.firstOrNull { it.name.lowercase() == name }
        }
    }

    private val calls = AtomicInteger()

    override suspend fun fetchProducts(): List<Product> {
        val call = calls.incrementAndGet()
        if (latency > Duration.ZERO) delay(latency)
        return when (scenario) {
            Scenario.STANDARD -> PRODUCTS
            Scenario.EMPTY -> emptyList()
            Scenario.FAILING -> throw unreachable()
            Scenario.FLAKY -> if (call == 1) throw unreachable() else PRODUCTS
        }
    }

    private fun unreachable() = CatalogError("Couldn't reach the store. Check your connection.")

    companion object {
        val PRODUCTS: List<Product> = listOf(
            Product("tee", "Reflex Tee", "Soft cotton. Renders headlessly.", 2500),
            Product("mug", "State Mug", "Holds exactly one source of truth.", 1400),
            Product("cap", "Action Cap", "Send it.", 2000),
            Product("socks", "Message Socks", "Internal surface only.", 900),
        )
    }
}

/** Records calls so tests can assert a device capability was used. */
class RecordingHaptics : Haptics {
    var successCount: Int = 0
        private set

    override fun success() {
        successCount++
    }
}

/**
 * A cart "disk" that lives in memory. Seed it to simulate a cart left over from a
 * previous launch; read [savedLines] to check what would have been written.
 */
class InMemoryCartPersistence(initial: List<CartLine> = emptyList()) : CartPersistence {
    @Volatile
    private var stored: List<CartLine> = initial

    val savedLines: List<CartLine> get() = stored

    override fun load(): List<CartLine> = stored

    override suspend fun save(lines: List<CartLine>) {
        stored = lines.toList()
    }
}

/** The dependencies the CLI, tests and previews use. */
fun fixtureDependencies(
    scenario: FixtureCatalog.Scenario = FixtureCatalog.Scenario.STANDARD,
    cart: CartPersistence? = null,
    log: ReflexLog = ReflexLog.None,
): Dependencies = Dependencies(FixtureCatalog(scenario), RecordingHaptics(), cart, log)
