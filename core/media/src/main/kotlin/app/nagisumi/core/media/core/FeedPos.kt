// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.core

/** The current item, index and shuffle seed in a feed tab, persisted across recreation. */
data class FeedPos(val seed: Long, val id: Long, val index: Int) {
    fun encode(): String = "$seed,$id,$index"

    companion object {
        fun decode(s: String?): FeedPos? {
            val p = s?.split(',') ?: return null
            if (p.size != 3) return null
            return FeedPos(
                p[0].toLongOrNull() ?: return null,
                p[1].toLongOrNull() ?: return null,
                p[2].toIntOrNull() ?: return null,
            )
        }

        /** A matching saved position wins; otherwise use the one-time landing item. */
        fun startIndex(ids: List<Long>, startId: Long, saved: FeedPos?, seed: Long = 0L): Int {
            if (ids.isEmpty()) return 0
            if (saved != null && saved.seed == seed) {
                ids.indexOf(saved.id).takeIf { it >= 0 }?.let { return it }
                return saved.index.coerceIn(0, ids.size - 1)
            }
            if (startId >= 0) ids.indexOf(startId).takeIf { it >= 0 }?.let { return it }
            return 0
        }
    }
}
