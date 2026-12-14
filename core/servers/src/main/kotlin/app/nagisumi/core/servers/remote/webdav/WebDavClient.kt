// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote.webdav

import app.nagisumi.core.servers.remote.HttpException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Minimal WebDAV client; the shared OkHttp interceptor adds auth without exposing passwords. */
class WebDavClient(private val http: OkHttpClient) {
    private val xml = "application/xml; charset=utf-8".toMediaType()

    /** PROPFIND [url] with Depth 1, dropping the folder itself from the result. */
    fun list(url: String): List<DavEntry> {
        val req = Request.Builder().url(url)
            .method("PROPFIND", DavParser.PROPFIND_BODY.toRequestBody(xml))
            .header("Depth", "1")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code != 207 && !r.isSuccessful) throw HttpException(r.code, "PROPFIND failed")
            val all = DavParser.parse(r.body.byteStream())
            val selfPath = url.toHttpPath().trimEnd('/')
            return all.filterNot {
                it.href.trimEnd('/') == selfPath ||
                    DavParser.decode(it.href.trimEnd('/')) == DavParser.decode(selfPath)
            }
        }
    }

    /** Return a GET response for the caller to close, or null on 404. */
    fun get(url: String, range: LongRange? = null): Response? {
        val b = Request.Builder().url(url)
        if (range != null) b.header("Range", "bytes=${range.first}-${range.last}")
        val r = http.newCall(b.build()).execute()
        if (r.code == 404) {
            r.close()
            return null
        }
        if (!r.isSuccessful) {
            val c = r.code
            r.close()
            throw HttpException(c, "GET failed")
        }
        return r
    }

    /** PUT bytes, optionally protecting against concurrent modification or overwrite. */
    fun put(
        url: String,
        bytes: ByteArray,
        mime: String,
        ifMatch: String? = null,
        ifNoneMatch: Boolean = false,
    ): String? {
        val b = Request.Builder().url(url).put(bytes.toRequestBody(mime.toMediaType()))
        if (ifMatch != null) b.header("If-Match", "\"$ifMatch\"")
        if (ifNoneMatch) b.header("If-None-Match", "*")
        http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, "PUT failed")
            return r.header("ETag")?.trim('"')
        }
    }

    fun mkcol(url: String) {
        val request = Request.Builder().url(url).method("MKCOL", null).build()
        http.newCall(request).execute().use { r ->
            // 405 means the collection already exists.
            if (!r.isSuccessful && r.code != 405) throw HttpException(r.code, "MKCOL failed")
        }
    }

    fun delete(url: String): Boolean =
        http.newCall(Request.Builder().url(url).delete().build()).execute().use {
            it.isSuccessful || it.code == 404
        }

    private fun String.toHttpPath(): String =
        substringAfter("://").let { "/" + it.substringAfter('/', "") }
}
