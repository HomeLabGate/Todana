// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class SafeLogRedactTest {
    @Test
    fun redactsHttpUrl() {
        assertEquals(
            "Open <url> now",
            SafeLog.redact("Open http://cloud.example.com/path now"),
        )
    }

    @Test
    fun redactsHttpsUrl() {
        assertEquals(
            "Open <url> now",
            SafeLog.redact("Open https://cloud.example.com/path?q=1 now"),
        )
    }

    @Test
    fun redactsEmail() {
        assertEquals(
            "Contact <email> for details",
            SafeLog.redact("Contact someone@example.com for details"),
        )
    }

    @Test
    fun redactsIpv4() {
        assertEquals(
            "Server <ip> is online",
            SafeLog.redact("Server 192.0.2.10 is online"),
        )
    }

    @Test
    fun redactsMixedText() {
        val input = "Visit https://cloud.example.com mail someone@example.com host 192.0.2.10"
        val expected = "Visit <url> mail <email> host <ip>"

        assertEquals(expected, SafeLog.redact(input))
    }

    @Test
    fun emptyTextRemainsEmpty() {
        assertEquals("", SafeLog.redact(""))
    }

    @Test
    fun textWithoutMatchesIsUnchanged() {
        assertEquals("Plain log message", SafeLog.redact("Plain log message"))
    }

    @Test
    fun loggingUsesSinkAndRedactsMessage() {
        val originalSink = SafeLog.sink
        val messages = mutableListOf<String>()

        try {
            SafeLog.sink = { message -> messages.add(message) }
            SafeLog.w("Test") { "Host 192.0.2.10" }

            assertEquals(listOf("W/Test: Host <ip>"), messages)
        } finally {
            SafeLog.sink = originalSink
        }
    }
}
