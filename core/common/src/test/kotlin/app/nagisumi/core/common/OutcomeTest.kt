// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OutcomeTest {
    @Test
    fun mapTransformsOkValue() {
        val outcome: Outcome<Int> = Outcome.Ok(21)

        assertEquals(Outcome.Ok("21"), outcome.map { it.toString() })
    }

    @Test
    fun mapKeepsErrWithoutCallingTransform() {
        val outcome: Outcome<Int> = Outcome.Err(IllegalStateException("boom"), "failed")
        var called = false

        val transformed = outcome.map {
            called = true
            it.toString()
        }

        assertSame(outcome, transformed)
        assertFalse(called)
    }

    @Test
    fun getOrNullReturnsOkValue() {
        assertEquals("value", Outcome.Ok("value").getOrNull())
    }

    @Test
    fun getOrNullReturnsNullForErr() {
        val outcome = Outcome.Err(IllegalStateException("boom"), "failed")

        assertNull(outcome.getOrNull())
    }
}
