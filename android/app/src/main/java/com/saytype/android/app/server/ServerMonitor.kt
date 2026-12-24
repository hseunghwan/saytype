package com.saytype.android.app.server

import com.saytype.android.core.gateway.GatewayConfig
import com.saytype.android.core.gateway.OkHttpGateway
import com.saytype.android.core.settings.ServerSettings
import com.saytype.android.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class ServerMonitor(private val scope: CoroutineScope, private val settings: SettingsRepository) {
    private val http = OkHttpClient()
    private val _check = MutableStateFlow<ServerCheck>(ServerCheck.Unknown)
    val check: StateFlow<ServerCheck> = _check.asStateFlow()

    private var job: Job? = null

    fun refresh() = run(quiet = true) { settings.current().server }

    fun saveAndTest(server: ServerSettings) = run(quiet = false) {
        settings.update { it.copy(server = server) }.server
    }

    private fun run(quiet: Boolean, server: suspend () -> ServerSettings) {
        job?.cancel()
        job = scope.launch {
            val target = server()
            if (!quiet || _check.value !is ServerCheck.Ready) _check.value = ServerCheck.Running
            _check.value = checkServer(target, ::connect)
        }
    }

    private fun connect(server: ServerSettings) =
        OkHttpGateway(GatewayConfig.parse(server.baseUrl, server.token, server.sttModel, server.llmModel), http)
}
