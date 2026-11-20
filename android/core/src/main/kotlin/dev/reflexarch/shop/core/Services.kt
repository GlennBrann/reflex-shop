package dev.reflexarch.shop.core

// MARK: - Dependency inversion (Pillar 1)
//
// Core declares what it NEEDS as interfaces. Whoever builds the app root passes in
// implementations through constructors. No DI framework (no Hilt, no Dagger).
//
//   Android app -> DemoCatalogService (pretend network), DeviceHaptics,
//                  FileCartPersistence (AtomicFile), LogcatReflexLog
//   CLI/tests   -> FixtureCatalog, RecordingHaptics, InMemoryCartPersistence (:fixtures)
//
// Simulating an edge case (empty catalog, network failure, a cart left over from last
// launch) = passing a different fixture.

/** Why the catalog couldn't load, in words fit for the user. */
data class CatalogError(override val message: String) : Exception(message)

/** In a real app this would be backed by GraphQL. */
interface CatalogService {
    /** @throws CatalogError when the catalog can't be loaded. */
    suspend fun fetchProducts(): List<Product>
}

/** A device capability. Core can't touch Android's Vibrator, so it only knows this. */
interface Haptics {
    fun success()
}

/**
 * Where the cart lives between launches.
 *
 * [load] is synchronous: it runs once at launch on one small file, the same trade-off
 * iOS makes. [save] suspends so disk I/O never blocks the main thread.
 */
interface CartPersistence {
    fun load(): List<CartLine>

    suspend fun save(lines: List<CartLine>)
}

/** Everything from outside the process, bundled for convenience. */
class Dependencies(
    val catalog: CatalogService,
    val haptics: Haptics,
    /** null = keep the cart in memory only (CLI, tests, previews). */
    val cartPersistence: CartPersistence? = null,
    val log: ReflexLog = ReflexLog.None,
)
