// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote.fs

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import java.io.IOException
import java.io.InputStream
import okio.buffer
import okio.source

/** Media3 data source for `rfs://` URIs: seeks by re-opening at the requested offset. */
@OptIn(UnstableApi::class)
class RemoteFsDataSource(private val storage: RemoteStorage) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var input: InputStream? = null
    private var remaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val (acc, path) = RemotePaths.parse(dataSpec.uri.toString())
            ?: throw IOException("Bad remote URI")
        transferInitializing(dataSpec)
        val (stream, size) = storage.use(acc) { fs ->
            val size = fs.stat(path)?.size ?: C.LENGTH_UNSET.toLong()
            fs.openRead(path, dataSpec.position) to size
        }
        input = stream
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size >= 0 -> size - dataSpec.position
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val want = if (remaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), remaining).toInt()
        }
        val n = input?.read(buffer, offset, want) ?: return C.RESULT_END_OF_INPUT
        if (n < 0) return C.RESULT_END_OF_INPUT
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        runCatching { input?.close() }
        input = null
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

// Kept local so the network layer does not depend back on :core:media's source contracts.
private val IMAGE_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "avif", "bmp")

/** Coil fetcher for pictures on SFTP/SMB servers (`rfs://`). No remote video-frame fetching. */
class RemoteFsFetcher(private val storage: RemoteStorage) : Fetcher.Factory<coil3.Uri> {
    override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        if (data.scheme != RemotePaths.SCHEME) return null
        val (acc, path) = RemotePaths.parse(data.toString()) ?: return null
        val ext = path.substringAfterLast('.', "").lowercase()
        if (ext !in IMAGE_EXTENSIONS) return null
        return Fetcher {
            val stream = storage.use(acc) { it.openRead(path) }
            SourceFetchResult(
                source = ImageSource(stream.source().buffer(), options.fileSystem),
                mimeType = null,
                dataSource = DataSource.NETWORK,
            )
        }
    }
}

// RemoteFsMediaSource is connected to MediaSource and DuplicateFinder by :core:media (task 040).
