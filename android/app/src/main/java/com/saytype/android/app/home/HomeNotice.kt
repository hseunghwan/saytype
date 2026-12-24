package com.saytype.android.app.home

import com.saytype.android.app.server.ServerCheck
import com.saytype.android.app.server.ServerProblem
import com.saytype.android.app.system.SystemStatus

sealed interface HomeNotice {
    data object SetupUnfinished : HomeNotice

    data object MicrophoneOff : HomeNotice

    data object KeyboardOff : HomeNotice

    data class Server(val problem: ServerProblem) : HomeNotice

    companion object {
        fun of(setupFinished: Boolean, system: SystemStatus, server: ServerCheck): List<HomeNotice> = listOfNotNull(
            SetupUnfinished.takeIf { !setupFinished },
            (server as? ServerCheck.Failed)?.let { Server(it.problem) },
            MicrophoneOff.takeIf { !system.microphone },
            KeyboardOff.takeIf { !system.keyboardEnabled },
        )
    }
}
