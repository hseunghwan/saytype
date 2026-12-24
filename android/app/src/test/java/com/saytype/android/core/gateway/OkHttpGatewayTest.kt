package com.saytype.android.core.gateway

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.ErrorKind
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

class OkHttpGatewayTest {
    private val server = MockWebServer()
    private lateinit var gateway: OkHttpGateway

    @Before
    fun setUp() {
        server.start()
        gateway = gatewayFor(server.url("/v1").toString())
    }

    @After
    fun tearDown() = server.close()

    private fun gatewayFor(baseUrl: String) = OkHttpGateway(
        GatewayConfig.parse(baseUrl, " secret-token ", "whisper-1", "default"),
        backoffMs = listOf(10, 20),
        sttTimeout = 400.milliseconds,
        chatTimeout = 400.milliseconds,
    )

    private fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    private fun sse(vararg events: String) = MockResponse.Builder()
        .setHeader("Content-Type", "text/event-stream")
        .body(events.joinToString("") { "data: $it\n\n" })
        .build()

    private fun chunk(content: String?, finish: String? = null): String {
        val delta = if (content == null) "{}" else "{\"content\":${JsonPrimitive(content)}}"
        val reason = finish?.let { "\"$it\"" } ?: "null"
        return "{\"choices\":[{\"index\":0,\"delta\":$delta,\"finish_reason\":$reason}]}"
    }

    private inline fun expectKind(kind: ErrorKind, block: () -> Unit) {
        try {
            block()
            fail("expected GatewayException($kind)")
        } catch (e: GatewayException) {
            assertEquals(kind, e.kind)
        }
    }

    private fun RecordedRequest.bodyText() = body!!.utf8()

    private fun parts(request: RecordedRequest): List<Pair<String, String>> {
        val boundary = request.headers["Content-Type"]!!.substringAfter("boundary=")
        return request.bodyText().split("--$boundary").drop(1).dropLast(1).map { part ->
            val (head, body) = part.trim('\r', '\n').split("\r\n\r\n", limit = 2)
            head to body
        }
    }

    @Test
    fun transcribeSendsBearerAndMultipartFieldsInOrder() = runBlocking {
        server.enqueue(json("""{"text":"  hello world \n"}"""))

        val text = gateway.transcribe(byteArrayOf(1, 2, 3), LanguageCode("pt-BR"), "Kotlin, SayType")

        assertEquals("hello world", text)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/audio/transcriptions", request.url.encodedPath)
        assertEquals("Bearer secret-token", request.headers["Authorization"])
        val parts = parts(request)
        assertEquals(4, parts.size)
        assertTrue(parts[0].first.contains("name=\"model\""))
        assertEquals("whisper-1", parts[0].second)
        assertTrue(parts[1].first.contains("name=\"file\"; filename=\"audio.wav\""))
        assertTrue(parts[1].first.contains("Content-Type: audio/wav"))
        assertTrue(parts[2].first.contains("name=\"language\""))
        assertEquals("pt", parts[2].second)
        assertTrue(parts[3].first.contains("name=\"prompt\""))
        assertEquals("Kotlin, SayType", parts[3].second)
    }

    @Test
    fun transcribeOmitsLanguageAndPromptWhenUnset() = runBlocking {
        server.enqueue(json("""{"text":"hi"}"""))
        gateway.transcribe(byteArrayOf(0), null, " ")
        val names = parts(server.takeRequest()).map { it.first.substringAfter("name=\"").substringBefore('"') }
        assertEquals(listOf("model", "file"), names)
    }

