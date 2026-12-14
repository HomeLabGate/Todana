// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Resolves custom media URIs at request time and adds auth headers for known servers.
 * Secrets stay out of database rows, cache keys and logs. Alternate addresses are tried on
 * connection failures, while credentials are only attached to configured server addresses.
 */
class RemoteAuth {
    /** Primary base URL -> headers to add (Nextcloud Basic auth, Jellyfin token, etc). */
    private val headers = ConcurrentHashMap<String, Map<String, String>>()

    /** Alias base URL (alternate address) -> primary base URL. */
    private val aliases = ConcurrentHashMap<String, String>()

    /** Primary base URL -> its alternate-address route. */
    private val routes = ConcurrentHashMap<String, Route>()

    /** URI scheme -> resolver (scheme-specific part -> HTTPS URL). */
    private val resolvers = ConcurrentHashMap<String, (String) -> String?>()

    class Route(val primary: String, val alternate: String) {
        /** Set when the last request only worked on the alternate address. */
        @Volatile
        var preferAlternate: Boolean = false
    }

    fun setHeaders(prefix: String, h: Map<String, String>) {
        headers[prefix.trimEnd('/')] = h
    }

    fun clearHeaders(prefix: String) {
        val p = prefix.trimEnd('/')
        headers.remove(p)
        routes.remove(p)
        aliases.entries.removeIf { it.value == p }
    }

    /** Registers an alternate address, or removes it when [alternate] is null. */
    fun setAlternate(primary: String, alternate: String?, preferAlternate: Boolean = false) {
        val p = primary.trimEnd('/')
        val a = alternate?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() && it != p }
        val existing = routes[p]
        if (a != null && existing != null && existing.alternate == a) {
            return // Keep the preference learned by previous requests.
        }
        aliases.entries.removeIf { it.value == p }
        if (a == null) {
            routes.remove(p)
            return
        }
        aliases[a] = p
        routes[p] = Route(p, a).also { it.preferAlternate = preferAlternate }
    }

    fun route(primary: String): Route? = routes[primary.trimEnd('/')]

    fun setResolver(scheme: String, r: (String) -> String?) {
        resolvers[scheme] = r
    }

    /** The configured primary base URL that [url] belongs to, if any. */
    fun primaryFor(url: String): String? {
        headers.keys.firstOrNull { under(url, it) }?.let { return it }
        aliases.entries.firstOrNull { under(url, it.key) }?.let { return it.value }
        // The HTTPS upgrade of a server configured with http:// is the same server.
        if (url.startsWith("https://")) {
            val u = url.toHttpUrlOrNull() ?: return null
            for (p in headers.keys + aliases.keys) {
                if (!p.startsWith("http://")) continue
                val pu = p.toHttpUrlOrNull() ?: continue
                val underPath = u.encodedPath.startsWith(pu.encodedPath.trimEnd('/'))
                if (pu.host.equals(u.host, ignoreCase = true) && underPath) {
                    return aliases[p] ?: p
                }
            }
        }
        return null
    }

    fun headersFor(url: String): Map<String, String> =
        primaryFor(url)?.let { headers[it] }.orEmpty()

    /** True when credentials may follow a redirect to this configured server address. */
    fun isTrusted(url: HttpUrl): Boolean = primaryFor(url.toString()) != null

    /** Resolve a custom URI, leaving HTTP(S), content and file URIs unchanged. */
    fun resolve(uri: String): String {
        val scheme = uri.substringBefore(':', "")
        if (scheme == "http" || scheme == "https" || scheme == "content" || scheme == "file") {
            return uri
        }
        return resolvers[scheme]?.invoke(uri) ?: uri
    }

    fun isRemote(uri: String): Boolean {
        val scheme = uri.substringBefore(':', "")
        return scheme == "http" || scheme == "https" || resolvers.containsKey(scheme)
    }

    val interceptor = Interceptor { chain ->
        val req = chain.request()
        val extra = headersFor(req.url.toString())
        if (extra.isEmpty()) return@Interceptor chain.proceed(req)
        val b = req.newBuilder()
        extra.forEach { (k, v) -> if (req.header(k) == null) b.header(k, v) }
        chain.proceed(b.build())
    }

    /** Try the address that worked last, then the other one for safe retryable failures. */
    val fallback = Interceptor { chain ->
        val req = chain.request()
        if (req.tag(DirectAddress::class.java) != null) return@Interceptor chain.proceed(req)
        val url = req.url.toString()
        val route = routeFor(url) ?: return@Interceptor chain.proceed(req)
        val from = if (under(url, route.primary)) route.primary else route.alternate
        val order = if (route.preferAlternate) {
            listOf(route.alternate, route.primary)
        } else {
            listOf(route.primary, route.alternate)
        }
        var lastError: IOException? = null
        for ((i, base) in order.withIndex()) {
            val attempt = req.newBuilder().url(base + url.removePrefix(from)).build()
            try {
                val r = chain.proceed(attempt)
                val retryable = i == 0 && r.code in RETRY_CODES && req.method in IDEMPOTENT
                if (retryable) {
                    r.close()
                    continue
                }
                route.preferAlternate = base == route.alternate
                return@Interceptor r
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                lastError = e
            }
        }
        throw lastError ?: IOException("Neither address answered")
    }

    private fun routeFor(url: String): Route? =
        routes.values.firstOrNull { under(url, it.primary) || under(url, it.alternate) }

    private fun under(url: String, prefix: String) =
        url == prefix || url.startsWith("$prefix/") || url.startsWith("$prefix?")

    private companion object {
        val RETRY_CODES = setOf(502, 503, 504)
        val IDEMPOTENT = setOf("GET", "HEAD", "PROPFIND")
    }
}

/** Request tag: send exactly to this URL, without alternate-address fallback. */
object DirectAddress

object Http {
    fun client(context: Context, auth: RemoteAuth): OkHttpClient = builder(auth)
        .cache(Cache(File(context.cacheDir, "http"), 64L * 1024 * 1024))
        .build()

    /** Own redirect handling preserves WebDAV methods and controls credential forwarding. */
    fun builder(auth: RemoteAuth): OkHttpClient.Builder = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(auth.fallback)
        .addInterceptor(RedirectInterceptor(auth::isTrusted))
        .addInterceptor(auth.interceptor)
        .addInterceptor(UserAgent)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)

    private object UserAgent : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response =
            chain.proceed(
                chain.request().newBuilder().header("User-Agent", "Nagisumi (Android)").build(),
            )
    }
}

/** Thrown for non-2xx responses; the message never contains credentials. */
class HttpException(val code: Int, message: String) : IOException("HTTP $code: $message")
