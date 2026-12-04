package com.voicecommand.app.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Gemini generateContent with function calling. Model turns are replayed exactly as received,
 * because Gemini 3 rejects a function call whose thought signature was dropped or altered.
 * Sampling settings are deliberately left unset.
 */
class GeminiChat(
    private val http: HttpPost,
    private val baseUrl: String,
    private val apiKey: String,
    model: String,
    private val system: String,
    private val tools: List<ToolSpec>,
) : LlmChat {

    private val model = model.trim().removePrefix("models/")
    private val history = mutableListOf<JsonObject>()
    private var screenAt = -1
    private var screenCompact: JsonObject? = null

    override suspend fun start(userMessage: String): LlmTurn {
        history += buildJsonObject {
            put("role", "user")
            putJsonArray("parts") { addJsonObject { put("text", userMessage) } }
        }
        return exchange()
    }

    override suspend fun respond(outputs: List<ToolOutput>): LlmTurn {
        val hasScreen = outputs.any { it.isScreen }
        if (hasScreen) screenCompact?.let { history[screenAt] = it }
        history += responses(outputs, compact = false)
        if (hasScreen) {
            screenAt = history.lastIndex
            screenCompact = responses(outputs, compact = true)
        }
        return exchange()
    }

    private fun responses(outputs: List<ToolOutput>, compact: Boolean) = buildJsonObject {
        put("role", "user")
        putJsonArray("parts") {
            outputs.forEach { output ->
                addJsonObject {
                    putJsonObject("functionResponse") {
                        output.call.id?.let { put("id", it) }
                        put("name", output.call.name)
                        putJsonObject("response") {
                            put("result", if (compact && output.isScreen) OLD_SCREEN else output.content)
                        }
                    }
                }
            }
        }
    }

    private suspend fun exchange(): LlmTurn {
        if (!MODEL_NAME.matches(model)) throw LlmException(LlmError.MODEL_MISSING)
        val body = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject { put("text", system) } }
            }
            put("contents", JsonArray(history.toList()))
            putJsonArray("tools") {
                addJsonObject {
                    putJsonArray("functionDeclarations") {
                        tools.forEach { tool ->
                            addJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                if (tool.params.isNotEmpty()) put("parameters", tool.schema())
                            }
                        }
                    }
                }
            }
        }
        val reply = http.postJson(
            "${baseUrl}models/$model:generateContent",
            mapOf("x-goog-api-key" to apiKey),
            body,
        )
        val candidate = (reply["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: throw LlmException(
                if (reply["promptFeedback"] != null) LlmError.REFUSED else LlmError.BAD_RESPONSE,
            )
        val content = candidate["content"] as? JsonObject
        val parts = (content?.get("parts") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        val calls = parts.mapNotNull { part ->
            val call = part["functionCall"] as? JsonObject ?: return@mapNotNull null
            ToolCall(
                id = call.string("id"),
                name = call.string("name") ?: return@mapNotNull null,
                args = call["args"] as? JsonObject ?: JsonObject(emptyMap()),
            )
        }
        val text = parts
            .filter { (it["thought"] as? JsonPrimitive)?.contentOrNull != "true" }
            .mapNotNull { it.string("text") }
            .joinToString("")
            .trim()
        if (calls.isEmpty() && text.isEmpty()) {
            val finish = candidate.string("finishReason")
            throw LlmException(
                if (finish == "SAFETY" || finish == "PROHIBITED_CONTENT") LlmError.REFUSED
                else LlmError.BAD_RESPONSE,
            )
        }
        history += content!!
        return LlmTurn(text.ifEmpty { null }, calls)
    }

    private companion object {
        val MODEL_NAME = Regex("[A-Za-z0-9._-]+")
    }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
