package dev.reflexarch.shop.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// A tiny ViewModel that exists only to exercise the base class.
@Serializable
data class CounterState(val count: Int = 0, val echoed: Int? = null)

sealed interface CounterAction {
    data object Increment : CounterAction
    data object Same : CounterAction
    data object Echo : CounterAction
    data class Secret(val pin: String) : CounterAction
}

sealed interface CounterMessage {
    data class View(val action: CounterAction) : CounterMessage
    data class Echoed(val value: Int) : CounterMessage
}

sealed interface CounterEffect {
    data class Echo(val value: Int) : CounterEffect
}

class CounterViewModel(runtime: ReflexRuntime) :
    ViewModel<CounterState, CounterAction, CounterMessage, CounterEffect>(
        CounterState(), runtime, CounterState.serializer(), CounterMessage::View,
    ) {
    override fun update(state: CounterState, message: CounterMessage): Next<CounterState, CounterEffect> =
        when (message) {
            is CounterMessage.View -> when (val action = message.action) {
                CounterAction.Increment -> Next(state.copy(count = state.count + 1))
                CounterAction.Same, is CounterAction.Secret -> Next(state)
                CounterAction.Echo -> Next(state, listOf(CounterEffect.Echo(state.count)))
            }
            is CounterMessage.Echoed -> Next(state.copy(echoed = message.value))
        }

    override suspend fun perform(effect: CounterEffect) {
        when (effect) {
            is CounterEffect.Echo -> {
                delay(10) // pretend I/O
                dispatch(CounterMessage.Echoed(effect.value))
            }
        }
    }
}

class RecordingLog(override val includePayloads: Boolean) : ReflexLog {
    val lines = mutableListOf<String>()
    override fun log(category: LogCategory, level: LogLevel, message: () -> String) {
        lines += "$level $category ${message()}"
    }
}

class ViewModelTest {
    @Test
    fun sendUpdatesState() = runTest {
        val vm = CounterViewModel(ReflexRuntime(backgroundScope))
        vm.send(CounterAction.Increment)
        assertEquals(1, vm.state.value.count)
    }

    @Test
    fun effectResultArrivesBeforeAwaitIdleReturns() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val vm = CounterViewModel(runtime)
        vm.send(CounterAction.Increment)
        vm.send(CounterAction.Echo)

        assertTrue(runtime.tracker.awaitIdle())
        assertEquals(1, vm.state.value.echoed)
        assertEquals(0, runtime.tracker.pending)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun unchangedStateDoesNotEmit() = runTest(UnconfinedTestDispatcher()) {
        val vm = CounterViewModel(ReflexRuntime(backgroundScope))
        val seen = mutableListOf<CounterState>()
        backgroundScope.launch { vm.state.toList(seen) }

        vm.send(CounterAction.Same)
        vm.send(CounterAction.Increment)
        vm.send(CounterAction.Same)

        assertEquals(listOf(0, 1), seen.map { it.count })
    }

    @Test
    fun stateJsonOmitsNullsAndKeepsDefaults() = runTest {
        val vm = CounterViewModel(ReflexRuntime(backgroundScope))
        val expected: JsonElement = Json.parseToJsonElement("""{"count":0}""")
        assertEquals(expected, vm.stateJson())
    }

    @Test
    fun actionPayloadsAreLoggedOnlyWhenAllowed() = runTest {
        val quiet = RecordingLog(includePayloads = false)
        CounterViewModel(ReflexRuntime(backgroundScope, quiet)).send(CounterAction.Secret("1234"))
        assertTrue(quiet.lines.any { it.startsWith("Info ViewModel") && it.contains("Secret") })
        assertFalse(quiet.lines.any { it.contains("1234") })

        val chatty = RecordingLog(includePayloads = true)
        CounterViewModel(ReflexRuntime(backgroundScope, chatty)).send(CounterAction.Secret("1234"))
        assertTrue(chatty.lines.any { it.contains("1234") })
    }
}
