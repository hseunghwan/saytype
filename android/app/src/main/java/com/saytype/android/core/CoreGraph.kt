package com.saytype.android.core

import android.content.Context
import android.os.SystemClock
import com.saytype.android.core.audio.audioRecorder
import com.saytype.android.core.dictionary.DictionaryLearner
import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayConfig
import com.saytype.android.core.gateway.OkHttpGateway
import com.saytype.android.core.gateway.complete
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.session.VoiceSessionController
import com.saytype.android.core.settings.Settings
import com.saytype.android.core.settings.SettingsRepository
import com.saytype.android.core.storage.DictionaryRepository
import com.saytype.android.core.storage.HistoryRepository
import com.saytype.android.core.storage.OtDatabase
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale

class CoreGraph(context: Context) {
    private val app = context.applicationContext
    private val http = OkHttpClient()

    val scope = MainScope()
    val settingsRepository = SettingsRepository.create(app)
    val settings: StateFlow<Settings> = settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, Settings())
    private val database = OtDatabase.create(app)
    val history = HistoryRepository(database.history())
    val dictionary = DictionaryRepository(database.dictionary())
    val audioDir = File(app.filesDir, "audio")

    val controller = VoiceSessionController(
        scope = scope,
        recorder = audioRecorder(app, audioDir),
        settings = settings,
        gateway = ::gateway,
        history = history,
        dictionary = dictionary,
        clock = SystemClock::elapsedRealtime,
    )

    val learner = DictionaryLearner { gateway().complete(it) }

    init {
        scope.launch {
            history.sweep(settingsRepository.current().retention, System.currentTimeMillis())
        }
    }

    suspend fun gateway(): Gateway {
        val server = settingsRepository.current().server
        return OkHttpGateway(GatewayConfig.parse(server.baseUrl, server.token, server.sttModel, server.llmModel), http)
    }

    fun uiLanguage(settings: Settings): UiLanguage =
        settings.uiLanguage ?: if (Locale.getDefault().language == UiLanguage.Ko.code) UiLanguage.Ko else UiLanguage.En
}
