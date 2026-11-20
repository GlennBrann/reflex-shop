package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.RecordingHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// The fat middle of the "test trophy": behaviour tests that drive the app through the SAME
// JSON contract the CLI uses. No emulator, no composables. A one-to-one port of
// ios/ReflexKit/Tests/ReflexCoreTests/JourneyTests.swift.
class JourneyTest {
    private class Driver(scenario: FixtureCatalog.Scenario, scope: CoroutineScope) {
        val haptics = RecordingHaptics()
        val app = AppRoot(Dependencies(FixtureCatalog(scenario), haptics), scope)
        private val introspector = Introspector.forApp(app)

        suspend fun run(command: String): JsonObject = Json.parseToJsonElement(introspector.handle(command)).jsonObject
    }

    private suspend fun TestScope.driver(scenario: FixtureCatalog.Scenario = FixtureCatalog.Scenario.STANDARD): Driver {
        val driver = Driver(scenario, backgroundScope)
        driver.app.runtime.tracker.awaitIdle()
        return driver
    }

    private val JsonObject.screen get() = this["screen"]?.jsonPrimitive?.content
    private val JsonObject.state get() = this["state"]!!.jsonObject
    private val JsonObject.actionNames get() = this["actions"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content

    @Test
    fun browseAddAndCheckout() = runTest {
        val app = driver()

        var screen = app.run("ls")
        assertEquals("ProductList", screen.screen)
        assertEquals(4, screen.state["rows"]!!.jsonArray.size)

        screen = app.run("""do selectProduct {"id":"tee"}""")
        assertEquals("ProductDetail", screen.screen)
        assertEquals(listOf("Tabs", "ProductsStack", "ProductDetail"), screen["path"]!!.jsonArray.map { it.jsonPrimitive.content })

        app.run("do increment")
        screen = app.run("do addToCart")
        assertEquals("Added 2 × Reflex Tee to cart", screen.state.string("confirmation"))
        assertEquals(1, app.haptics.successCount)

        screen = app.run("""do selectTab {"tab":"cart"}""")
        assertEquals("Cart", screen.screen)
        assertEquals("$50.00", screen.state.string("total"))

        screen = app.run("do checkout")
        assertEquals("Order placed — $50.00", screen.state.string("orderConfirmation"))
        assertEquals(0, screen.state["itemCount"]!!.jsonPrimitive.int)
    }

    @Test
    fun goBackIsLentByTheStackOnlyWhenThereIsSomewhereToGo() = runTest {
        val app = driver()

        var names = app.run("ls").actionNames
        assertFalse("goBack" in names)
        assertTrue("selectTab" in names) // lent by Tabs

        app.run("""do selectProduct {"id":"mug"}""")
        names = app.run("ls").actionNames
        assertTrue("goBack" in names)

        assertEquals("ProductList", app.run("do goBack").screen)
    }

    @Test
    fun unavailableActionsAreRefusedWithAList() = runTest {
        val result = driver().run("do checkout")
        assertFalse(result["ok"]!!.jsonPrimitive.boolean)
        assertTrue("selectProduct" in result["available"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun malformedInputNeverReachesTheViewModel() = runTest {
        val result = driver().run("""do selectProduct {"identifier":"tee"}""")
        assertFalse(result["ok"]!!.jsonPrimitive.boolean)
        assertEquals(JsonObject(mapOf("id" to JsonPrimitive("string"))), result["expected"])
    }

    @Test
    fun deepLinksNavigateFromAnywhere() = runTest {
        val app = driver()
        app.run("""do selectTab {"tab":"cart"}""")

        var screen = app.run("""do openURL {"url":"reflexshop://product/cap"}""")
        assertEquals(listOf("Tabs", "ProductsStack", "ProductDetail"), screen["path"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("cap", screen.state.string("productID"))

        screen = app.run("""do openURL {"url":"reflexshop://cart"}""")
        assertEquals("Cart", screen.screen)

        val rejected = app.run("""do openURL {"url":"https://example.com"}""")
        assertFalse(rejected["ok"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun emptyCatalogTellsTheUser() = runTest {
        val state = driver(FixtureCatalog.Scenario.EMPTY).run("ls").state
        assertEquals("No products yet. Check back soon.", state.string("emptyMessage"))
    }

    @Test
    fun networkFailureThenRetry() = runTest {
        val app = driver(FixtureCatalog.Scenario.FLAKY)

        var state = app.run("ls").state
        assertTrue(state.string("errorMessage") != null)

        state = app.run("do retry").state
        assertNull(state["errorMessage"])
        assertEquals(4, state["rows"]!!.jsonArray.size)
    }
}
