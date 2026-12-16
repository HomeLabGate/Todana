// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileCopierTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val raw = RawFileBackend()

    private fun node(file: File) = FileNode.raw(file)

    private fun dirs(): Pair<File, File> = tmp.newFolder("src") to tmp.newFolder("dst")

    @Test
    fun copiesFoldersWithProgressAndFreeNames() = runBlocking {
        val (src, dst) = dirs()
        File(src, "a/b").mkdirs()
        File(src, "a/b/x.bin").writeBytes(ByteArray(700_000) { it.toByte() })
        File(src, "a/y.txt").writeText("hi")
        File(dst, "a").mkdirs()
        val seen = mutableListOf<Long>()
        val copier = FileCopier({ raw })
        val total = copier.totalSize(listOf(node(File(src, "a"))))
        assertEquals(700_002L, total)
        assertTrue(copier.copy(node(File(src, "a")), node(dst), total) { seen += it.doneBytes })
        assertEquals(700_002L, seen.last())
        assertTrue(seen.zipWithNext().all { (previous, next) -> next >= previous })
        assertEquals("hi", File(dst, "a (1)/y.txt").readText())
        assertEquals(700_000L, File(dst, "a (1)/b/x.bin").length())
    }

    @Test
    fun cancelRemovesHalfWrittenCopyAndKeepsSource() {
        val (src, dst) = dirs()
        val big = File(src, "big.bin").apply { writeBytes(ByteArray(3_000_000)) }
        val job = Job()
        val copier = FileCopier({ raw })
        val result = runCatching {
            runBlocking(job) {
                copier.copy(node(big), node(dst), big.length()) { progress ->
                    if (progress.doneBytes > 500_000) job.cancel()
                }
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(emptyList<String>(), dst.list()?.toList().orEmpty())
        assertEquals(3_000_000L, big.length())
    }

    @Test
    fun failedWriteLeavesNoPartialFile() = runBlocking {
        val (src, dst) = dirs()
        val file = File(src, "f.bin").apply { writeBytes(ByteArray(600_000)) }
        val failing = object : FileBackend by raw {
            override fun createFile(
                parent: FileNode,
                name: String,
                mime: String,
            ): Pair<FileNode, OutputStream>? {
                val (node, real) = checkNotNull(raw.createFile(parent, name, mime))
                var left = 300_000
                return node to object : OutputStream() {
                    override fun write(value: Int) = real.write(value)

                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        left -= length
                        if (left < 0) throw IOException("disk full")
                        real.write(buffer, offset, length)
                    }

                    override fun close() = real.close()
                }
            }
        }
        assertFalse(FileCopier({ failing }).copy(node(file), node(dst), file.length()) {})
        assertEquals(0, dst.list()?.size)
        assertTrue(file.exists())
    }

    @Test
    fun shortCopyIsNotVerified() = runBlocking {
        val (src, dst) = dirs()
        val file = File(src, "f.bin").apply { writeBytes(ByteArray(1000)) }
        // A server reporting a different size than was written must fail verification.
        val lying = object : FileBackend by raw {
            override fun listAll(dir: FileNode): List<FileNode> = raw.listAll(dir).map {
                if (dir.id == dst.absolutePath) it.copy(size = it.size - 1) else it
            }
        }
        assertFalse(FileCopier({ lying }).copy(node(file), node(dst), 1000) {})
        assertEquals(0, dst.list()?.size)
        assertTrue(file.exists())
    }

    @Test
    fun hiddenChildrenSurviveCopyButStayHiddenInBrowser() = runBlocking {
        val (src, dst) = dirs()
        File(src, ".private").mkdir()
        File(src, ".private/.note").writeText("keep")
        assertTrue(raw.list(node(src)).isEmpty())
        assertTrue(FileCopier({ raw }).copy(node(src), node(dst), 4) {})
        assertEquals("keep", File(dst, "src/.private/.note").readText())
    }

    @Test
    fun truncatedInputDoesNotCountAsSuccessfulCopy() = runBlocking {
        val (src, dst) = dirs()
        val file = File(src, "note").apply { writeText("complete") }
        val copier = FileCopier({ raw }) { "part".byteInputStream() }
        assertFalse(copier.copy(node(file), node(dst), file.length()) {})
        assertTrue(dst.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun cannotPasteIntoDescendant() = runBlocking {
        val (src, _) = dirs()
        val dest = File(src, "child").apply { mkdir() }
        assertFalse(FileCopier({ raw }).copy(node(src), node(dest), 0) {})
        assertTrue(dest.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun failedListingDoesNotBecomeEmptyCopy() = runBlocking {
        val (src, dst) = dirs()
        val missing = node(src)
        src.delete()
        val result = runCatching { FileCopier({ raw }).copy(missing, node(dst), 0) {} }
        assertTrue(result.exceptionOrNull() is IOException)
        assertTrue(dst.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun failedFlushCannotAuthorizeDeletingTheSource() = runBlocking {
        val (src, dst) = dirs()
        val file = File(src, "note").apply { writeText("keep") }
        val failing = object : FileBackend by raw {
            override fun createFile(
                parent: FileNode,
                name: String,
                mime: String,
            ): Pair<FileNode, OutputStream> {
                val (node, output) = checkNotNull(raw.createFile(parent, name, mime))
                return node to object : FilterOutputStream(output) {
                    override fun close() {
                        super.close()
                        throw IOException("late write failure")
                    }
                }
            }
        }
        assertFalse(FileCopier({ failing }).copy(node(file), node(dst), file.length()) {})
        assertTrue(dst.listFiles().orEmpty().isEmpty())
        assertEquals("keep", file.readText())
    }

    @Test
    fun deniedMoveNeverDeletesTheOriginal() = runBlocking {
        val (src, dst) = dirs()
        val original = File(src, "generated.txt").apply { writeText("unchanged") }
        var writes = 0
        var deletes = 0
        val denied = object : FileBackend by raw {
            override fun move(node: FileNode, fromParent: FileNode, toDir: FileNode): FileNode? {
                writes++
                return null
            }
            override fun createFile(parent: FileNode, name: String, mime: String): Pair<FileNode, OutputStream>? {
                writes++
                return null
            }
            override fun delete(node: FileNode): Boolean { deletes++; return false }
        }
        val copier = FileCopier({ denied })
        assertFalse(copier.transfer(node(original), node(src), node(dst).copy(canWrite = false), true, 9L) {})
        assertEquals(0, writes)
        assertFalse(copier.transfer(node(original), node(src), node(dst), true, 9L) {})
        assertEquals(2, writes)
        assertEquals(0, deletes)
        assertEquals("unchanged", original.readText())
        assertTrue(dst.listFiles().orEmpty().isEmpty())
    }

}
