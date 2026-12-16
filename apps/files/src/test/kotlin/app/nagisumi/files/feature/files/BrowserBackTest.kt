// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserBackTest {
    @Test fun handlesTransientUiBeforeLeavingFolder() {
        assertEquals(BrowserBack.CLEAR_SELECTION, browserBackAction(true, true, 3))
        assertEquals(BrowserBack.CLOSE_SEARCH, browserBackAction(false, true, 3))
        assertEquals(BrowserBack.PARENT, browserBackAction(false, false, 3))
        assertEquals(BrowserBack.LEAVE, browserBackAction(false, false, 1))
    }
}
