package dev.reflexarch.shop.core

import dev.reflexarch.shop.fixtures.FixtureCatalog
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class FixtureCatalogTest {
    @Test
    fun flakyFailsOnceThenSucceeds() = runTest {
        val catalog = FixtureCatalog(FixtureCatalog.Scenario.FLAKY)
        val error = assertThrows<CatalogError> { catalog.fetchProducts() }
        assertEquals("Couldn't reach the store. Check your connection.", error.message)
        assertEquals(4, catalog.fetchProducts().size)
    }

    @Test
    fun parseIsLowercase() {
        assertEquals(FixtureCatalog.Scenario.FLAKY, FixtureCatalog.Scenario.parse("flaky"))
        assertNull(FixtureCatalog.Scenario.parse("FLAKY"))
    }
}
