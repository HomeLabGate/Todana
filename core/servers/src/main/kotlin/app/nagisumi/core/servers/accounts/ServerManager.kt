// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.accounts

import app.nagisumi.core.servers.remote.DirectAddress
import app.nagisumi.core.servers.remote.Explain
import app.nagisumi.core.servers.remote.HttpException
import app.nagisumi.core.servers.remote.ProbeKind
import app.nagisumi.core.servers.remote.RemoteAuth
import app.nagisumi.core.servers.remote.ServerProbe
import app.nagisumi.core.servers.remote.nextcloud.LoginFlowV2
import app.nagisumi.core.servers.remote.nextcloud.LoginUrls
import app.nagisumi.core.servers.remote.nextcloud.NextcloudPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** One line of a Test connection report. [ok] null means information only. */
data class ReportLine(val ok: Boolean?, val title: String, val detail: String)

/** Plain-words test results and an optional redirect destination worth saving. */
data class ConnectionReport(
    val lines: List<ReportLine>,
    val suggestedAddress: String?,
    val allGood: Boolean,
)

/** Keep stored accounts and [RemoteAuth] headers and alternate routes in sync. */
class ServerManager(
    private val accounts: AccountStore,
    private val auth: RemoteAuth,
    private val http: OkHttpClient,
    scope: CoroutineScope,
) {
    /** Per-type hooks used by music clients to install resolvers and headers. */
    private val installers = HashMap<AccountType, (ServerAccount, String) -> Unit>()

    /** Per-type signed-in checks against one exact address (throws on failure). */
    private val checkers = HashMap<AccountType, (ServerAccount, String) -> Unit>()

    init {
        scope.launch(Dispatchers.IO) {
            var known = emptySet<String>()
            accounts.accounts.collect { list ->
                list.forEach { install(it) }
                (known - list.map { it.baseUrl }.toSet()).forEach(auth::clearHeaders)
                known = list.map { it.baseUrl }.toSet()
            }
        }
        checkers[AccountType.NEXTCLOUD] = { _, base ->
            val req = Request.Builder()
                .url("$base/ocs/v2.php/cloud/user?format=json")
                .header("OCS-APIRequest", "true")
                .tag(DirectAddress::class.java, DirectAddress)
                .build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpException(r.code, "Nextcloud user check failed")
            }
        }
    }

    fun registerInstaller(type: AccountType, installer: (ServerAccount, String) -> Unit) {
        installers[type] = installer
        accounts.accounts.value.filter { it.type == type }.forEach { install(it) }
    }

    fun registerChecker(type: AccountType, checker: (ServerAccount, String) -> Unit) {
        checkers[type] = checker
    }

    private fun install(a: ServerAccount) {
        if (!a.type.isNetworkStorage) auth.setAlternate(a.baseUrl, a.altUrl, a.preferAlt)
        val secret = accounts.secret(a.id) ?: return
        when (a.type) {
            AccountType.NEXTCLOUD ->
                auth.setHeaders(a.baseUrl, NextcloudPaths.authHeader(a.loginName, secret))
            else -> installers[a.type]?.invoke(a, secret)
        }
    }

    val loginFlow = LoginFlowV2(http)

    /** Complete a Nextcloud Login Flow v2 result into a stored, encrypted account. */
    suspend fun addNextcloud(
        result: LoginFlowV2.Result,
        workingBase: String,
    ): ServerAccount = withContext(Dispatchers.IO) {
        val (base, alt) = LoginUrls.accountAddresses(
            ServerAccount.normaliseUrl(workingBase),
            result.server,
        )
        val headers = NextcloudPaths.authHeader(result.loginName, result.appPassword)
        val (userId, display) = loginFlow.currentUser(base, headers)
        val existing = accounts.accounts.value.firstOrNull {
            it.type == AccountType.NEXTCLOUD && it.baseUrl == base && it.userId == userId
        }
        val account = (
            existing ?: ServerAccount(
                type = AccountType.NEXTCLOUD,
                baseUrl = base,
                loginName = result.loginName,
            )
            ).copy(
                loginName = result.loginName,
                userId = userId,
                displayName = display,
                syncEnabled = existing?.syncEnabled
                    ?: accounts.accounts.value.none { it.syncEnabled },
                altUrl = existing?.altUrl ?: alt,
            )
        accounts.upsert(account, result.appPassword)
        install(account)
        account
    }

    fun add(account: ServerAccount, secret: String) {
        accounts.upsert(account, secret)
        install(account)
    }

    fun remove(id: String) {
        accounts.get(id)?.let { auth.clearHeaders(it.baseUrl) }
        accounts.remove(id)
    }

    /** Save or clear the alternate address. */
    fun setAlternate(id: String, alt: String?, prefer: Boolean = false) {
        val clean = alt?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { ServerAccount.normaliseUrl(it) }
        accounts.update(id) { it.copy(altUrl = clean, preferAlt = prefer && clean != null) }
    }

    /** Follow redirects and return the base URL to save for a newly typed server. */
    fun resolveNewAddress(kind: ProbeKind, typed: String): ServerProbe.Result =
        ServerProbe.probe(http, kind, ServerAccount.normaliseUrl(typed))

    /** Test each address, its redirects, server identity and saved sign-in. */
    suspend fun testConnection(a: ServerAccount): ConnectionReport = withContext(Dispatchers.IO) {
        val kind = probeKind(a.type) ?: return@withContext ConnectionReport(
            listOf(
                ReportLine(
                    null,
                    "Not supported",
                    "This kind of server has no connection test.",
                ),
            ),
            null,
            false,
        )
        val lines = ArrayList<ReportLine>()
        var suggestion: String? = null
        var anyWorks = false
        val addresses = listOfNotNull(
            "Main address" to a.baseUrl,
            a.altUrl?.let { "Alternate address" to it },
        )
        for ((label, addr) in addresses) {
            val p = ServerProbe.probe(http, kind, addr)
            lines += ReportLine(
                p.recognised,
                "$label · ${addr.substringAfter("://")}",
                if (p.recognised) "Reachable: ${p.serverInfo}" else p.problem ?: "Not reachable",
            )
            if (p.hops.isNotEmpty()) {
                val details = p.hops.map(Explain::hop) + listOfNotNull(Explain.chain(p.hops))
                lines += ReportLine(
                    null,
                    "Redirects (${p.hops.size})",
                    details.joinToString("\n"),
                )
            }
            if (!p.recognised) continue
            val canonical = p.canonical
            if (canonical != null && suggestion == null && canonical != a.altUrl) {
                val ch = canonical.toHttpUrlOrNull()?.host
                val ah = addr.toHttpUrlOrNull()?.host
                // HTTPS upgrades keep auth; other hosts need the user's explicit approval.
                if (ch != null && !ch.equals(ah, ignoreCase = true)) suggestion = canonical
            }
            val check = checkers[a.type] ?: continue
            val host = addr.toHttpUrlOrNull()
            val signedIn = runCatching { check(a, addr) }
            signedIn.onSuccess {
                anyWorks = true
                lines += ReportLine(true, "Signed in", "Your saved sign-in works at this address.")
            }
            signedIn.onFailure { e ->
                lines += ReportLine(
                    false,
                    "Sign-in",
                    Explain.error(e, host?.host ?: addr, host?.port ?: 443),
                )
            }
        }
        auth.route(a.baseUrl)?.let { r ->
            val detail = if (r.preferAlternate) {
                "the alternate address (the main one failed last time)"
            } else {
                "the main address, falling back to the alternate one"
            }
            lines += ReportLine(null, "Currently using", detail)
        }
        if (a.altUrl == null) {
            lines += ReportLine(
                null,
                "Tip",
                "Add an alternate address (for example your LAN or VPN address) and Nagisumi " +
                    "switches between the two automatically.",
            )
        }
        ConnectionReport(lines, suggestion, anyWorks)
    }

    companion object {
        fun probeKind(type: AccountType): ProbeKind? = when (type) {
            AccountType.NEXTCLOUD -> ProbeKind.NEXTCLOUD
            AccountType.SUBSONIC -> ProbeKind.SUBSONIC
            AccountType.JELLYFIN -> ProbeKind.JELLYFIN
            else -> null
        }
    }
}
