// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import app.nagisumi.core.media.core.hash.DuplicateFinder
import java.io.InputStream
import okhttp3.OkHttpClient
import okhttp3.Request

/** Range-request byte source for duplicate detection over HTTP. */
class HttpByteSource(
    private val http: OkHttpClient,
    private val url: String,
    override val size: Long,
) : DuplicateFinder.ByteSource {
    override fun readRange(offset: Long, length: Int): ByteArray {
        val request = Request.Builder().url(url)
            .header("Range", "bytes=$offset-${offset + length - 1}")
            .build()
        return http.newCall(request).execute().use {
            if (!it.isSuccessful) ByteArray(0) else it.body.bytes()
        }
    }

    override fun openStream(): InputStream =
        http.newCall(Request.Builder().url(url).build()).execute().body.byteStream()
}
