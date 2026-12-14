// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.core.FeedPos
import app.nagisumi.core.media.core.security.PinHasher
import app.nagisumi.core.media.data.db.MediaEntity
import app.nagisumi.core.media.data.db.MediaKind
import app.nagisumi.core.media.data.db.isAudio
import app.nagisumi.core.media.data.db.isImage
import app.nagisumi.core.media.data.db.isRemote
import app.nagisumi.core.media.data.db.isVideo
import app.nagisumi.core.media.data.db.thumbModel
import app.nagisumi.core.media.data.prefs.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLogicTest {
    @Test fun mediaKindsAndHelpersMatchSourceBehaviour() {
        assertEquals(MediaKind.VIDEO, MediaKind.fromMime("video/mp4"))
        assertEquals(MediaKind.IMAGE, MediaKind.fromMime("image/jpeg"))
        assertEquals(MediaKind.AUDIO, MediaKind.fromMime("audio/flac"))
        assertNull(MediaKind.fromMime("application/pdf"))

        val video = media(kind = MediaKind.VIDEO.id, uri = "https://cloud.example.com/v")
        assertTrue(video.isVideo)
        assertFalse(video.isImage)
        assertFalse(video.isAudio)
        assertTrue(video.isRemote)
        assertEquals("https://cloud.example.com/v", video.thumbModel)
        assertEquals("content://offline", video.copy(localUri = "content://offline").thumbModel)
        assertEquals(
            "https://cloud.example.com/thumb",
            video.copy(
                localUri = "content://offline",
                thumbUri = "https://cloud.example.com/thumb",
            ).thumbModel,
        )
        assertTrue(media(kind = MediaKind.IMAGE.id).isImage)
        assertTrue(media(kind = MediaKind.AUDIO.id).isAudio)
    }

    @Test fun feedPositionRoundTripsAndRestoresById() {
        val saved = FeedPos(17L, 42L, 2)
        assertEquals(saved, FeedPos.decode(saved.encode()))
        assertNull(FeedPos.decode("garbage"))
        assertNull(FeedPos.decode(null))
        assertNull(FeedPos.decode("1,2"))
        assertEquals(0, FeedPos.startIndex(listOf(42L, 9L), -1L, saved, 17L))
        assertEquals(1, FeedPos.startIndex(listOf(8L, 42L), -1L, saved, 17L))
        assertEquals(0, FeedPos.startIndex(listOf(8L), -1L, saved, 17L))
        assertEquals(0, FeedPos.startIndex(listOf(8L), -1L, saved, 18L))
    }

    @Test fun pinHashingVerifiesWithoutStoringThePin() {
        val salt = ByteArray(16) { it.toByte() }
        val hashed = PinHasher.hash("2468", salt)
        assertFalse(hashed.hash.contains("2468"))
        assertTrue(PinHasher.verify("2468", hashed.salt, hashed.hash))
        assertFalse(PinHasher.verify("1357", hashed.salt, hashed.hash))
        assertFalse(PinHasher.verify("2468", "not-base64", hashed.hash))
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("12345678"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("12a4"))
    }

    @Test fun mediaSettingsDefaultsAndPinPresence() {
        val defaults = Settings()
        assertTrue(defaults.loopOne)
        assertTrue(defaults.showMusic)
        assertTrue(defaults.keepScreenOn)
        assertFalse(defaults.hideMusicDuplicates)
        assertFalse(defaults.hasPin)
        assertTrue(defaults.copy(pinSalt = "salt", pinHash = "hash").hasPin)
    }

    private fun media(
        kind: String,
        uri: String = "content://media/1",
    ) = MediaEntity(
        sourceId = 1,
        uri = uri,
        name = "item",
        relativePath = "",
        mime = "application/octet-stream",
        kind = kind,
        size = 10,
        dateModified = 20,
        dateAdded = 21,
    )
}
