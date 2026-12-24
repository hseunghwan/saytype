package com.saytype.android.core.gateway

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.ErrorKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

data class GatewayConfig(val baseUrl: HttpUrl, val token: String, val sttModel: String, val llmModel: String) {
    companion object {
        fun parse(baseUrl: String, token: String, sttModel: String, llmModel: String): GatewayConfig {
            val url = baseUrl.trim().toHttpUrlOrNull()
                ?: throw GatewayException(ErrorKind.Network, "Server URL is not a valid http(s) URL")
            return GatewayConfig(url, token.trim(), sttModel.trim(), llmModel.trim())
        }
    }
}

class OkHttpGateway(
    private val config: GatewayConfig,
    client: OkHttpClient = OkHttpClient(),
    private val backoffMs: List<Long> = listOf(1_000, 2_000),
    sttTimeout: Duration = 60.seconds,
    chatTimeout: Duration = 60.seconds,
    probeTimeout: Duration = 10.seconds,
) : Gateway {
    private val sttClient = client.newBuilder().callTimeout(sttTimeout.toJavaDuration()).build()
    private val chatClient = client.newBuilder().callTimeout(chatTimeout.toJavaDuration()).build()
    private val probeClient = client.newBuilder().callTimeout(probeTimeout.toJavaDuration()).build()

    override suspend fun health(): ServerHealth {
        val segments = config.baseUrl.pathSegments.filter { it.isNotEmpty() }
        val root = if (segments.lastOrNull() == "v1") segments.dropLast(1) else segments
        val url = config.baseUrl.newBuilder().encodedPath("/").apply { (root + "health").forEach { addPathSegment(it) } }.build()
        val body = readJson(execute(Request.Builder().url(url).build(), probeClient, retries = false))
        fun field(name: String) = (body[name] as? JsonPrimitive)
        return ServerHealth(field("stt_model")?.contentOrNull, field("stt_loaded")?.booleanOrNull, field("llm_model")?.contentOrNull)
    }

    override suspend fun models(): List<String> {
        val body = readJson(execute(authorized(endpoint("models")).build(), probeClient, retries = false))
        val data = body["data"] as? JsonArray ?: throw GatewayException(ErrorKind.Unknown, "models response has no data")
        return data.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull }
    }

    override suspend fun transcribe(wav: ByteArray, language: LanguageCode?, prompt: String?): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", config.sttModel)
            .addFormDataPart("file", "audio.wav", wav.toRequestBody(WAV))
        language?.let { form.addFormDataPart("language", it.base) }
        prompt?.takeIf { it.isNotBlank() }?.let { form.addFormDataPart("prompt", it) }
        val body = readJson(execute(post(endpoint("audio", "transcriptions"), form.build()).build(), sttClient, retries = true, retryConnect = false))
        val error = body["error"]
        if (error != null && error != JsonNull) throw GatewayException(ErrorKind.Unknown, "Transcription service returned an error response")
        val text = body["text"] as? JsonPrimitive
        if (text == null || !text.isString) throw GatewayException(ErrorKind.Unknown, "Transcription response has no text")
        return text.content.trim()
    }

    override fun chat(messages: List<ChatMessage>): Flow<String> = channelFlow {
        val payload = JSON.encodeToString(ChatRequest.serializer(), ChatRequest(config.llmModel, messages))
        val request = post(endpoint("chat", "completions"), payload.toRequestBody(JSON_TYPE))
            .header("Accept", "text/event-stream")
        val response = execute(request.build(), chatClient, retries = true, retryConnect = true)
        val closer = launch {
            try {
                awaitCancellation()
            } finally {
                response.close()
            }
        }
        val parser = ChatStreamParser()
        val think = ThinkFilter()
        try {
            val source = response.body.source()
            while (!parser.finished) {
                val line = readStream { source.readUtf8Line() } ?: break
                for (delta in parser.line(line)) think.feed(delta).takeIf { it.isNotEmpty() }?.let { send(it) }
            }
            parser.end()?.let { think.feed(it) }?.takeIf { it.isNotEmpty() }?.let { send(it) }
            think.finish().takeIf { it.isNotEmpty() }?.let { send(it) }
        } finally {
            closer.cancel()
            response.close()
        }
    }.flowOn(Dispatchers.IO)

    private fun endpoint(vararg path: String): HttpUrl {
        val segments = config.baseUrl.pathSegments.filter { it.isNotEmpty() }
        return config.baseUrl.newBuilder().encodedPath("/").apply { (segments + path).forEach { addPathSegment(it) } }.build()
    }

    private fun authorized(url: HttpUrl) = Request.Builder().url(url).apply {
        if (config.token.isNotEmpty()) header("Authorization", "Bearer ${config.token}")
    }

    private fun post(url: HttpUrl, body: RequestBody) = authorized(url).post(body)

    private suspend fun execute(
        request: Request,
        client: OkHttpClient,
        retries: Boolean,
        retryConnect: Boolean = false,
    ): Response = withContext(Dispatchers.IO) { send(request, client, retries, retryConnect) }

    private suspend fun send(request: Request, client: OkHttpClient, retries: Boolean, retryConnect: Boolean): Response {
        var attempt = 0
        while (true) {
            val failure = try {
                val response = client.newCall(request).await()
                if (response.isSuccessful) return response
                response.close()
                val kind = if (response.code == 401 || response.code == 403) ErrorKind.Auth else ErrorKind.Unknown
                val error = GatewayException(kind, "HTTP ${response.code}")
                if (response.code < 500) throw error
                error
            } catch (e: InterruptedIOException) {
                GatewayException(ErrorKind.Timeout, "Request timed out", e)
            } catch (e: IOException) {
                GatewayException(ErrorKind.Network, "Could not reach the server", e).also { if (!retryConnect) throw it }
            }
            if (!retries || attempt >= backoffMs.size) throw failure
            delay(backoffMs[attempt++])
        }
    }

    private suspend fun readJson(response: Response): JsonObject = withContext(Dispatchers.IO) {
        val text = response.use { readStream { it.body.string() } }
        try {
            JSON.parseToJsonElement(text).jsonObject
        } catch (e: IllegalArgumentException) {
            throw GatewayException(ErrorKind.Unknown, "Server answered with something that is not JSON", e)
        }
    }

    private inline fun <T> readStream(block: () -> T): T = try {
        block()
    } catch (e: InterruptedIOException) {
        throw GatewayException(ErrorKind.Timeout, "Response timed out", e)
    } catch (e: IOException) {
        throw GatewayException(ErrorKind.Network, "Connection dropped", e)
    }

    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val stream: Boolean = true,
        @SerialName("max_tokens") val maxTokens: Int = 4096,
        val temperature: Double = 0.3,
    )

    private companion object {
        val JSON = Json { encodeDefaults = true }
        val JSON_TYPE = "application/json".toMediaType()
        val WAV = "audio/wav".toMediaType()

        suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                    override fun onResponse(call: Call, response: Response) =
                        continuation.resume(response) { _, value, _ -> value.close() }
                },
            )
        }
    }
}
