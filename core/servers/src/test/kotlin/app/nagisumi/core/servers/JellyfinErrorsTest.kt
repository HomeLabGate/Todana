// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers

import app.nagisumi.core.servers.remote.HttpException
import app.nagisumi.core.servers.remote.jellyfin.JellyfinErrors
import java.io.IOException
import java.net.ConnectException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinErrorsTest {
    @Test fun jellyfinErrorsHideRawExceptionText() {
        val raw = IOException("unexpected end of stream on http://192.0.2.10:8096/...")
        val msg = JellyfinErrors.friendly(raw)
        assertFalse(msg.contains("192.0.2.10"))
        assertFalse(msg.contains("unexpected"))
        assertTrue(
            JellyfinErrors.friendly(ConnectException("ECONNREFUSED 192.0.2.10"))
                .startsWith("Can't reach"),
        )
        assertTrue(
            JellyfinErrors.friendly(HttpException(401, "Jellyfin sign-in expired"))
                .contains("Sign in again"),
        )
        assertFalse(JellyfinErrors.friendly(HttpException(500, "boom")).contains("boom"))
        assertFalse(
            JellyfinErrors.friendly(IllegalStateException("NPE at Foo.kt:12")).contains("Foo"),
        )
    }
}
