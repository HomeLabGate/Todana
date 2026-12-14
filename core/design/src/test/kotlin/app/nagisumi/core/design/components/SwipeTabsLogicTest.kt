// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeTabsLogicTest {
    @Test
    fun swipeTabTargets() {
        assertEquals(1, SwipeTabsLogic.target(0, 4, -100f, 72f))
        assertEquals(0, SwipeTabsLogic.target(0, 4, 100f, 72f))
        assertEquals(3, SwipeTabsLogic.target(3, 4, -100f, 72f))
        assertEquals(2, SwipeTabsLogic.target(3, 4, 80f, 72f))
        assertEquals(2, SwipeTabsLogic.target(2, 4, 30f, 72f))
    }
}
