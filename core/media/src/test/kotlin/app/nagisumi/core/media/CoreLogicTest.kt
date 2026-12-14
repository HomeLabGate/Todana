// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.core.security.PinHasher
import app.nagisumi.core.media.core.text.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test
    fun tagsParseAndFormat() {
        assertEquals(
            listOf("funny", "cooking", "recipes"),
            Tags.parse("#Funny, cooking  #recipes #funny"),
        )
        assertEquals(emptyList<String>(), Tags.parse("  , # "))
        assertEquals("#a #b", Tags.format(listOf("a", "b")))
    }

    @Test
    fun pinHashingUsesARandomSalt() {
        val hashed = PinHasher.hash("1234")
        assertTrue(PinHasher.verify("1234", hashed.salt, hashed.hash))
        assertFalse(PinHasher.verify("4321", hashed.salt, hashed.hash))
        assertNotEquals(hashed.hash, PinHasher.hash("1234").hash)
        assertTrue(PinHasher.isValidPin("0000"))
        assertFalse(PinHasher.isValidPin("12a4"))
        assertFalse(PinHasher.isValidPin("123"))
    }
}
