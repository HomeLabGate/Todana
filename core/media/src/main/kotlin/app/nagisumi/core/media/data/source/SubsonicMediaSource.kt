// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import android.net.Uri
import app.nagisumi.core.media.data.db.MediaKind
import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.remote.music.MusicDates
import app.nagisumi.core.servers.remote.music.SubsonicClient
import okhttp3.OkHttpClient

/** A Subsonic music library with stable `subsonic:<account>/<songId>` item URIs. */
class SubsonicMediaSource(
    override val sourceId: Long,
    private val account: ServerAccount,
    private val client: SubsonicClient,
    private val http: OkHttpClient,
) : MediaSource {
    override val type = SourceType.SUBSONIC

    override fun scan(): Sequence<ScannedEntry> = client.songs().map { s ->
        val id = s.getString("id")
        val suffix = s.optString("suffix", "mp3")
        val title = s.optString("title", id)
        val artist = s.optString("artist").ifEmpty { null }
        val album = s.optString("album").ifEmpty { null }
        ScannedEntry(
            uri = "subsonic:${account.id}/$id",
            name = "$title.$suffix",
            relativePath = listOfNotNull(artist, album).joinToString("/"),
            mime = s.optString("contentType").ifEmpty { null }
                ?: MediaSource.resolveMime("x.$suffix", null)
                ?: "audio/mpeg",
            size = s.optLong("size"),
            dateModified = MusicDates.parseIso(s.optString("created")),
            kind = MediaKind.AUDIO,
            thumbUri = s.optString("coverArt").ifEmpty { null }
                ?.let { "subsonic-cover:${account.id}/$it" },
            remoteId = id,
            artist = artist,
            album = album,
            title = title,
            trackNo = s.optInt("track"),
            discNo = s.optInt("discNumber"),
            durationMs = s.optLong("duration") * 1000,
            remoteLiked = s.has("starred"),
        )
    }

    override fun playback(uri: String) = PlaybackRequest(Uri.parse(uri))

    override fun byteSource(uri: String, size: Long) =
        HttpByteSource(http, client.streamUrl(uri.substringAfterLast('/')), size)

    override fun delete(uri: String) = false

    override fun shareUri(uri: String): Uri? = null

    override fun setRemoteLiked(remoteId: String, liked: Boolean): Boolean =
        runCatching { client.star(remoteId, liked) }.isSuccess
}
