// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.net.InetAddress
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Pure rules for addresses that need Android 17's local-network runtime permission. */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    const val DENIED_MESSAGE =
        "Local network access is off, so Nagisumi can't reach servers on your home network. " +
            "Allow it in Settings → Apps → Nagisumi → Permissions → Nearby devices, then try again."

    /** Host of a URL, bare hostname or host:port, including SFTP and SMB addresses. */
    fun hostOf(urlOrHost: String?): String? {
        val s = urlOrHost?.trim().orEmpty()
        if (s.isEmpty()) return null
        val withScheme = if ("://" in s) s else "x://$s"
        val host = runCatching { URI(withScheme).host }.getOrNull()
            ?: withScheme.substringAfter("://").substringAfter('@').substringBefore('/').let { h ->
                if (h.startsWith("[")) {
                    h.substringAfter('[').substringBefore(']')
                } else {
                    h.substringBefore(':')
                }
            }
        return host.removePrefix("[").removeSuffix("]").lowercase().ifBlank { null }
    }

    /** Private, link-local and unique-local addresses treated as the local network. */
    fun isLocalAddress(addr: ByteArray): Boolean {
        fun u(i: Int) = addr[i].toInt() and 0xff
        return when (addr.size) {
            4 -> u(0) == 10 ||
                (u(0) == 172 && u(1) in 16..31) ||
                (u(0) == 192 && u(1) == 168) ||
                (u(0) == 169 && u(1) == 254)
            16 -> {
                // IPv4-mapped (::ffff:a.b.c.d).
                if ((0 until 10).all { addr[it].toInt() == 0 } && u(10) == 0xff && u(11) == 0xff) {
                    isLocalAddress(addr.copyOfRange(12, 16))
                } else {
                    (u(0) and 0xfe) == 0xfc || (u(0) == 0xfe && (u(1) and 0xc0) == 0x80)
                }
            }
            else -> false
        }
    }

    private val LOCAL_SUFFIXES = listOf(
        ".local",
        ".lan",
        ".home",
        ".internal",
        ".home.arpa",
        ".localdomain",
    )

    /** Parse a literal IPv4/IPv6 address without DNS; return null for hostnames. */
    fun literal(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }) {
            return ByteArray(4) { parts[it].toInt().toByte() }
        }
        val ipv6 = ':' in host &&
            host.all { it.isLetterOrDigit() || it == ':' || it == '.' || it == '%' }
        if (ipv6) {
            return runCatching {
                InetAddress.getByName(host.substringBefore('%')).address
            }.getOrNull()
        }
        return null
    }

    /** Decide offline for literal and LAN names; resolve public-looking names for split DNS. */
    fun isLocalHost(host: String, resolve: (String) -> List<ByteArray>): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty() || h == "localhost" || h.endsWith(".localhost")) return false
        literal(h)?.let { return isLocalAddress(it) }
        if ('.' !in h || LOCAL_SUFFIXES.any { h.endsWith(it) }) return true
        return runCatching { resolve(h) }.getOrDefault(emptyList()).any { isLocalAddress(it) }
    }

    fun dnsResolve(host: String): List<ByteArray> =
        InetAddress.getAllByName(host).map { it.address }
}

/** Coordinates the Android 17 local-network permission with the visible server UI. */
class LocalNetworkAccess(private val context: Context) {
    class Request(val host: String, val result: CompletableDeferred<Boolean>)

    private val _pending = MutableStateFlow<Request?>(null)
    val pending: StateFlow<Request?> = _pending.asStateFlow()
    private val mutex = Mutex()

    /** Number of visible screens that can show the prompt. */
    @Volatile
    var uiAttached = 0

    /** Avoid repeated background prompts after a denial in this session. */
    @Volatile
    private var declinedThisSession = false

    fun granted(): Boolean = Build.VERSION.SDK_INT < 37 ||
        context.checkSelfPermission(LocalNetwork.PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** True when [urlOrHost] is local and the permission is missing. */
    suspend fun missingFor(urlOrHost: String?): Boolean {
        if (granted()) return false
        val host = LocalNetwork.hostOf(urlOrHost) ?: return false
        return withContext(Dispatchers.IO) {
            LocalNetwork.isLocalHost(host, LocalNetwork::dnsResolve)
        }
    }

    /** Ensure local addresses can be reached, asking again after an explicit user action. */
    suspend fun ensure(vararg urls: String?, userAction: Boolean = true): Boolean {
        if (granted()) return true
        val host = urls.firstOrNull { missingFor(it) }
            ?.let { LocalNetwork.hostOf(it) }
            ?: return true
        if (uiAttached <= 0 || (!userAction && declinedThisSession)) return false
        return mutex.withLock {
            if (granted()) return@withLock true
            val r = Request(host, CompletableDeferred())
            _pending.value = r
            val ok = try {
                withTimeoutOrNull(10 * 60_000L) { r.result.await() } ?: false
            } finally {
                _pending.value = null
            }
            declinedThisSession = !ok
            ok
        }
    }

    /** [ensure] variant that throws a readable error instead of returning false. */
    suspend fun require(vararg urls: String?, userAction: Boolean = true) {
        if (!ensure(*urls, userAction = userAction)) {
            throw java.io.IOException(LocalNetwork.DENIED_MESSAGE)
        }
    }
}
