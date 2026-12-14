// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.accounts

import app.nagisumi.core.contracts.AccountsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedAccountsClientTest {
    @Test
    fun `release authority is tried before debug`() {
        assertEquals(
            listOf("app.nagisumi.home.accounts", "app.nagisumi.home.debug.accounts"),
            SharedAccountsClient.authorities,
        )
        assertEquals(
            "content://app.nagisumi.home.accounts/accounts",
            SharedAccountsClient.accountsUri(AccountsContract.AUTHORITY),
        )
    }

    @Test
    fun `row parses into account and secret`() {
        val shared = SharedAccountsClient.fromRow(
            mapOf(
                AccountsContract.COL_ID to "a1",
                AccountsContract.COL_TYPE to "jellyfin",
                AccountsContract.COL_BASE_URL to "https://media.example.com",
                AccountsContract.COL_LOGIN_NAME to "user",
                AccountsContract.COL_USER_ID to "u-9",
                AccountsContract.COL_DISPLAY_NAME to "Home Jellyfin",
                AccountsContract.COL_SYNC_ENABLED to "1",
                AccountsContract.COL_HOST_KEY to null,
                AccountsContract.COL_ALT_URL to "http://192.0.2.10:8096",
                AccountsContract.COL_PREFER_ALT to "0",
                AccountsContract.COL_SECRET to "token-value",
            ),
        )
        assertEquals("a1", shared?.account?.id)
        assertEquals(AccountType.JELLYFIN, shared?.account?.type)
        assertEquals("u-9", shared?.account?.userId)
        assertTrue(shared?.account?.syncEnabled == true)
        assertEquals("http://192.0.2.10:8096", shared?.account?.altUrl)
        assertEquals("token-value", shared?.secret)
    }

    @Test
    fun `row with missing required columns is skipped`() {
        assertNull(SharedAccountsClient.fromRow(emptyMap()))
        assertNull(
            SharedAccountsClient.fromRow(
                mapOf(
                    AccountsContract.COL_ID to "a1",
                    AccountsContract.COL_TYPE to "sftp",
                    AccountsContract.COL_LOGIN_NAME to "user",
                ),
            ),
        )
    }

    @Test
    fun `blank optional columns fall back to login name`() {
        val shared = SharedAccountsClient.fromRow(
            mapOf(
                AccountsContract.COL_ID to "a2",
                AccountsContract.COL_TYPE to "nextcloud",
                AccountsContract.COL_BASE_URL to "https://cloud.example.com",
                AccountsContract.COL_LOGIN_NAME to "user",
                AccountsContract.COL_USER_ID to "",
                AccountsContract.COL_DISPLAY_NAME to null,
            ),
        )
        assertEquals("user", shared?.account?.userId)
        assertEquals("user", shared?.account?.displayName)
        assertNull(shared?.secret)
    }
}
