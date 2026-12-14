// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.data.source.HttpByteSource
import app.nagisumi.core.media.data.source.MediaSource
import app.nagisumi.core.media.data.source.SourceType
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSourceTest {
    @Test
    fun resolvesMimeFromProviderOrExtension() {
        assertEquals("video/custom", MediaSource.resolveMime("x.bin", "video/custom"))
        assertEquals("image/jpeg", MediaSource.resolveMime("PHOTO.JPG", null))
        assertEquals("image/jpeg", MediaSource.resolveMime("photo.jpg", "application/octet-stream"))
        assertEquals("video/quicktime", MediaSource.resolveMime("clip.mov", null))
        assertEquals("audio/mpeg", MediaSource.resolveMime("song.mp3", null))
        assertEquals("audio/flac", MediaSource.resolveMime("song.flac", ""))
        assertNull(MediaSource.resolveMime("document.pdf", "application/pdf"))
    }

    @Test
    fun sourceTypesRoundTripAndUnknownDefaultsToSaf() {
        SourceType.entries.forEach { assertEquals(it, SourceType.from(it.id)) }
        assertEquals(SourceType.SAF_TREE, SourceType.from("unknown"))
    }

    @Test
    fun httpByteSourceRequestsTheExactRange() {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(206).body("bcde").build())
        server.start()
        server.use {
            val source = HttpByteSource(OkHttpClient(), server.url("/media").toString(), 10)
            assertArrayEquals("bcde".toByteArray(), source.readRange(1, 4))
            assertEquals("bytes=1-4", server.takeRequest().headers["Range"])
        }
    }

    @Test
    fun httpByteSourceReturnsEmptyBytesForFailedRange() {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(416).build())
        server.start()
        server.use {
            val source = HttpByteSource(OkHttpClient(), server.url("/media").toString(), 10)
            assertArrayEquals(ByteArray(0), source.readRange(20, 4))
        }
    }
}
