// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.core.hash

import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure duplicate detection: group by size, compare a head/tail partial hash, then compute a full
 * SHA-256 only for partial-hash ties.
 */
object DuplicateFinder {
    const val CHUNK: Int = 64 * 1024

    /** Random-access view of one file's bytes. */
    interface ByteSource {
        val size: Long
        fun readRange(offset: Long, length: Int): ByteArray
        fun openStream(): InputStream
    }

    data class Candidate<K>(
        val key: K,
        val size: Long,
        val cachedPartial: String? = null,
        val cachedFull: String? = null,
    )

    fun partialHash(source: ByteSource): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val size = source.size
        digest.update(longToBytes(size))
        val headLength = minOf(CHUNK.toLong(), size).toInt()
        if (headLength > 0) digest.update(source.readRange(0, headLength))
        if (size > CHUNK) {
            val tailLength = minOf(CHUNK.toLong(), size - CHUNK).toInt()
            digest.update(source.readRange(size - tailLength, tailLength))
        }
        return digest.digest().toHex()
    }

    fun fullHash(source: ByteSource): String {
        val digest = MessageDigest.getInstance("SHA-256")
        source.openStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().toHex()
    }

    /**
     * Returns groups of at least two keys with byte-identical full content. [onHashed] reports new
     * hashes for caching; cached hashes avoid reopening the source.
     */
    fun <K> findGroups(
        candidates: List<Candidate<K>>,
        open: (K) -> ByteSource,
        onHashed: (key: K, partial: String?, full: String?) -> Unit = { _, _, _ -> },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<List<K>> {
        val sizeGroups = candidates.filter { it.size > 0 }
            .groupBy { it.size }.values.filter { it.size > 1 }
        val total = sizeGroups.sumOf { it.size }
        var done = 0
        val result = mutableListOf<List<K>>()
        for (group in sizeGroups) {
            val partials = group.map { candidate ->
                val partial = candidate.cachedPartial ?: partialHash(open(candidate.key)).also {
                    onHashed(candidate.key, it, null)
                }
                done++
                onProgress(done, total)
                candidate to partial
            }
            val partialTies = partials.groupBy({ it.second }, { it.first }).values
                .filter { it.size > 1 }
            for (tie in partialTies) {
                val fulls = tie.map { candidate ->
                    val full = candidate.cachedFull ?: fullHash(open(candidate.key)).also {
                        onHashed(candidate.key, null, it)
                    }
                    candidate.key to full
                }
                fulls.groupBy({ it.second }, { it.first }).values
                    .filter { it.size > 1 }.forEach { result += it }
            }
        }
        return result
    }

    private fun longToBytes(value: Long): ByteArray =
        ByteArray(8) { index -> (value ushr (8 * index)).toByte() }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
