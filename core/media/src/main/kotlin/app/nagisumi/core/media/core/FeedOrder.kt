// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.core

/** Stable ordering helpers for feeds. */
object FeedOrder {
    /**
     * Deterministic shuffle: each id gets its own seeded sort key, so adding or removing an item
     * never reshuffles the others. The random feed survives rescans, restarts and screen lock.
     */
    fun shuffle(ids: List<Long>, seed: Long): List<Long> =
        ids.sortedWith(compareBy<Long> { mix(it xor seed) }.thenBy { it })

    /** SplitMix64 finaliser: a cheap, well-spread hash. */
    internal fun mix(value: Long): Long {
        var z = value + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** Keeps known ids in place, removes missing ids and appends new ids in the supplied order. */
    fun merge(snapshot: List<Long>, latest: List<Long>): List<Long> {
        val latestSet = latest.toHashSet()
        val kept = snapshot.filter { it in latestSet }
        val keptSet = kept.toHashSet()
        return kept + latest.filter { it !in keptSet }
    }
}

/** Saved-feed folder filter: "" = all folders; otherwise "<sourceId>:<sub/path>". */
data class FolderFilter(val sourceId: Long, val path: String = "") {
    fun encode(): String = "$sourceId:$path"

    fun matches(sourceId: Long, relativePath: String): Boolean =
        sourceId == this.sourceId &&
            (path.isEmpty() || relativePath == path || relativePath.startsWith("$path/"))

    companion object {
        fun decode(value: String?): FolderFilter? {
            if (value.isNullOrBlank()) return null
            val id = value.substringBefore(':').toLongOrNull() ?: return null
            return FolderFilter(id, value.substringAfter(':', "").trim('/'))
        }

        /** Every folder containing media, with its parents, sorted by path. */
        fun subfolders(paths: Collection<String>): List<String> {
            val out = sortedSetOf<String>()
            for (path in paths) {
                val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
                for (i in 1..parts.size) out += parts.subList(0, i).joinToString("/")
            }
            return out.toList()
        }
    }
}
