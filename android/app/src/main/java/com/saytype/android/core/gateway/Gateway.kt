package com.saytype.android.core.gateway

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.ErrorKind
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Role {
    @SerialName("system") System,
    @SerialName("user") User,
    @SerialName("assistant") Assistant,
}

@Serializable
data class ChatMessage(val role: Role, val content: String)

data class ServerHealth(val sttModel: String?, val sttLoaded: Boolean?, val llmModel: String?)

class GatewayException(val kind: ErrorKind, message: String, cause: Throwable? = null) : Exception(message, cause)

interface Gateway {
    suspend fun health(): ServerHealth

    suspend fun models(): List<String>

    suspend fun transcribe(wav: ByteArray, language: LanguageCode?, prompt: String?): String

    fun chat(messages: List<ChatMessage>): Flow<String>
}

suspend fun Gateway.complete(messages: List<ChatMessage>): String {
    val text = StringBuilder()
    chat(messages).collect { text.append(it) }
    return text.toString().trim().ifEmpty { throw GatewayException(ErrorKind.Unknown, "LLM returned an empty answer") }
}
