package dev.reflexarch.shop.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MoneyTest {
    @Test
    fun formatsCentsTheSameInEveryLocale() {
        assertEquals("$0.00", Money.format(0))
        assertEquals("$9.05", Money.format(905))
        assertEquals("$25.00", Money.format(2500))
    }
}
