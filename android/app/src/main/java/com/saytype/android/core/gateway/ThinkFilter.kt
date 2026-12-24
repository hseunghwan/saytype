package com.saytype.android.core.gateway

class ThinkFilter {
    private val pending = StringBuilder()
    private var thinking = false

    fun feed(chunk: String): String {
        pending.append(chunk)
        val out = StringBuilder()
        while (true) {
            val tag = if (thinking) CLOSE else OPEN
            val at = pending.indexOf(tag)
            if (at >= 0) {
                if (!thinking) out.append(pending, 0, at)
                pending.delete(0, at + tag.length)
                thinking = !thinking
                continue
            }
            val keep = partialTagSuffix(tag)
            if (!thinking) out.append(pending, 0, pending.length - keep)
            pending.delete(0, pending.length - keep)
            return out.toString()
        }
    }

    fun finish(): String = if (thinking) "" else pending.toString().also { pending.clear() }

    private fun partialTagSuffix(tag: String): Int {
        for (length in minOf(tag.length - 1, pending.length) downTo 1) {
            if (pending.endsWith(tag.substring(0, length))) return length
        }
        return 0
    }

    companion object {
        private const val OPEN = "<think>"
        private const val CLOSE = "</think>"

        fun strip(text: String): String = ThinkFilter().let { it.feed(text) + it.finish() }
    }
}
