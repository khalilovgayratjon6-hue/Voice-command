package com.voicecommand.app.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Groq's OpenAI-compatible chat completions with tool calls. */
class GroqChat(
    private val http: HttpPost,
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    system: String,
    private val tools: List<ToolSpec>,
) : LlmChat {

    private val history = mutableListOf(message("system", system))
    private var screenAt = -1
    private var screenCompact: JsonObject? = null

    override suspend fun start(userMessage: String): LlmTurn {
        history += message("user", userMessage)
        return exchange()
    }

    override suspend fun respond(outputs: List<ToolOutput>): LlmTurn {
        outputs.forEach { output ->
            if (output.isScreen) screenCompact?.let { history[screenAt] = it }
            history += toolMessage(output, output.content)
            if (output.isScreen) {
                screenAt = history.lastIndex
                screenCompact = toolMessage(output, OLD_SCREEN)
            }
        }
        return exchange()
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun toolMessage(output: ToolOutput, content: String) = buildJsonObject {
        put("role", "tool")
        put("tool_call_id", output.call.id.orEmpty())
        put("content", content)
    }

    private suspend fun exchange(): LlmTurn {
        val body = buildJsonObject {
            put("model", model.trim())
            put("messages", JsonArray(history.toList()))
            put("tool_choice", "auto")
            putJsonArray("tools") {
                tools.forEach { tool ->
                    addJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.schema())
                        }
                    }
                }
            }
        }
        val reply = http.postJson(
            "${baseUrl}chat/completions",
            mapOf("Authorization" to "Bearer $apiKey"),
            body,
        )
        val choice = (reply["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val answer = choice?.get("message") as? JsonObject
            ?: throw LlmException(LlmError.BAD_RESPONSE)
        val rawCalls = (answer["tool_calls"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        val calls = rawCalls.map { raw ->
            val function = raw["function"] as? JsonObject ?: throw LlmException(LlmError.BAD_RESPONSE)
            ToolCall(
                id = raw.string("id"),
                name = function.string("name") ?: throw LlmException(LlmError.BAD_RESPONSE),
                args = parseObject(function.string("arguments")?.ifBlank { null } ?: "{}"),
            )
        }
        val text = answer.string("content")?.trim().orEmpty()
        if (calls.isEmpty() && text.isEmpty()) throw LlmException(LlmError.BAD_RESPONSE)
        // Only standard fields go back; reasoning extras are not accepted as input.
        history += buildJsonObject {
            put("role", "assistant")
            put("content", text)
            if (rawCalls.isNotEmpty()) put("tool_calls", JsonArray(rawCalls))
        }
        return LlmTurn(text.ifEmpty { null }, calls)
    }
}
