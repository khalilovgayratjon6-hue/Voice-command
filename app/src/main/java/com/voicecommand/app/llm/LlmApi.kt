package com.voicecommand.app.llm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class Param(
    val name: String,
    val type: String,
    val description: String,
    val options: List<String> = emptyList(),
)

data class ToolSpec(val name: String, val description: String, val params: List<Param> = emptyList()) {
    /** JSON Schema shared by both providers. All parameters are required. */
    fun schema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            params.forEach { param ->
                putJsonObject(param.name) {
                    put("type", param.type)
                    put("description", param.description)
                    if (param.options.isNotEmpty()) {
                        putJsonArray("enum") { param.options.forEach { add(it) } }
                    }
                }
            }
        }
        putJsonArray("required") { params.forEach { add(it.name) } }
    }
}

data class ToolCall(val id: String?, val name: String, val args: JsonObject)

data class LlmTurn(val text: String?, val calls: List<ToolCall>)

/** [isScreen] marks bulky screen dumps that are dropped from history once a newer one exists. */
data class ToolOutput(val call: ToolCall, val content: String, val isScreen: Boolean = false)

/** One conversation with a model. Implementations own the provider's native history. */
interface LlmChat {
    suspend fun start(userMessage: String): LlmTurn
    suspend fun respond(outputs: List<ToolOutput>): LlmTurn
}

enum class LlmError { BAD_KEY, RATE_LIMIT, MODEL_MISSING, NETWORK, REFUSED, BAD_RESPONSE }

class LlmException(val error: LlmError, cause: Throwable? = null) : Exception(error.name, cause)

data class HttpReply(val code: Int, val body: String)

fun interface HttpPost {
    suspend fun post(url: String, headers: Map<String, String>, body: String): HttpReply
}

internal const val OLD_SCREEN = "(older screen omitted)"
