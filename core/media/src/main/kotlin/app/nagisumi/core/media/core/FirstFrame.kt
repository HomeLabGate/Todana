// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.core

/** A feed page is shown only after the first frame of that item, never a stale frame. */
object FirstFrame {
    /** Item id to mark ready, or null when the frame belongs to another (or no) item. */
    fun readyId(renderedMediaId: String?, currentId: Long?): Long? {
        val id = renderedMediaId?.toLongOrNull() ?: return null
        return id.takeIf { it == currentId }
    }
}
