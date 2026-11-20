package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.EffectTracker
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.ReflexLog
import dev.reflexarch.shop.core.error
import dev.reflexarch.shop.core.info
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.core.notice
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Speaks the line protocol shared by the headless CLI and the in-app debug socket.
 *
 *   ls                          → focused screen: name, state, available actions
 *   do <action> [json]          → run an action, wait for effects to settle, return fresh `ls`
 *   tree                        → every node from the root down to the focused one
 *   {"cmd":"do","action":"…","input":{…}}   (the same commands as JSON, for programs)
 *
 * Every response is exactly one line of JSON. Responses, error strings and ordering match
 * the Swift Introspector exactly (docs/contract.md); the contract test checks that.
 *
 * [handle] must be called on the ViewModels' thread.
 */
class Introspector(
    private val root: () -> IntrospectionNode,
    private val tracker: EffectTracker,
    private val log: ReflexLog = ReflexLog.None,
) {
    suspend fun handle(line: String, pretty: Boolean = false): String {
        val trimmed = line.trim()
        val parts = trimmed.split(Regex(" +"), limit = 3)
        // The command name is safe to log. Its JSON input might hold user data.
        log.info(LogCategory.Introspection) {
            val verb = parts.take(2).joinToString(" ")
            if (log.includePayloads && parts.size == 3) "CLI ← $verb ${parts[2]}" else "CLI ← $verb"
        }

        val response = when (val command = parse(trimmed)) {
            Command.Ls -> ls()
            Command.Tree -> tree()
            Command.Help -> help()
            is Command.Do -> run(command.action, command.rawInput)
            is Command.Invalid -> failure(command.message)
        }
        return serialize(response, pretty)
    }

    // MARK: Commands

    private fun ls(): JsonObject {
        val chain = root().chain
        val focused = chain.last()
        return json(
            "ok" to JsonPrimitive(true),
            "screen" to JsonPrimitive(focused.name),
            "path" to JsonArray(chain.map { JsonPrimitive(it.name) }),
            "state" to focused.state,
            "actions" to JsonArray(available(chain).map { (action, owner) -> action.toJson(from = owner) }),
        )
    }

    private fun tree(): JsonObject = json(
        "ok" to JsonPrimitive(true),
        "nodes" to JsonArray(
            root().chain.map { node ->
                json(
                    "name" to JsonPrimitive(node.name),
                    "state" to node.state,
                    "actions" to JsonArray(node.actions.map { it.toJson() }),
                    "lends" to JsonArray(node.lends.map { it.toJson() }),
                )
            },
        ),
    )

    private fun help(): JsonObject = json(
        "ok" to JsonPrimitive(true),
        "commands" to JsonArray(listOf("ls", "do <action> [json]", "tree", "help").map(::JsonPrimitive)),
    )

    private suspend fun run(name: String, rawInput: String?): JsonObject {
        val chain = root().chain
        val options = available(chain)
        val match = options.firstOrNull { it.first.name == name }
            ?: run {
                log.notice(LogCategory.Introspection) { "CLI refused '$name': not available on ${chain.last().name}" }
                return json(
                    "ok" to JsonPrimitive(false),
                    "error" to JsonPrimitive("Action '$name' is not available on ${chain.last().name}"),
                    "available" to JsonArray(options.map { JsonPrimitive(it.first.name) }),
                )
            }

        try {
            match.first.invoke(rawInput)
        } catch (e: InvalidInput) {
            log.notice(LogCategory.Introspection) { "CLI rejected input for '${e.action}'" }
            return json(
                "ok" to JsonPrimitive(false),
                "error" to JsonPrimitive("Invalid input for '${e.action}'"),
                "expected" to JsonObject(e.schema.mapValues { JsonPrimitive(it.value) }),
            )
        } catch (e: Exception) {
            log.error(LogCategory.Introspection) { "CLI action '$name' threw: $e" }
            return failure(e.toString())
        }

        val settled = tracker.awaitIdle()
        var result = ls()
        if (!settled) {
            log.error(LogCategory.Introspection) { "Effects still running 5s after '$name'" }
            result = JsonObject(result + ("warning" to JsonPrimitive("effects still running after timeout")))
        }
        log.info(LogCategory.Introspection) { "CLI → now on ${result["screen"]?.jsonPrimitive?.content}" }
        return result
    }

    /** The focused node's own actions, plus actions lent by its ancestors (nearest first). */
    private fun available(chain: List<IntrospectionNode>): List<Pair<IntrospectionAction, String>> {
        val focused = chain.last()
        val result = focused.actions.map { it to focused.name }.toMutableList()
        for (ancestor in chain.dropLast(1).asReversed()) {
            for (lent in ancestor.lends) {
                if (result.none { it.first.name == lent.name }) result += lent to ancestor.name
            }
        }
        return result
    }

    // MARK: Parsing

    private sealed interface Command {
        data object Ls : Command
        data object Tree : Command
        data object Help : Command
        data class Do(val action: String, val rawInput: String?) : Command
        data class Invalid(val message: String) : Command
    }

    private fun parse(line: String): Command {
        if (line.startsWith("{")) return parseJson(line)
        val parts = line.split(Regex(" +"), limit = 3).filter { it.isNotEmpty() }
        return when (parts.firstOrNull()) {
            "ls" -> Command.Ls
            "tree" -> Command.Tree
            "help", null -> Command.Help
            "do" -> if (parts.size < 2) Command.Invalid("usage: do <action> [json]") else Command.Do(parts[1], parts.getOrNull(2))
            else -> Command.Invalid("Unknown command '${parts.first()}'. Try: ls, do <action> [json], tree")
        }
    }

    private fun parseJson(line: String): Command {
        val obj = try {
            Json.parseToJsonElement(line) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        val cmd = (obj?.get("cmd") as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: return Command.Invalid("Malformed JSON command")
        return when (cmd) {
            "ls" -> Command.Ls
            "tree" -> Command.Tree
            "do" -> {
                val action = (obj["action"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?: return Command.Invalid("'do' needs an 'action'")
                Command.Do(action, obj["input"]?.toString())
            }
            else -> Command.Help
        }
    }

    // MARK: JSON helpers

    private fun failure(message: String) = json("ok" to JsonPrimitive(false), "error" to JsonPrimitive(message))

    private fun json(vararg pairs: Pair<String, JsonElement>) = JsonObject(mapOf(*pairs))

    private fun IntrospectionAction.toJson(from: String? = null): JsonObject {
        val fields = mutableMapOf<String, JsonElement>("name" to JsonPrimitive(name), "title" to JsonPrimitive(title))
        inputSchema?.let { schema -> fields["input"] = JsonObject(schema.mapValues { JsonPrimitive(it.value) }) }
        from?.let { fields["from"] = JsonPrimitive(it) }
        return JsonObject(fields)
    }

    private fun serialize(response: JsonObject, pretty: Boolean): String {
        val sorted = sortKeys(response)
        return if (pretty) PrettyJson.encodeToString(JsonElement.serializer(), sorted) else sorted.toString()
    }

    companion object {
        /** The Introspector for a whole app tree. */
        fun forApp(app: AppRoot) = Introspector({ app.introspect() }, app.runtime.tracker, app.runtime.log)

        private val PrettyJson = Json { prettyPrint = true }

        /** Sorted keys, like the Swift CLI, so the two print identical text (handy for diffing). */
        private fun sortKeys(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.jsonObject.toSortedMap().mapValues { sortKeys(it.value) })
            is JsonArray -> JsonArray(element.map(::sortKeys))
            else -> element
        }
    }
}
