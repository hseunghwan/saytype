package com.saytype.android.core.gateway

import com.saytype.android.core.session.ErrorKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

class ChatStreamParser {
    private val data = StringBuilder()
    private var hasData = false
    private var firstLine = true
    private var content = false
    private val reasoning = StringBuilder()

    var finished = false
        private set

    fun line(raw: String): List<String> {
        val line = if (firstLine) raw.removePrefix("\uFEFF") else raw
        firstLine = false
        if (line.isEmpty()) return dispatch()
        if (line.startsWith(":")) return emptyList()
        val field = line.substringBefore(':')
        if (field == "data") {
            if (hasData) data.append('\n')
            data.append(line.substringAfter(':', "").removePrefix(" "))
            hasData = true
        }
        return emptyList()
    }

    fun end(): String? {
        if (!finished) throw GatewayException(ErrorKind.Network, "LLM stream is incomplete")
        return if (!content && reasoning.isNotBlank()) reasoning.toString() else null
    }

    private fun dispatch(): List<String> {
        val event = data.toString()
        data.clear()
        val had = hasData
        hasData = false
        if (!had || event.isEmpty() || finished) return emptyList()
        if (event == "[DONE]") {
            finished = true
            return emptyList()
        }
        val obj = try {
            Json.parseToJsonElement(event).jsonObject
        } catch (e: IllegalArgumentException) {
            throw GatewayException(ErrorKind.Unknown, "Invalid LLM stream event", e)
        }
        val error = obj["error"]
        if (error != null && error != JsonNull) throw GatewayException(ErrorKind.Unknown, "LLM stream reported an error")
        val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return emptyList()
        when (val reason = (choice["finish_reason"] as? JsonPrimitive)?.contentOrNull) {
            null -> Unit
            "stop" -> finished = true
            "length" -> throw GatewayException(ErrorKind.Unknown, "LLM response was truncated")
            else -> throw GatewayException(ErrorKind.Unknown, "LLM stopped with $reason")
        }
        val delta = choice["delta"] as? JsonObject ?: return emptyList()
        (delta["reasoning_content"] as? JsonPrimitive)?.contentOrNull?.let { reasoning.append(it) }
        val text = (delta["content"] as? JsonPrimitive)?.contentOrNull
        if (text.isNullOrEmpty()) return emptyList()
        content = true
        return listOf(text)
    }
}
