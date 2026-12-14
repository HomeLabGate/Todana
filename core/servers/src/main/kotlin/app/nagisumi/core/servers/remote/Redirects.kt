// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote

import java.net.ProtocolException
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * Redirect rules that preserve WebDAV methods and Nextcloud login POSTs. Credentials survive a
 * hop only to the same host without an HTTPS downgrade, or to a user-configured address.
 * Configured-server credentials are re-applied per hop by [RemoteAuth.interceptor].
 */
object Redirects {
    const val MAX_HOPS = 10
    val CODES = setOf(301, 302, 303, 307, 308)
    private val KEEP_METHOD = setOf(
        "PROPFIND",
        "PROPPATCH",
        "MKCOL",
        "COPY",
        "MOVE",
        "LOCK",
        "UNLOCK",
        "REPORT",
        "SEARCH",
        "PUT",
        "DELETE",
        "PATCH",
    )
    val CREDENTIAL_HEADERS = listOf(
        "Authorization",
        "X-Emby-Token",
        "X-Emby-Authorization",
        "X-MediaBrowser-Token",
        "Cookie",
    )

    fun keepsMethod(code: Int, method: String, from: HttpUrl, to: HttpUrl): Boolean = when {
        method == "GET" || method == "HEAD" -> true
        code == 307 || code == 308 -> true
        code == 303 -> false
        method in KEEP_METHOD -> true
        else -> from.encodedPath.trimEnd('/') == to.encodedPath.trimEnd('/') &&
            from.encodedQuery == to.encodedQuery
    }

    /** Same server for credential purposes: same host, and no downgrade to plain HTTP. */
    fun sameServer(from: HttpUrl, to: HttpUrl): Boolean =
        from.host.equals(to.host, ignoreCase = true) && !(from.isHttps && !to.isHttps)

    /** The next request, or null when this response is not a followable redirect. */
    fun followUp(
        response: Response,
        request: Request,
        trusted: (HttpUrl) -> Boolean,
    ): Request? {
        if (response.code !in CODES) return null
        val location = response.header("Location") ?: return null
        val to = request.url.resolve(location) ?: return null
        val b = request.newBuilder().url(to)
        if (keepsMethod(response.code, request.method, request.url, to)) {
            if (request.body?.isOneShot() == true) return null
        } else {
            b.method(if (request.method == "HEAD") "HEAD" else "GET", null)
            b.removeHeader("Content-Type")
                .removeHeader("Content-Length")
                .removeHeader("Transfer-Encoding")
        }
        if (!sameServer(request.url, to) && !trusted(to)) {
            CREDENTIAL_HEADERS.forEach { b.removeHeader(it) }
        }
        return b.build()
    }

    /** URL without query, fragment or credentials, safe to show and log. */
    fun safe(url: HttpUrl): String = buildString {
        append(url.scheme).append("://").append(url.host)
        if (url.port != HttpUrl.defaultPort(url.scheme)) append(':').append(url.port)
        append(url.encodedPath)
    }

    fun codeName(code: Int) = when (code) {
        301 -> "moved permanently"
        302 -> "found, temporary"
        303 -> "see other"
        307 -> "temporary redirect"
        308 -> "permanent redirect"
        else -> "HTTP $code"
    }
}

/** One followed redirect, without query strings that could carry tokens. */
data class Hop(val code: Int, val from: String, val to: String)

/** Request tag that collects a call's redirect chain for the connection report. */
class RedirectTrace {
    val hops: MutableList<Hop> = CopyOnWriteArrayList()
}

class RedirectInterceptor(
    private val trusted: (HttpUrl) -> Boolean,
    private val maxHops: Int = Redirects.MAX_HOPS,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val trace = request.tag(RedirectTrace::class.java)
        var response = chain.proceed(request)
        var hops = 0
        while (true) {
            val next = Redirects.followUp(response, request, trusted) ?: return response
            if (++hops > maxHops) {
                response.close()
                throw ProtocolException(
                    "Too many redirects ($maxHops), last to ${Redirects.safe(next.url)}",
                )
            }
            trace?.hops?.add(
                Hop(response.code, Redirects.safe(request.url), Redirects.safe(next.url)),
            )
            response.close()
            request = next
            response = chain.proceed(request)
        }
    }
}
