package com.voicecommand.app.llm

import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Status handling shared by the providers. Keys travel only in headers and are never logged. */
internal suspend fun HttpPost.postJson(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    retryDelayMs: Long = 1_500,
): JsonObject {
    var reply = post(url, headers, body.toString())
    if (reply.code in 500..599) {
        delay(retryDelayMs)
        reply = post(url, headers, body.toString())
    }
    when {
        reply.code in 200..299 -> Unit
        reply.code == 401 || reply.code == 403 -> throw LlmException(LlmError.BAD_KEY)
        reply.code == 400 && "api key" in reply.body.lowercase() -> throw LlmException(LlmError.BAD_KEY)
        reply.code == 404 -> throw LlmException(LlmError.MODEL_MISSING)
        reply.code == 413 || reply.code == 429 -> throw LlmException(LlmError.RATE_LIMIT)
        reply.code in 500..599 -> throw LlmException(LlmError.NETWORK)
        else -> throw LlmException(LlmError.BAD_RESPONSE)
    }
    return parseObject(reply.body)
}

internal fun parseObject(text: String): JsonObject = try {
    Json.parseToJsonElement(text) as? JsonObject ?: throw LlmException(LlmError.BAD_RESPONSE)
} catch (e: SerializationException) {
    throw LlmException(LlmError.BAD_RESPONSE, e)
}
