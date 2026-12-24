package com.saytype.android.app.server

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface ServerAddress {
    data class Valid(val url: String) : ServerAddress

    enum class Problem : ServerAddress { Empty, NotHttp, Malformed }

    companion object {
        private const val API_PATH = "/v1"
        private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://.*")

        fun parse(raw: String): ServerAddress {
            val text = raw.trim()
            if (text.isEmpty()) return Problem.Empty
            val scheme = SCHEME.matchEntire(text)?.groupValues?.get(1)?.lowercase()
            if (scheme != null && scheme != "http" && scheme != "https") return Problem.NotHttp
            if (text.any(Char::isWhitespace)) return Problem.Malformed
            val url = (if (scheme == null) "http://$text" else text).toHttpUrlOrNull() ?: return Problem.Malformed
            if (url.query != null || url.fragment != null || url.username.isNotEmpty()) return Problem.Malformed
            val path = url.encodedPath.trimEnd('/').ifEmpty { API_PATH }
            return Valid(url.newBuilder().encodedPath(path).build().toString())
        }
    }
}
