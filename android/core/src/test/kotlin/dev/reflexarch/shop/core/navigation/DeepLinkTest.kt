package dev.reflexarch.shop.core.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

// Mirrors ios/ReflexKit/Tests/ReflexCoreTests/DeepLinkTests.swift row for row.
class DeepLinkTest {
    @Test
    fun parsesKnownLinks() {
        assertEquals(DeepLink.Product("tee"), DeepLink.parse("reflexshop://product/tee"))
        assertEquals(DeepLink.Cart, DeepLink.parse("reflexshop://cart"))
        assertEquals(DeepLink.Cart, DeepLink.parse("REFLEXSHOP://cart"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://example.com/product/tee", // wrong scheme
            "reflexshop://product",            // missing id
            "reflexshop://product/tee/extra",  // too many parts
            "reflexshop://cart/extra",
            "reflexshop://settings",           // unknown route
        ],
    )
    fun rejectsEverythingElse(url: String) {
        assertNull(DeepLink.parse(url))
    }

    @Test
    fun garbageIsRejectedNotThrown() {
        assertNull(DeepLink.parse("not a url"))
        assertNull(DeepLink.parse("::::"))
    }
}
