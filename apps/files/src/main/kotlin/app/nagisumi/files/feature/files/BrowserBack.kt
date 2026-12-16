// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.feature.files

internal enum class BrowserBack { CLEAR_SELECTION, CLOSE_SEARCH, PARENT, LEAVE }

internal fun browserBackAction(selection: Boolean, searching: Boolean, depth: Int): BrowserBack = when {
    selection -> BrowserBack.CLEAR_SELECTION
    searching -> BrowserBack.CLOSE_SEARCH
    depth > 1 -> BrowserBack.PARENT
    else -> BrowserBack.LEAVE
}
