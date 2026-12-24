package com.saytype.android.app.server

import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.settings.ServerSettings

enum class ServerProblem { BadAddress, Unreachable, WrongAddress, ModelNotLoaded, NoToken, WrongToken }

sealed interface ServerCheck {
    data object Unknown : ServerCheck

    data object Running : ServerCheck

    data class Ready(val sttModel: String?, val llmModel: String?) : ServerCheck

    data class Failed(val problem: ServerProblem) : ServerCheck
}

suspend fun checkServer(server: ServerSettings, connect: (ServerSettings) -> Gateway): ServerCheck {
    if (ServerAddress.parse(server.baseUrl) !is ServerAddress.Valid) return ServerCheck.Failed(ServerProblem.BadAddress)
    return try {
        val gateway = connect(server)
        val health = gateway.health()
        when {
            health.sttModel == null && health.sttLoaded == null -> ServerCheck.Failed(ServerProblem.WrongAddress)
            server.token.isBlank() -> ServerCheck.Failed(ServerProblem.NoToken)
            else -> {
                gateway.models()
                if (health.sttLoaded == false) {
                    ServerCheck.Failed(ServerProblem.ModelNotLoaded)
                } else {
                    ServerCheck.Ready(health.sttModel, health.llmModel)
                }
            }
        }
    } catch (e: GatewayException) {
        ServerCheck.Failed(
            when (e.kind) {
                ErrorKind.Network, ErrorKind.Timeout -> ServerProblem.Unreachable
                ErrorKind.Auth -> ServerProblem.WrongToken
                else -> ServerProblem.WrongAddress
            },
        )
    }
}
