package com.saytype.android.app

import com.saytype.android.app.home.HomeNotice
import com.saytype.android.app.server.ServerAddress
import com.saytype.android.app.server.ServerCheck
import com.saytype.android.app.server.ServerProblem
import com.saytype.android.app.server.checkServer
import com.saytype.android.app.system.SystemStatus
import com.saytype.android.core.gateway.GatewayConfig
import com.saytype.android.core.gateway.OkHttpGateway
import com.saytype.android.core.settings.ServerSettings
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerTest {
    private fun valid(raw: String) = (ServerAddress.parse(raw) as ServerAddress.Valid).url

    @Test
    fun addressesAreCompletedAndTidied() {
        assertEquals("http://100.64.0.1:8787/v1", valid(" http://100.64.0.1:8787/v1/ "))
        assertEquals("http://my-pc:8787/v1", valid("my-pc:8787"))
        assertEquals("http://10.0.2.2:8787/v1", valid("10.0.2.2:8787/"))
        assertEquals("https://pc.example.ts.net/v1", valid("https://pc.example.ts.net"))
        assertEquals("http://pc/openai/v1", valid("http://pc/openai/v1"))
    }

    @Test
    fun badAddressesAreExplained() {
        assertEquals(ServerAddress.Problem.Empty, ServerAddress.parse("  "))
        assertEquals(ServerAddress.Problem.NotHttp, ServerAddress.parse("ftp://pc/v1"))
        listOf("http://", "http://pc:99999/v1", "my pc:8787", "http://pc/v1?token=a", "http://me@pc/v1").forEach {
            assertEquals(it, ServerAddress.Problem.Malformed, ServerAddress.parse(it))
        }
    }

    private fun check(token: String = "right", path: String = "/v1", health: String = HEALTHY): ServerCheck {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.url.encodedPath == "/health" -> MockResponse(body = health)
                request.url.encodedPath != "/v1/models" -> MockResponse(code = 404)
                request.headers["Authorization"] != "Bearer right" -> MockResponse(code = 401)
                else -> MockResponse(body = """{"data":[]}""")
            }
        }
        server.start()
        return server.use { runBlocking { checkServer(ServerSettings("http://127.0.0.1:${it.port}$path", token), ::connect) } }
    }

    private fun connect(server: ServerSettings) =
        OkHttpGateway(GatewayConfig.parse(server.baseUrl, server.token, server.sttModel, server.llmModel))

    @Test
    fun eachFailureHasItsOwnAnswer() {
        assertEquals(ServerCheck.Ready("large-v3-turbo", "haiku"), check())
        assertEquals(ServerCheck.Failed(ServerProblem.WrongToken), check(token = "wrong"))
        assertEquals(ServerCheck.Failed(ServerProblem.NoToken), check(token = " "))
        assertEquals(ServerCheck.Failed(ServerProblem.WrongAddress), check(path = "/api"))
        assertEquals(ServerCheck.Failed(ServerProblem.WrongAddress), check(health = "<html>router</html>"))
        assertEquals(ServerCheck.Failed(ServerProblem.WrongAddress), check(health = """{"status":"ok"}"""))
        assertEquals(ServerCheck.Failed(ServerProblem.ModelNotLoaded), check(health = HEALTHY.replace("true", "false")))
    }

    @Test
    fun aClosedPortIsUnreachable() {
        val port = MockWebServer().run {
            start()
            port.also { close() }
        }
        val result = runBlocking { checkServer(ServerSettings("http://127.0.0.1:$port/v1", "right"), ::connect) }
        assertEquals(ServerCheck.Failed(ServerProblem.Unreachable), result)
    }

    @Test
    fun homeListsOnlyWhatNeedsFixing() {
        val working = SystemStatus(microphone = true, keyboardEnabled = true)
        assertEquals(emptyList<HomeNotice>(), HomeNotice.of(true, working, ServerCheck.Ready("a", "b")))
        assertEquals(emptyList<HomeNotice>(), HomeNotice.of(true, working, ServerCheck.Running))
        assertEquals(
            listOf(HomeNotice.SetupUnfinished, HomeNotice.Server(ServerProblem.WrongToken), HomeNotice.MicrophoneOff, HomeNotice.KeyboardOff),
            HomeNotice.of(false, SystemStatus(), ServerCheck.Failed(ServerProblem.WrongToken)),
        )
    }

    private companion object {
        const val HEALTHY = """{"status":"ok","stt_model":"large-v3-turbo","stt_loaded":true,"llm_model":"haiku"}"""
    }
}
