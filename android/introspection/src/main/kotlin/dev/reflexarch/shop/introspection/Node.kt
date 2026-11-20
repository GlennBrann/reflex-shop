package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.ReflexJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

// MARK: - ViewModel introspection (Pillar 3)
//
// Each ViewModel (and navigator) can describe itself as a node:
//
//   name     a stable identifier ("ProductDetail") tests use to check where they are
//   state    the State, encoded as JSON: every user-visible field
//   actions  one entry per Action case; each just calls `send(...)`
//   lends    actions a container offers to whatever is focused below it (goBack, selectTab)
//   child    the next node down. Following `child` from the root finds the focused screen.
//
// Three rules:
//   1. Anything visible goes in `state`.
//   2. Anything the user can do goes in `actions`, with no conditionals.
//   3. Actions only ever go through `send(...)`.
//
// Swift adds these with `extension X: Introspectable`. Kotlin extensions can't make a class
// implement an interface, so the nodes are built by functions next to each ViewModel
// (Nodes.kt), which is the approach the article describes for Android.

/** Thrown when an action's JSON input can't be decoded. The ViewModel never sees it. */
class InvalidInput(val action: String, val schema: Map<String, String>) : Exception("Invalid input for '$action'")

/**
 * Input decoding matches Swift's `JSONDecoder`: unknown keys are ignored, missing or
 * wrongly typed fields fail.
 */
@PublishedApi
internal val InputJson: Json = Json(ReflexJson) { ignoreUnknownKeys = true }

class IntrospectionAction(
    val name: String,
    val title: String,
    /** Field → type description, shown to callers. The Swift version hand-writes these too. */
    val inputSchema: Map<String, String>?,
    /** Runs the action with the raw JSON input text (null when none was given). */
    val invoke: (rawInput: String?) -> Unit,
) {
    companion object {
        /** An action with no input. Any input given is ignored. */
        fun plain(name: String, title: String, body: () -> Unit) =
            IntrospectionAction(name, title, null) { body() }

        /**
         * An action whose JSON input is decoded into [I] before it reaches the ViewModel.
         * Malformed input is rejected here with [InvalidInput].
         */
        inline fun <reified I> input(
            name: String,
            title: String,
            schema: Map<String, String>,
            crossinline body: (I) -> Unit,
        ) = IntrospectionAction(name, title, schema) { raw ->
            val value = try {
                InputJson.decodeFromString<I>(raw ?: "{}")
            } catch (_: SerializationException) {
                throw InvalidInput(name, schema)
            } catch (_: IllegalArgumentException) {
                throw InvalidInput(name, schema)
            }
            body(value)
        }
    }
}

class IntrospectionNode(
    val name: String,
    val state: JsonElement,
    val actions: List<IntrospectionAction> = emptyList(),
    val lends: List<IntrospectionAction> = emptyList(),
    val child: IntrospectionNode? = null,
) {
    /** Root → … → focused node. */
    val chain: List<IntrospectionNode>
        get() = generateSequence(this) { it.child }.toList()
}
