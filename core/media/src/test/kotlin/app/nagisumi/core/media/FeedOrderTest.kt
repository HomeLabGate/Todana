// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import app.nagisumi.core.media.core.FeedOrder
import app.nagisumi.core.media.core.FeedPos
import app.nagisumi.core.media.core.FolderFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedOrderTest {
    private val ids = (1L..200L).toList()

    @Test
    fun shuffleIsDeterministicAndStableAcrossCollectionChanges() {
        val shuffled = FeedOrder.shuffle(ids, 7)
        val withNew = FeedOrder.shuffle(ids + listOf(500L, 501L), 7)
        assertEquals(shuffled, withNew.filter { it in ids.toSet() })
        assertEquals(shuffled - 50L, FeedOrder.shuffle(ids - 50L, 7))
        assertEquals(shuffled, FeedOrder.shuffle(ids.shuffled(), 7))
        assertEquals(shuffled, FeedOrder.shuffle(ids.reversed(), 7))
        assertNotEquals(shuffled, FeedOrder.shuffle(ids, 43))
        assertEquals(ids.toSet(), shuffled.toSet())
    }

    @Test
    fun mergeKeepsExistingOrderAndAppendsNewIds() {
        assertEquals(
            listOf(3L, 1L, 4L),
            FeedOrder.merge(listOf(3L, 1L, 2L), listOf(1L, 3L, 4L)),
        )
        assertEquals(listOf(1L, 2L), FeedOrder.merge(emptyList(), listOf(1L, 2L)))
    }

    @Test
    fun rebuiltFeedReopensAtSavedItem() {
        val seed = 99L
        val order = FeedOrder.shuffle(ids, seed)
        val watching = order[123]
        val saved = FeedPos(seed, watching, 123)
        val rebuilt = FeedOrder.shuffle(ids, seed)
        val decoded = FeedPos.decode(saved.encode())
        assertEquals(watching, rebuilt[FeedPos.startIndex(rebuilt, -1, decoded, seed)])
        val grown = FeedOrder.shuffle(ids + (300L..320L), seed)
        assertEquals(watching, grown[FeedPos.startIndex(grown, -1, saved, seed)])
        assertEquals(123, FeedPos.startIndex(rebuilt - watching, -1, saved, seed))
    }

    @Test
    fun startIndexPrefersSavedIdThenClampedIndex() {
        val list = listOf(10L, 20L, 30L)
        assertEquals(2, FeedPos.startIndex(list, 30L, null))
        assertEquals(0, FeedPos.startIndex(list, 30L, FeedPos(0, 10L, 0)))
        assertEquals(1, FeedPos.startIndex(list, -1, FeedPos(0, 20L, 0)))
        assertEquals(0, FeedPos.startIndex(list, -1, FeedPos(5, 20L, 1), seed = 6))
        assertEquals(2, FeedPos.startIndex(list, -1, FeedPos(0, 99L, 9)))
        assertEquals(0, FeedPos.startIndex(emptyList(), -1, FeedPos(0, 1L, 3)))
        assertEquals(0, FeedPos.startIndex(list, -1, null))
    }

    @Test
    fun remountUsesLatestSavedPositionOverStartId() {
        val seed = 42L
        val order = FeedOrder.shuffle(ids, seed)
        val firstTapped = order[2]
        val swipedTo = order[15]
        assertEquals(2, FeedPos.startIndex(order, firstTapped, null, seed))
        val latest = FeedPos(seed, swipedTo, 15)
        assertEquals(15, FeedPos.startIndex(order, firstTapped, latest, seed))
        val newSeed = 43L
        val reshuffled = FeedOrder.shuffle(ids, newSeed)
        assertEquals(0, FeedPos.startIndex(reshuffled, -1, latest, newSeed))
    }

    @Test
    fun reorderedHistoryRestoresBySavedIdNotStaleIndex() {
        val original = listOf(30L, 20L, 60L, 10L)
        assertEquals(1, FeedPos.startIndex(original, 20L, null))
        val saved = requireNotNull(FeedPos.decode(FeedPos(0, 60L, 2).encode()))
        val reloaded = listOf(60L, 30L, 20L, 10L)
        assertEquals(0, FeedPos.startIndex(reloaded, 20L, saved))
        val afterWatching = listOf(2L, 6L, 1L, 5L, 4L)
        val oldPosition = FeedPos(0, 2L, 3)
        assertEquals(0, FeedPos.startIndex(afterWatching, 6L, oldPosition))
        assertEquals(
            3,
            FeedPos.startIndex(listOf(6L, 1L, 5L, 4L), 6L, oldPosition),
        )
    }

    @Test
    fun folderFilterMatchesWholeFoldersAndListsParents() {
        val filter = requireNotNull(FolderFilter.decode("3:Clips/2024"))
        assertEquals(FolderFilter(3, "Clips/2024"), filter)
        assertTrue(filter.matches(3, "Clips/2024"))
        assertTrue(filter.matches(3, "Clips/2024/June"))
        assertFalse(filter.matches(3, "Clips/20245"))
        assertFalse(filter.matches(4, "Clips/2024"))
        val whole = requireNotNull(FolderFilter.decode("3:"))
        assertTrue(whole.matches(3, ""))
        assertTrue(whole.matches(3, "a/b"))
        assertNull(FolderFilter.decode(""))
        assertNull(FolderFilter.decode("x:y"))
        assertEquals(filter, FolderFilter.decode(filter.encode()))
        assertEquals(
            listOf("a", "a/b", "a/b/c", "z"),
            FolderFilter.subfolders(listOf("", "a/b/c", "a", "z/")),
        )
    }
}
