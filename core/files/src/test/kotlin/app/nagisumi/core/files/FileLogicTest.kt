// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileLogicTest {
    @Test
    fun uniqueNames() {
        val taken = setOf("clip.mp4", "clip (1).mp4", "Photos")
        assertEquals("clip (2).mp4", FileNames.unique("clip.mp4", false) { it in taken })
        assertEquals("new.mp4", FileNames.unique("new.mp4", false) { it in taken })
        assertEquals("Photos (1)", FileNames.unique("Photos", true) { it in taken })
        assertEquals(".nomedia (1)", FileNames.unique(".nomedia", false) { it == ".nomedia" })
    }

    @Test
    fun validNames() {
        assertTrue(FileNames.isValid("My clip.mp4"))
        assertFalse(FileNames.isValid("a/b"))
        assertFalse(FileNames.isValid(" "))
        assertFalse(FileNames.isValid(".."))
    }

    private fun node(name: String, dir: Boolean = false, size: Long = 0, modified: Long = 0) =
        FileNode(NodeKind.RAW, "/x/$name", name, dir, size, modified)

    @Test
    fun sortFoldersFirst() {
        val list = listOf(
            node("b.mp4", size = 5, modified = 3),
            node("Zed", dir = true),
            node("a.txt", size = 9, modified = 1),
            node("alpha", dir = true),
        )
        assertEquals(
            listOf("alpha", "Zed", "a.txt", "b.mp4"),
            FileSort.sort(list, "name", true).map { it.name },
        )
        assertEquals(
            listOf("Zed", "alpha", "b.mp4", "a.txt"),
            FileSort.sort(list, "name", false).map { it.name },
        )
        assertTrue(FileSort.sort(list, "size", false).take(2).all { it.isDir })
        assertEquals("a.txt", FileSort.sort(list, "size", false)[2].name)
        assertEquals("b.mp4", FileSort.sort(list, "date", false)[2].name)
    }

    @Test
    fun mimeAndTrashRetention() {
        assertEquals("video/mp4", Mime.guess("clip.MP4"))
        assertEquals("audio/flac", Mime.guess("track.flac"))
        assertEquals("application/octet-stream", Mime.guess("unknown"))
        assertEquals("video", Mime.category("video/mp4"))
        assertEquals("document", Mime.category("application/pdf"))
        val now = 50L * 24 * 60 * 60 * 1000
        assertEquals(30, Trash.daysLeft(now, now))
        assertEquals(1, Trash.daysLeft(now, now + Trash.KEEP_MS - 1))
        assertEquals(0, Trash.daysLeft(now, now + Trash.KEEP_MS + 1))
    }
}
