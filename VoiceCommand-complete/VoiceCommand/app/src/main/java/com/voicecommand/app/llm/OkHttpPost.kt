package com.voicecommand.app.llm

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Cancellable HTTPS POST; cancelling a voice command also aborts the request. */
class OkHttpPost : HttpPost {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        // A redirect must never carry the API key to another host.
        .followRedirects(false)
        .build()

    override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpReply {
        val request = try {
            Request.Builder()
                .url(url)
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        } catch (e: IllegalArgumentException) {
            // Characters that cannot appear in a header mean the pasted key is malformed.
            throw LlmException(LlmError.BAD_KEY)
        }
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(LlmException(LlmError.NETWORK, e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val reply = response.use { HttpReply(it.code, it.body.string()) }
                        if (continuation.isActive) continuation.resume(reply)
                    } catch (e: IOException) {
                        onFailure(call, e)
                    }
                }
            })
        }
    }
}
