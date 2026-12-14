// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

/**
 * Shared server accounts served by the launcher (task 069, Q5). Suite apps
 * query [ACCOUNTS_URI] (all accounts) or [accountUri] (one account) through
 * the launcher's AccountsProvider, which requires [SUITE_PERMISSION], so only
 * apps signed with the suite key can read them. The [COL_SECRET] column holds
 * the credential decrypted on request; it is never stored in plaintext.
 * Kept as plain strings, like [DeepLinks], so the contract stays JVM-testable.
 */
object AccountsContract {
    const val AUTHORITY = "app.nagisumi.home.accounts"
    const val PATH_ACCOUNTS = "accounts"
    const val ACCOUNTS_URI = "content://$AUTHORITY/$PATH_ACCOUNTS"

    const val COL_ID = "id"
    const val COL_TYPE = "type"
    const val COL_BASE_URL = "base_url"
    const val COL_LOGIN_NAME = "login_name"
    const val COL_USER_ID = "user_id"
    const val COL_DISPLAY_NAME = "display_name"
    const val COL_SYNC_ENABLED = "sync_enabled"
    const val COL_HOST_KEY = "host_key"
    const val COL_ALT_URL = "alt_url"
    const val COL_PREFER_ALT = "prefer_alt"
    const val COL_SECRET = "secret"

    /** Every column, in cursor order. Booleans are 1/0 integers. */
    val COLUMNS: List<String> = listOf(
        COL_ID,
        COL_TYPE,
        COL_BASE_URL,
        COL_LOGIN_NAME,
        COL_USER_ID,
        COL_DISPLAY_NAME,
        COL_SYNC_ENABLED,
        COL_HOST_KEY,
        COL_ALT_URL,
        COL_PREFER_ALT,
        COL_SECRET,
    )

    fun accountUri(id: String): String = "$ACCOUNTS_URI/$id"
}
