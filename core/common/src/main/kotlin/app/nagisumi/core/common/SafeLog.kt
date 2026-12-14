// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.common

object SafeLog {
    private val urlRegex = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
    private val emailRegex = Regex(
        """\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""",
    )
    private val ipv4Regex = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")

    @Volatile
    var sink: (String) -> Unit = { message -> println(message) }

    fun d(tag: String, msg: () -> String) = write("D", tag, msg)

    fun i(tag: String, msg: () -> String) = write("I", tag, msg)

    fun w(tag: String, msg: () -> String) = write("W", tag, msg)

    fun e(tag: String, msg: () -> String) = write("E", tag, msg)

    fun redact(value: String): String {
        // URLs go first so any address they contain is hidden with the whole URL.
        val withoutUrls = urlRegex.replace(value, "<url>")
        val withoutEmails = emailRegex.replace(withoutUrls, "<email>")
        return ipv4Regex.replace(withoutEmails, "<ip>")
    }

    private fun write(level: String, tag: String, msg: () -> String) {
        sink("$level/$tag: ${redact(msg())}")
    }
}
