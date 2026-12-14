// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.core.hash.DuplicateFinder
import java.io.ByteArrayInputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFinderTest {
    private class MemorySource(val bytes: ByteArray) : DuplicateFinder.ByteSource {
        var opens = 0
        override val size: Long get() = bytes.size.toLong()

        override fun readRange(offset: Long, length: Int): ByteArray {
            opens++
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }

        override fun openStream() = ByteArrayInputStream(bytes).also { opens++ }
    }

    private fun bytes(count: Int, seed: Int) = Random(seed).nextBytes(count)

    @Test
    fun identicalFilesAreGrouped() {
        val a = bytes(300_000, 1)
        val files = mapOf(
            "a" to MemorySource(a),
            "b" to MemorySource(a.copyOf()),
            "c" to MemorySource(bytes(300_000, 2)),
        )
        val groups = DuplicateFinder.findGroups(
            files.map { DuplicateFinder.Candidate(it.key, it.value.size) },
            { files.getValue(it) },
        )
        assertEquals(1, groups.size)
        assertEquals(setOf("a", "b"), groups.single().toSet())
    }

    @Test
    fun middleDifferenceIsCaughtByFullHash() {
        val a = bytes(400_000, 3)
        val b = a.copyOf().also { it[200_000] = (it[200_000] + 1).toByte() }
        val sourceA = MemorySource(a)
        val sourceB = MemorySource(b)
        assertEquals(DuplicateFinder.partialHash(sourceA), DuplicateFinder.partialHash(sourceB))
        assertNotEquals(DuplicateFinder.fullHash(sourceA), DuplicateFinder.fullHash(sourceB))
        val groups = DuplicateFinder.findGroups(
            listOf(
                DuplicateFinder.Candidate("a", sourceA.size),
                DuplicateFinder.Candidate("b", sourceB.size),
            ),
            { if (it == "a") sourceA else sourceB },
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun differentSizesAreNeverOpened() {
        val x = MemorySource(bytes(1000, 4))
        val y = MemorySource(bytes(2000, 4))
        val groups = DuplicateFinder.findGroups(
            listOf(
                DuplicateFinder.Candidate("x", x.size),
                DuplicateFinder.Candidate("y", y.size),
            ),
            { if (it == "x") x else y },
        )
        assertTrue(groups.isEmpty())
        assertEquals(0, x.opens + y.opens)
    }

    @Test
    fun cachedHashesSkipIo() {
        val source = MemorySource(bytes(10, 5))
        val groups = DuplicateFinder.findGroups(
            listOf(
                DuplicateFinder.Candidate("a", 10, "p", "f"),
                DuplicateFinder.Candidate("b", 10, "p", "f"),
            ),
            { source },
        )
        assertEquals(listOf(listOf("a", "b")), groups)
        assertEquals(0, source.opens)
    }

    @Test
    fun smallFilesReportEveryNewHash() {
        val bytes = bytes(100, 6)
        val hashed = mutableListOf<String>()
        val progress = mutableListOf<Pair<Int, Int>>()
        val groups = DuplicateFinder.findGroups(
            listOf(
                DuplicateFinder.Candidate("a", 100),
                DuplicateFinder.Candidate("b", 100),
            ),
            { MemorySource(bytes) },
            onHashed = { key, _, _ -> hashed += key },
            onProgress = { done, total -> progress += done to total },
        )
        assertEquals(1, groups.size)
        assertEquals(4, hashed.size)
        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }
}