    @Test
    fun transcribeRetriesServerErrorsWithBackoff() = runBlocking {
        server.enqueue(json("{}", 502))
        server.enqueue(json("{}", 500))
        server.enqueue(json("""{"text":"ok"}"""))
        assertEquals("ok", gateway.transcribe(byteArrayOf(0), null, null))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun transcribeGivesUpAfterThreeServerErrors() = runBlocking {
        repeat(4) { server.enqueue(json("{}", 503)) }
        expectKind(ErrorKind.Unknown) { gateway.transcribe(byteArrayOf(0), null, null) }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun unauthorizedMapsToAuthWithoutRetry() = runBlocking {
        server.enqueue(json("""{"error":{"message":"bad token"}}""", 401))
        server.enqueue(json("""{"text":"never"}"""))
        expectKind(ErrorKind.Auth) { gateway.transcribe(byteArrayOf(0), null, null) }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun forbiddenMapsToAuth() = runBlocking {
        server.enqueue(json("{}", 403))
        expectKind(ErrorKind.Auth) { gateway.chat(listOf(ChatMessage(Role.User, "x"))).toList() }
    }

    @Test
    fun clientErrorIsNotRetried() = runBlocking {
        server.enqueue(json("{}", 400))
        expectKind(ErrorKind.Unknown) { gateway.transcribe(byteArrayOf(0), null, null) }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun timeoutIsRetriedThenReportedAsTimeout() = runBlocking {
        repeat(3) { server.enqueue(MockResponse.Builder().headersDelay(1, TimeUnit.SECONDS).body("{}").build()) }
        expectKind(ErrorKind.Timeout) { gateway.transcribe(byteArrayOf(0), null, null) }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun unreachableServerIsNetworkError() = runBlocking {
        val url = server.url("/v1").toString()
        server.close()
        expectKind(ErrorKind.Network) { gatewayFor(url).transcribe(byteArrayOf(0), null, null) }
    }

    @Test
    fun malformedTranscriptionBodiesAreUnknown() = runBlocking {
        for (body in listOf("not json", """{"text":null}""", """{"text":3}""", """{"error":"x","text":"y"}""")) {
            server.enqueue(json(body))
            expectKind(ErrorKind.Unknown) { gateway.transcribe(byteArrayOf(0), null, null) }
        }
    }

    @Test
    fun chatPostsOpenAiStreamingBodyAndYieldsDeltas() = runBlocking {
        server.enqueue(sse(chunk(""), chunk("Hel"), chunk("lo."), chunk(null, "stop"), "[DONE]"))
        val messages = listOf(ChatMessage(Role.System, "sys"), ChatMessage(Role.User, "<transcription>\nhi\n</transcription>"))

        val deltas = gateway.chat(messages).toList()

        assertEquals(listOf("Hel", "lo."), deltas)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.url.encodedPath)
        assertEquals("Bearer secret-token", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.bodyText()).jsonObject
        assertEquals(
            Json.parseToJsonElement(
                """{"model":"default","messages":[{"role":"system","content":"sys"},""" +
                    """{"role":"user","content":"<transcription>\nhi\n</transcription>"}],""" +
                    """"stream":true,"max_tokens":4096,"temperature":0.3}""",
            ),
            body,
        )
    }

    @Test
    fun sseCommentsMultilineDataAndCrlfAreHandled() = runBlocking {
        val raw = "\uFEFF: keep-alive\r\n" +
            "data: {\"choices\":[{\"delta\":\r\n" +
            "data: {\"content\":\"a\"}}]}\r\n\r\n" +
            "event: ignored\r\ndata:" + chunk("b") + "\r\n\r\n" +
            "data: [DONE]\r\n\r\n"
        server.enqueue(MockResponse.Builder().body(raw).build())
        assertEquals("ab", gateway.chat(emptyList()).toList().joinToString(""))
    }

    @Test
    fun streamStopsAtFinishReasonStopEvenWithoutDone() = runBlocking {
        server.enqueue(sse(chunk("x", "stop"), chunk("ignored")))
        assertEquals(listOf("x"), gateway.chat(emptyList()).toList())
    }

    @Test
    fun truncatedStreamIsAnError() = runBlocking {
        server.enqueue(sse(chunk("partial")))
        expectKind(ErrorKind.Network) { gateway.chat(emptyList()).toList() }
    }

    @Test
    fun lengthFinishIsAnError() = runBlocking {
        server.enqueue(sse(chunk("cut", "length"), "[DONE]"))
        expectKind(ErrorKind.Unknown) { gateway.chat(emptyList()).toList() }
    }

    @Test
    fun errorEventMidStreamIsAnError() = runBlocking {
        server.enqueue(sse(chunk("a"), """{"error":{"message":"claude CLI error"}}""", "[DONE]"))
        expectKind(ErrorKind.Unknown) { gateway.chat(emptyList()).toList() }
    }

    @Test
    fun invalidEventJsonIsAnError() = runBlocking {
        server.enqueue(sse("{nope", "[DONE]"))
        expectKind(ErrorKind.Unknown) { gateway.chat(emptyList()).toList() }
    }

    @Test
    fun chatRetriesBeforeStreamingStarts() = runBlocking {
        server.enqueue(json("{}", 503))
        server.enqueue(sse(chunk("ok", "stop")))
        assertEquals(listOf("ok"), gateway.chat(emptyList()).toList())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun completeStripsThinkBlocksSplitAcrossChunksAndTrims() = runBlocking {
        server.enqueue(sse(chunk("<thi"), chunk("nk>plan the"), chunk(" answer</th"), chunk("ink>\n  Final "), chunk("text. ", "stop")))
        assertEquals("Final text.", gateway.complete(emptyList()))
    }

    @Test
    fun completeRejectsAnEmptyAnswer() = runBlocking {
        server.enqueue(sse(chunk("<think>only thinking</think>  "), "[DONE]"))
        expectKind(ErrorKind.Unknown) { gateway.complete(emptyList()) }
    }

    @Test
    fun reasoningIsUsedWhenThereIsNoContent() = runBlocking {
        server.enqueue(sse("""{"choices":[{"delta":{"reasoning_content":"Answer."},"finish_reason":null}]}""", "[DONE]"))
        assertEquals("Answer.", gateway.complete(emptyList()))
    }

    @Test
    fun healthIsServedFromTheRootWithoutAuth() = runBlocking {
        server.enqueue(json("""{"status":"ok","stt_model":"large-v3","stt_loaded":true,"llm_backend":"claude","llm_model":"sonnet"}"""))
        assertEquals(ServerHealth("large-v3", true, "sonnet"), gateway.health())
        val request = server.takeRequest()
        assertEquals("/health", request.url.encodedPath)
        assertNull(request.headers["Authorization"])
    }

    @Test
    fun modelsListsIds() = runBlocking {
        server.enqueue(json("""{"object":"list","data":[{"id":"a"},{"id":"b"}]}"""))
        assertEquals(listOf("a", "b"), gateway.models())
        assertEquals("/v1/models", server.takeRequest().url.encodedPath)
    }

    @Test
    fun trailingSlashInBaseUrlIsIgnored() = runBlocking {
        val slashed = gatewayFor(server.url("/v1/").toString())
        server.enqueue(json("""{"text":"x"}"""))
        slashed.transcribe(byteArrayOf(0), null, null)
        assertEquals("/v1/audio/transcriptions", server.takeRequest().url.encodedPath)
    }

    @Test
    fun invalidBaseUrlIsRejectedAtTheBoundary() {
        expectKind(ErrorKind.Network) { GatewayConfig.parse("ftp://host/v1", "", "m", "m") }
    }

    @Test
    fun errorResponsesAreNotClosedOnTheCallersThread() {
        val closedOn = mutableListOf<Thread>()
        val client = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun callEnd(call: Call) {
                closedOn += Thread.currentThread()
            }
        }).build()
        server.enqueue(json("{\"error\":\"no\"}", code = 401))
        val config = GatewayConfig.parse(server.url("/v1").toString(), "bad", "whisper-1", "default")
        expectKind(ErrorKind.Auth) { runBlocking { OkHttpGateway(config, client).models() } }
        assertEquals(1, closedOn.size)
        assertNotEquals(Thread.currentThread(), closedOn.single())
    }
}
