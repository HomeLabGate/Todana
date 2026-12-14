// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.accounts

import android.content.Context
import android.net.Uri
import app.nagisumi.core.contracts.AccountsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One account read from the launcher, with its decrypted credential. */
data class SharedAccount(val account: ServerAccount, val secret: String?)

/**
 * Reads server accounts shared by the launcher (tasks 069/070, Q5) so suite
 * apps can import them instead of asking the user to retype credentials.
 * Tries the release launcher authority first, then the debug build's.
 * Returns null when no launcher provider answers (not installed, or this
 * app is not signed with the suite key); never throws for that.
 */
object SharedAccountsClient {
    /** Debug launcher authority; its applicationId carries the .debug suffix. */
    const val DEBUG_AUTHORITY = "app.nagisumi.home.debug.accounts"

    val authorities: List<String> = listOf(AccountsContract.AUTHORITY, DEBUG_AUTHORITY)

    fun accountsUri(authority: String): String =
        "content://$authority/${AccountsContract.PATH_ACCOUNTS}"

    /** True when a launcher provider is installed and readable. */
    fun isAvailable(context: Context): Boolean = authorities.any { authority ->
        runCatching {
            context.packageManager.resolveContentProvider(authority, 0) != null
        }.getOrDefault(false)
    }

    /** All shared accounts, or null when no provider answers. Blocking; call off-main. */
    fun fetch(context: Context): List<SharedAccount>? {
        for (authority in authorities) {
            val rows = runCatching { query(context, authority) }.getOrNull()
            if (rows != null) return rows
        }
        return null
    }

    private fun query(context: Context, authority: String): List<SharedAccount>? {
        val uri = Uri.parse(accountsUri(authority))
        val cursor = context.contentResolver.query(
            uri,
            AccountsContract.COLUMNS.toTypedArray(),
            null,
            null,
            null,
        ) ?: return null
        return cursor.use { c ->
            val index = AccountsContract.COLUMNS.associateWith { c.getColumnIndex(it) }
            buildList {
                while (c.moveToNext()) {
                    val row = index.mapValues { (_, i) ->
                        if (i < 0 || c.isNull(i)) null else c.getString(i)
                    }
                    fromRow(row)?.let(::add)
                }
            }
        }
    }

    /**
     * Imports every shared account into [store], keeping the launcher's ids
     * so re-importing updates in place. Returns how many accounts were
     * imported, or null when no launcher provider answers.
     */
    suspend fun importInto(context: Context, store: AccountStore): Int? =
        withContext(Dispatchers.IO) {
            val shared = fetch(context) ?: return@withContext null
            shared.forEach { store.upsert(it.account, it.secret) }
            shared.size
        }

    /** Parses one provider row; null when required columns are missing. */
    internal fun fromRow(row: Map<String, String?>): SharedAccount? {
        val id = row[AccountsContract.COL_ID]?.takeIf { it.isNotBlank() } ?: return null
        val type = row[AccountsContract.COL_TYPE] ?: return null
        val baseUrl = row[AccountsContract.COL_BASE_URL]?.takeIf { it.isNotBlank() }
            ?: return null
        val loginName = row[AccountsContract.COL_LOGIN_NAME] ?: return null
        val account = ServerAccount(
            id = id,
            type = AccountType.from(type),
            baseUrl = baseUrl,
            loginName = loginName,
            userId = row[AccountsContract.COL_USER_ID]?.takeIf { it.isNotBlank() }
                ?: loginName,
            displayName = row[AccountsContract.COL_DISPLAY_NAME]
                ?.takeIf { it.isNotBlank() } ?: loginName,
            syncEnabled = row[AccountsContract.COL_SYNC_ENABLED] == "1",
            hostKey = row[AccountsContract.COL_HOST_KEY]?.takeIf { it.isNotBlank() },
            altUrl = row[AccountsContract.COL_ALT_URL]?.takeIf { it.isNotBlank() },
            preferAlt = row[AccountsContract.COL_PREFER_ALT] == "1",
        )
        return SharedAccount(account, row[AccountsContract.COL_SECRET])
    }
}
