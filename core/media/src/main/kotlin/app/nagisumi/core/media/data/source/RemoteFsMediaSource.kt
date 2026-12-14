// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import android.net.Uri
import app.nagisumi.core.media.core.hash.DuplicateFinder
import app.nagisumi.core.media.data.db.MediaKind
import app.nagisumi.core.servers.remote.fs.RemotePaths
import app.nagisumi.core.servers.remote.fs.RemoteStorage
import java.io.IOException
import java.io.InputStream

/** An SFTP/SMB folder scanned recursively and streamed through stable `rfs://` URIs. */
class RemoteFsMediaSource(
    override val sourceId: Long,
    override val type: SourceType,
    private val accountId: String,
    private val root: String,
    private val storage: RemoteStorage,
    private val includeAudio: Boolean,
) : MediaSource {
    override fun scan(): Sequence<ScannedEntry> = sequence {
        val rootPath = RemotePaths.normalize(root)
        val queue = ArrayDeque<Pair<String, Int>>().apply { add(rootPath to 0) }
        while (queue.isNotEmpty()) {
            val (dir, depth) = queue.removeFirst()
            val children = runCatching { storage.use(accountId) { it.list(dir) } }
                .getOrElse { if (depth == 0) throw it else emptyList() }
            for (e in children) {
                if (e.name.startsWith(".")) continue
                if (e.isDir) {
                    if (depth < 16) queue.add(e.path to depth + 1)
                    continue
                }
                val mime = MediaSource.resolveMime(e.name, null) ?: continue
                val kind = MediaKind.fromMime(mime) ?: continue
                if (kind == MediaKind.AUDIO && !includeAudio) continue
                val uri = RemotePaths.uri(accountId, e.path)
                yield(
                    ScannedEntry(
                        uri = uri,
                        name = e.name,
                        relativePath = RemotePaths.parent(e.path)
                            .removePrefix(rootPath).trim('/'),
                        mime = mime,
                        size = e.size,
                        dateModified = e.modified,
                        kind = kind,
                        thumbUri = if (kind == MediaKind.IMAGE) uri else null,
                    ),
                )
            }
        }
    }

    override fun playback(uri: String) = PlaybackRequest(Uri.parse(uri))

    override fun byteSource(uri: String, size: Long): DuplicateFinder.ByteSource {
        val (acc, path) = RemotePaths.parse(uri) ?: throw IOException("Bad remote URI")
        return object : DuplicateFinder.ByteSource {
            override val size = size

            override fun readRange(offset: Long, length: Int): ByteArray = storage.use(acc) { fs ->
                fs.openRead(path, offset).use { s ->
                    val out = ByteArray(length)
                    var got = 0
                    while (got < length) {
                        val n = s.read(out, got, length - got)
                        if (n < 0) break
                        got += n
                    }
                    if (got == length) out else out.copyOf(got)
                }
            }

            override fun openStream(): InputStream = storage.use(acc) { it.openRead(path) }
        }
    }

    override fun delete(uri: String): Boolean {
        val (acc, path) = RemotePaths.parse(uri) ?: return false
        return runCatching {
            storage.use(acc) { it.delete(path, false) }
            true
        }.getOrDefault(false)
    }

    override fun shareUri(uri: String): Uri? = null
}
