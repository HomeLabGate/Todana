// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import android.net.Uri
import app.nagisumi.core.media.data.db.MediaKind
import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.remote.music.JellyfinClient
import app.nagisumi.core.servers.remote.music.MusicDates
import okhttp3.OkHttpClient

/** A Jellyfin audio library with stable `jellyfin:<account>/<itemId>` item URIs. */
class JellyfinMediaSource(
    override val sourceId: Long,
    private val account: ServerAccount,
    private val client: JellyfinClient,
    private val http: OkHttpClient,
) : MediaSource {
    override val type = SourceType.JELLYFIN

    override fun scan(): Sequence<ScannedEntry> = sequence {
        var start = 0
        while (true) {
            val page = client.items(start, 500)
            val items = page.optJSONArray("Items") ?: break
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val id = item.getString("Id")
                val container = item.optString("Container", "mp3").substringBefore(',')
                val artist = item.optString("AlbumArtist").ifEmpty { null }
                    ?: item.optJSONArray("Artists")?.optString(0)?.ifEmpty { null }
                val album = item.optString("Album").ifEmpty { null }
                val title = item.optString("Name", id)
                val hasOwnImage = item.optJSONObject("ImageTags")?.has("Primary") == true
                val imageId = if (hasOwnImage) {
                    id
                } else {
                    item.optString("AlbumId").ifEmpty { null }
                        ?.takeIf { item.has("AlbumPrimaryImageTag") }
                }
                yield(
                    ScannedEntry(
                        uri = "jellyfin:${account.id}/$id",
                        name = "$title.$container",
                        relativePath = listOfNotNull(artist, album).joinToString("/"),
                        mime = MediaSource.resolveMime("x.$container", null) ?: "audio/mpeg",
                        size = item.optJSONArray("MediaSources")?.optJSONObject(0)
                            ?.optLong("Size") ?: 0L,
                        dateModified = MusicDates.parseIso(item.optString("DateCreated")),
                        kind = MediaKind.AUDIO,
                        thumbUri = imageId?.let { "jellyfin-img:${account.id}/$it" },
                        remoteId = id,
                        artist = artist,
                        album = album,
                        title = title,
                        trackNo = item.optInt("IndexNumber"),
                        discNo = item.optInt("ParentIndexNumber"),
                        durationMs = item.optLong("RunTimeTicks") / 10_000,
                        remoteLiked = item.optJSONObject("UserData")?.optBoolean("IsFavorite"),
                    ),
                )
            }
            start += items.length()
            val total = page.optInt("TotalRecordCount", start)
            if (items.length() < 500 || start >= total) break
        }
    }

    override fun playback(uri: String) = PlaybackRequest(Uri.parse(uri))

    override fun byteSource(uri: String, size: Long) =
        HttpByteSource(http, client.streamUrl(uri.substringAfterLast('/')), size)

    override fun delete(uri: String) = false

    override fun shareUri(uri: String): Uri? = null

    override fun setRemoteLiked(remoteId: String, liked: Boolean): Boolean =
        runCatching { client.favorite(remoteId, liked) }.isSuccess
}
