// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountsContractTest {
    @Test
    fun authorityAndUrisMatchTheLauncherProvider() {
        assertEquals("app.nagisumi.home.accounts", AccountsContract.AUTHORITY)
        assertEquals(
            "content://app.nagisumi.home.accounts/accounts",
            AccountsContract.ACCOUNTS_URI,
        )
        assertEquals(
            "content://app.nagisumi.home.accounts/accounts/abc",
            AccountsContract.accountUri("abc"),
        )
    }

    @Test
    fun columnsAreUniqueAndIncludeTheSecret() {
        assertEquals(AccountsContract.COLUMNS.size, AccountsContract.COLUMNS.toSet().size)
        assertTrue(AccountsContract.COL_SECRET in AccountsContract.COLUMNS)
        assertEquals(AccountsContract.COL_ID, AccountsContract.COLUMNS.first())
    }
}
