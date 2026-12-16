// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PasteReviewTest {
    @get:Rule val tmp = TemporaryFolder()
    private val raw = RawFileBackend()
    private fun file(dir: File, name: String, text: String) = File(dir, name).apply { writeText(text) }
    private fun File.node() = FileNode.raw(this)
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    @Test
    fun replacePublishesVerifiedBytesThenRemovesOriginal() = runBlocking {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val src = file(from, "same.txt", "verified new contents")
        val target = file(to, "same.txt", "existing data")
        val expected = digest(src.readBytes())
        val plan = PasteReview { raw }.plan(Clipboard(listOf(src.node()), from.node(), true), to.node())
        val clash = plan.items.single()
        assertTrue(clash.hasClash && clash.canReplace)
        assertEquals(PasteStatus.MOVED, FileCopier({ raw }).transferReviewed(
            clash, to.node(), from.node(), true, PasteChoice.REPLACE,
        ))
        assertArrayEquals(expected, digest(target.readBytes()))
        assertFalse(src.exists())
        assertEquals(listOf("same.txt"), to.list()?.sorted())
    }

    @Test
    fun sameSizeCorruptionDoesNotReplaceOrRemoveOriginal() = runBlocking {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val src = file(from, "same.txt", "original")
        val target = file(to, "same.txt", "keep me")
        val backend = object : FileBackend by raw {
            override fun createFile(parent: FileNode, name: String, mime: String):
                Pair<FileNode, OutputStream> {
                val (node, output) = requireNotNull(raw.createFile(parent, name, mime))
                return node to object : FilterOutputStream(output) {
                    override fun write(b: ByteArray, offset: Int, length: Int) {
                        output.write(ByteArray(length) { 7 })
                    }
                }
            }
        }
        val item = PasteReview { backend }.plan(
            Clipboard(listOf(src.node()), from.node(), true), to.node(),
        ).items.single()
        assertEquals(PasteStatus.FAILED, FileCopier({ backend }).transferReviewed(
            item, to.node(), from.node(), true, PasteChoice.REPLACE,
        ))
        assertEquals("original", src.readText())
        assertEquals("keep me", target.readText())
        assertEquals(listOf("same.txt"), to.list()?.sorted())
    }

    @Test
    fun twoCollisionsGetDistinctNamesAndUnsupportedReplaceCannotRun() = runBlocking {
        val from = tmp.newFolder("from")
        val second = tmp.newFolder("other")
        val to = tmp.newFolder("to")
        val a = file(from, "same.txt", "one")
        val b = file(second, "same.txt", "two")
        val old = file(to, "same.txt", "existing")
        val backend = object : FileBackend by raw {
            override fun supportsAtomicReplace(target: FileNode) = false
        }
        val plan = PasteReview { backend }.plan(
            Clipboard(listOf(a.node(), b.node()), from.node(), false), to.node(),
        )
        assertTrue(plan.items.all { it.hasClash && !it.canReplace })
        val copier = FileCopier({ backend })
        assertEquals(PasteStatus.FAILED, copier.transferReviewed(
            plan.items[0], to.node(), from.node(), false, PasteChoice.REPLACE,
        ))
        for (item in plan.items) {
            assertEquals(PasteStatus.COPIED, copier.transferReviewed(
                item, to.node(), from.node(), false, PasteChoice.KEEP_BOTH,
            ))
        }
        assertEquals("existing", old.readText())
        assertEquals("one", File(to, "same (1).txt").readText())
        assertEquals("two", File(to, "same (2).txt").readText())
    }

    @Test
    fun deniesRevokedGrantFullDestinationAndChangedReplacement() = runBlocking {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val src = file(from, "same.txt", "source")
        val old = file(to, "same.txt", "previous")
        val clip = Clipboard(listOf(src.node()), from.node(), true)
        val item = PasteReview { raw }.plan(clip, to.node()).items.single()
        val revoked = FileCopier({ raw }) { throw SecurityException("Fake grant revoked") }
        assertEquals(PasteStatus.FAILED, revoked.transferReviewed(
            item, to.node(), from.node(), true, PasteChoice.REPLACE,
        ))
        val full = object : FileBackend by raw {
            override fun createFile(parent: FileNode, name: String, mime: String):
                Pair<FileNode, OutputStream>? = throw IOException("Synthetic destination full")
        }
        assertEquals(PasteStatus.FAILED, FileCopier({ full }).transferReviewed(
            item, to.node(), from.node(), true, PasteChoice.REPLACE,
        ))
        old.writeText("updated in another app")
        assertEquals(PasteStatus.FAILED, FileCopier({ raw }).transferReviewed(
            item, to.node(), from.node(), true, PasteChoice.REPLACE,
        ))
        assertEquals("source", src.readText())
        assertEquals("updated in another app", old.readText())
        assertEquals(listOf("same.txt"), to.list()?.sorted())
    }

    @Test
    fun cancelMidBatchPreservesSecondOriginalAndFirstCommittedMove() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val first = file(from, "a.txt", "first")
        val second = File(from, "b.bin").apply { writeBytes(ByteArray(1_000_000)) }
        val expected = digest(second.readBytes())
        val plan = PasteReview { raw }.plan(
            Clipboard(listOf(first.node(), second.node()), from.node(), true), to.node(),
        )
        val job = Job()
        val copier = FileCopier({ raw })
        val result = runCatching {
            runBlocking(job) {
                assertEquals(PasteStatus.MOVED, copier.transferReviewed(
                    plan.items[0], to.node(), from.node(), true, PasteChoice.KEEP_BOTH,
                ))
                copier.transferReviewed(plan.items[1], to.node(), from.node(), true,
                    PasteChoice.KEEP_BOTH) { if (it.doneBytes > 280_000) job.cancel() }
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertFalse(first.exists())
        assertEquals("first", File(to, "a.txt").readText())
        assertArrayEquals(expected, digest(second.readBytes()))
        assertFalse(File(to, "b.bin").exists())
    }
}
