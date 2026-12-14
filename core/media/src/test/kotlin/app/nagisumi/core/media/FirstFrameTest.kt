// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.core.FirstFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstFrameTest {
    @Test
    fun onlyTheCurrentItemsFrameCounts() {
        assertEquals(7L, FirstFrame.readyId("7", 7L))
        assertNull(FirstFrame.readyId("6", 7L))
        assertNull(FirstFrame.readyId(null, 7L))
        assertNull(FirstFrame.readyId("7", null))
        assertNull(FirstFrame.readyId("x", 7L))
    }
}
