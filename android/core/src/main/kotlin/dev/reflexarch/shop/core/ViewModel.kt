package dev.reflexarch.shop.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

// MARK: - The strict ViewModel contract (Pillar 2)
//
//   Action   – the PUBLIC surface. The View and the CLI both call `send(action)`.
//   Message  – the INTERNAL surface. Wraps Actions (`View(action)`) plus results coming
//              back from services (`Loaded(...)`). Only the ViewModel dispatches Messages.
//   State    – everything the screen shows, as an immutable data class. Views read it
//              and nothing else.
//   update   – the reducer. The ONE place state changes. It never does I/O; it returns
//              the new state plus Effects.
//   Effect   – a description of side-effecting work ("fetch products"). `perform` runs
//              it using services passed in through the constructor, then dispatches a
//              Message with the result.
//
//   tap / CLI ──send(Action)──▶ update(state, View(action)) ──▶ Next(state, effects)
//        ▲                                │                              │ perform
//        └── Compose recomposes ◀── StateFlow ◀── update(state, Loaded(result)) ◀──┘
//
// This is Reflex's own base class, NOT androidx.lifecycle.ViewModel: Core can't depend on
// AndroidX. Because every screen funnels through here, logging and effect tracing live
// HERE, once, and every screen gets them for free.
//
// Swift ↔ Kotlin: `@Observable var state` ↔ `StateFlow<S>`; enums with associated values
// ↔ `sealed interface`s; `Task { }` ↔ `runtime.scope.launch { }`.

abstract class ViewModel<S, A, M, E>(
    initial: S,
    protected val runtime: ReflexRuntime,
    private val stateSerializer: KSerializer<S>,
    private val wrap: (A) -> M,
) {
    private val mutableState = MutableStateFlow(initial)

    /** Read-only to the outside world. Only `dispatch` → `update` can change it. */
    val state: StateFlow<S> = mutableState.asStateFlow()

    /** "ProductListViewModel", etc. Used in logs and trace sections. */
    private val logName: String = this::class.simpleName ?: "ViewModel"

    /** The only way in from the outside: Views, the CLI and tests all come through here. */
    fun send(action: A) {
        runtime.log.info(LogCategory.ViewModel) {
            val name = caseName(action)
            val payload = action.toString()
            // Which action is always logged; its arguments might be user data.
            if (runtime.log.includePayloads && payload != name) "$logName ← .$name $payload" else "$logName ← .$name"
        }
        dispatch(wrap(action))
    }

    /** Internal: subclasses use this to feed service results back in as Messages. */
    internal fun dispatch(message: M) {
        val name = caseName(message)
        if (name != "View") runtime.log.debug(LogCategory.ViewModel) { "$logName ⇠ .$name" }

        val next = update(mutableState.value, message)
        if (next.state != mutableState.value) {
            mutableState.value = next.state
            if (runtime.log.includePayloads) {
                runtime.log.debug(LogCategory.ViewModel) { "$logName state = ${stateJson()}" }
            }
        }
        next.effects.forEach(::run)
    }

    /** Override in each screen. Pure: given the state and a message, return what's next. */
    internal abstract fun update(state: S, message: M): Next<S, E>

    /** Override in each screen. Talk to services here, then `dispatch` the result. */
    protected abstract suspend fun perform(effect: E)

    /** The state as the CLI sees it: absent values omitted, hidden fields excluded. */
    fun stateJson(): JsonElement = ReflexJson.encodeToJsonElement(stateSerializer, state.value)

    private fun run(effect: E) {
        val section = "$logName.${caseName(effect)}"
        val cookie = runtime.newCookie()
        runtime.tracker.begin()
        runtime.log.beginSection(section, cookie)
        runtime.scope.launch {
            try {
                perform(effect)
            } finally {
                runtime.log.endSection(section, cookie)
                runtime.tracker.end()
            }
        }
    }
}

/** `SelectProduct(id=tee)` → `"SelectProduct"`. Logs which case without its payload. */
internal fun caseName(value: Any?): String = value?.let { it::class.simpleName } ?: "null"
