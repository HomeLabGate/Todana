// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import android.net.Uri
import app.nagisumi.core.media.core.hash.DuplicateFinder
import app.nagisumi.core.media.data.db.MediaKind

/** Kinds of media sources. Stored as [id] in `sources.type`. */
enum class SourceType(val id: String) {
    /** A local folder picked with the Storage Access Framework (persistable tree URI). */
    SAF_TREE("saf"),

    /** A local folder read directly with java.io.File (needs optional all-files access). */
    FILE("file"),

    /** A Nextcloud/WebDAV folder, streamed over HTTPS with auth headers. */
    WEBDAV("webdav"),

    /** A Subsonic/OpenSubsonic music server (Navidrome, Nextcloud Music, Airsonic, Gonic). */
    SUBSONIC("subsonic"),

    /** A Jellyfin server's music library. */
    JELLYFIN("jellyfin"),

    /** A folder on an SFTP server, streamed via `rfs://` URIs. */
    SFTP("sftp"),

    /** A folder on an SMB2/3 share, streamed via `rfs://` URIs. */
    SMB("smb");

    companion object {
        fun from(id: String): SourceType = entries.firstOrNull { it.id == id } ?: SAF_TREE
    }
}

/** One file found while scanning a source. */
data class ScannedEntry(
    val uri: String,
    val name: String,
    val relativePath: String,
    val mime: String,
    val size: Long,
    val dateModified: Long,
    val kind: MediaKind,
    /** Server preview / cover art URL, if the source has one. */
    val thumbUri: String? = null,
    val remoteId: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val title: String? = null,
    val trackNo: Int = 0,
    /** Disc number (0 = unknown), to distinguish same-numbered tracks across discs. */
    val discNo: Int = 0,
    val durationMs: Long = 0,
    /** Server-side favourite; null when the source has none. */
    val remoteLiked: Boolean? = null,
)

/** How a player should open an item, including authentication headers for remote HTTP streams. */
data class PlaybackRequest(
    val uri: Uri,
    val headers: Map<String, String> = emptyMap(),
)

/** Common read interface for local and remote libraries; callers do not care where bytes live. */
interface MediaSource {
    val sourceId: Long
    val type: SourceType

    /** Recursively walks the source. Blocking; call off the main thread. */
    fun scan(): Sequence<ScannedEntry>

    fun playback(uri: String): PlaybackRequest

    /** Random-access bytes for hashing (duplicate finder). */
    fun byteSource(uri: String, size: Long): DuplicateFinder.ByteSource

    /** Deletes the underlying file. Returns true on success. */
    fun delete(uri: String): Boolean

    /** A URI other apps can read, or null if the item must be fetched first. */
    fun shareUri(uri: String): Uri?

    /** Mirrors a like to the server. Returns false if unsupported or the request failed. */
    fun setRemoteLiked(remoteId: String, liked: Boolean): Boolean = false

    companion object {
        val VIDEO_EXT = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "avi", "ts")
        val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "avif", "bmp")
        val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")

        /** Resolves a usable MIME type when providers report only `application/octet-stream`. */
        fun resolveMime(name: String, reported: String?): String? {
            val r = reported?.lowercase()
            if (r != null && (r.startsWith("video/") || r.startsWith("image/") ||
                    r.startsWith("audio/"))
            ) {
                return r
            }
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext in VIDEO_EXT -> if (ext == "mov") "video/quicktime" else "video/$ext"
                ext in IMAGE_EXT -> if (ext == "jpg") "image/jpeg" else "image/$ext"
                ext in AUDIO_EXT -> if (ext == "mp3") "audio/mpeg" else "audio/$ext"
                else -> null
            }
        }
    }
}
