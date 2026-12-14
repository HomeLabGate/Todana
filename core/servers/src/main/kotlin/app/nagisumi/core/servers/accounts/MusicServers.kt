// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.accounts

import app.nagisumi.core.servers.remote.DirectAddress
import app.nagisumi.core.servers.remote.HttpException
import app.nagisumi.core.servers.remote.RemoteAuth
import app.nagisumi.core.servers.remote.music.JellyfinAuth
import app.nagisumi.core.servers.remote.music.JellyfinClient
import app.nagisumi.core.servers.remote.music.SubsonicClient
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Subsonic and Jellyfin account integration. Stable custom URIs are resolved to stream/cover URLs
 * only when fetched, keeping tokens out of database and cache keys. [onAddSource] is supplied by
 * :core:media so this module does not depend back on the media library.
 */
class MusicServers(
    private val accounts: AccountStore,
    private val servers: ServerManager,
    private val auth: RemoteAuth,
    private val http: OkHttpClient,
    private val appVersion: String,
    private val onAddSource: suspend (ServerAccount) -> Unit = {},
) {
    private val subsonic = ConcurrentHashMap<String, SubsonicClient>()

    init {
        servers.registerInstaller(AccountType.SUBSONIC) { a, secret ->
            subsonic[a.id] = SubsonicClient(http, a, secret)
        }
        servers.registerInstaller(AccountType.JELLYFIN) { a, token ->
            auth.setHeaders(a.baseUrl, JellyfinAuth.authHeaders(a.id, appVersion, token))
        }
        servers.registerChecker(AccountType.SUBSONIC) { a, base ->
            val secret = accounts.secret(a.id) ?: throw HttpException(401, "No saved password")
            SubsonicClient(http, a.copy(baseUrl = base), secret, direct = true).ping()
        }
        servers.registerChecker(AccountType.JELLYFIN) { a, base ->
            val req = Request.Builder()
                .url("$base/Users/${a.userId}")
                .tag(DirectAddress::class.java, DirectAddress)
                .build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpException(r.code, "Jellyfin user check failed")
            }
        }
        auth.setResolver("subsonic") { u ->
            parse(u)?.let { (acc, id) -> subsonicClient(acc)?.streamUrl(id) }
        }
        auth.setResolver("subsonic-cover") { u ->
            parse(u)?.let { (acc, id) -> subsonicClient(acc)?.coverUrl(id) }
        }
        auth.setResolver("jellyfin") { u ->
            parse(u)?.let { (acc, id) ->
                accounts.get(acc)?.let { JellyfinClient(http, it).streamUrl(id) }
            }
        }
        auth.setResolver("jellyfin-img") { u ->
            parse(u)?.let { (acc, id) ->
                accounts.get(acc)?.let { JellyfinClient(http, it).imageUrl(id) }
            }
        }
    }

    /** subsonic:account/id -> (account, id). */
    private fun parse(uri: String): Pair<String, String>? {
        val rest = uri.substringAfter(':', "")
        val acc = rest.substringBefore('/', "")
        val id = rest.substringAfter('/', "")
        return if (acc.isEmpty() || id.isEmpty()) null else acc to id
    }

    private fun subsonicClient(accountId: String): SubsonicClient? {
        val a = accounts.get(accountId) ?: run {
            subsonic.remove(accountId)
            return null
        }
        return subsonic[accountId] ?: accounts.secret(a.id)?.let {
            SubsonicClient(http, a, it).also { c -> subsonic[a.id] = c }
        }
    }

    /** Validate credentials, store the account and notify the media library. */
    suspend fun signIn(
        type: AccountType,
        url: String,
        user: String,
        password: String,
    ): ServerAccount = withContext(Dispatchers.IO) {
        val base = canonicalBase(type, url)
        val account = when (type) {
            AccountType.SUBSONIC -> {
                val a = ServerAccount(type = type, baseUrl = base, loginName = user)
                SubsonicClient(http, a, password).ping()
                servers.add(a, password)
                a
            }
            AccountType.JELLYFIN -> {
                val draft = ServerAccount(type = type, baseUrl = base, loginName = user)
                val s = JellyfinAuth.authenticate(
                    http,
                    base,
                    user,
                    password,
                    draft.id,
                    appVersion,
                )
                val a = draft.copy(userId = s.userId, displayName = s.userName)
                servers.add(a, s.token) // Keep only the token, never the password.
                a
            }
            AccountType.NEXTCLOUD -> error("Use Login Flow v2 for Nextcloud")
            AccountType.SFTP, AccountType.SMB -> error("Use Files → Network storage")
        }
        addSource(account.id)
        account
    }

    /** Follow redirects so the saved address is the one that actually answers. */
    private fun canonicalBase(type: AccountType, typed: String): String {
        val kind = ServerManager.probeKind(type) ?: return ServerAccount.normaliseUrl(typed)
        val p = servers.resolveNewAddress(kind, typed)
        if (!p.reachable) throw java.io.IOException(p.problem ?: "Server not reachable")
        return if (p.recognised) p.canonical ?: p.address else p.address
    }

    suspend fun addSource(accountId: String) {
        val account = accounts.get(accountId) ?: return
        onAddSource(account)
    }
}

// MediaSourceRegistry factories are connected by :core:media in task 040.
