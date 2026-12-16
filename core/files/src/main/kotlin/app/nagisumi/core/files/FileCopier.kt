// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.IOException
import java.io.InputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Current item and bytes done/total across a paste. A total of 0 means unknown. */
data class PasteProgress(val name: String, val doneBytes: Long, val totalBytes: Long)

/**
 * Copies files and folders between any two backends. Cancellation stops between 256 KiB blocks
 * and removes the half-written copy. Moves may delete sources only after a size-verified copy.
 */
class FileCopier(
    private val backendFor: (FileNode) -> FileBackend,
    private val openInput: (FileNode) -> InputStream? = { backendFor(it).openInput(it) },
) {
    private var done = 0L
    private var total = 0L
    private var report: (PasteProgress) -> Unit = {}

    /** Sum file sizes below [nodes] for progress reporting. */
    fun totalSize(nodes: List<FileNode>): Long = nodes.sumOf { node ->
        if (node.isDir) {
            runCatching { totalSize(backendFor(node).listAll(node)) }.getOrDefault(0L)
        } else {
            node.size
        }
    }

    /** Copy [src] into [destDir] under a free name; true only after everything is verified. */
    suspend fun copy(
        src: FileNode,
        destDir: FileNode,
        totalBytes: Long,
        onProgress: (PasteProgress) -> Unit,
    ): Boolean {
        if (insideSource(src, destDir)) return false
        done = 0L
        total = totalBytes
        report = onProgress
        return copyNode(src, destDir) != null
    }

    /** Transfer one item; a denied or unverified copy can never remove its source. */
    suspend fun transfer(
        source: FileNode,
        fromParent: FileNode,
        target: FileNode,
        move: Boolean,
        totalBytes: Long,
        onProgress: (PasteProgress) -> Unit,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!target.canWrite || insideSource(source, target)) return false
        val origin = backendFor(source)
        val native = if (move && source.kind == target.kind &&
            !backendFor(target).exists(target, source.name)
        ) origin.move(source, fromParent, target) else null
        if (native != null) return true
        if (!copy(source, target, totalBytes, onProgress)) return false
        currentCoroutineContext().ensureActive()
        return !move || origin.delete(source)
    }

    /** Commit one reviewed item; cancellation before commit keeps the source intact. */
    suspend fun transferReviewed(
        item: PasteItem,
        target: FileNode,
        sourceParent: FileNode,
        move: Boolean,
        choice: PasteChoice,
        totalBytes: Long = 0,
        onProgress: (PasteProgress) -> Unit = {},
    ): PasteStatus {
        currentCoroutineContext().ensureActive()
        if (choice == PasteChoice.SKIP) return PasteStatus.SKIPPED
        val source = item.source
        if (!target.canWrite || insideSource(source, target)) return PasteStatus.FAILED
        if (choice == PasteChoice.REPLACE && (!item.canReplace || item.clash == null)) {
            return PasteStatus.FAILED
        }
        if (choice == PasteChoice.REPLACE && source.kind == NodeKind.RAW &&
            sameRawFile(source, item.clash ?: return PasteStatus.FAILED)
        ) return PasteStatus.FAILED
        if (move && source.kind == NodeKind.MEDIA) return PasteStatus.FAILED

        done = 0L
        total = totalBytes
        report = onProgress
        val backend = backendFor(target)
        val expected = item.clash.takeIf { choice == PasteChoice.REPLACE }
        // A replacement is published only after the staged sibling has passed a read-back hash.
        val temporary = expected?.let { ".nagisumi-stage-${UUID.randomUUID()}" }
        val copied = try {
            copyNode(source, target, forcedName = temporary, hashVerify = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        } ?: return PasteStatus.FAILED

        try {
            currentCoroutineContext().ensureActive()
        } catch (e: CancellationException) {
            runCatching { backend.delete(copied) }
            throw e
        }
        if (expected != null && !backend.replaceVerified(copied, expected)) {
            runCatching { backend.delete(copied) }
            return PasteStatus.FAILED
        }
        if (!move) return PasteStatus.COPIED

        // No cancellation point between publishing a verified copy and reporting its result.
        val removed = runCatching {
            val origin = backendFor(source)
            val actualParent = if (source.kind == NodeKind.RAW) {
                File(source.id).parentFile?.let(FileNode::raw) ?: sourceParent
            } else sourceParent
            val present = origin.listAll(actualParent)
                .firstOrNull { it.key == source.key }
            present != null && present.size == source.size && present.modified == source.modified &&
                origin.delete(source)
        }.getOrDefault(false)
        return if (removed) PasteStatus.MOVED else PasteStatus.SOURCE_RETAINED
    }

    private suspend fun copyNode(
        src: FileNode,
        destDir: FileNode,
        forcedName: String? = null,
        hashVerify: Boolean = false,
    ): FileNode? {
        currentCoroutineContext().ensureActive()
        if (!FileNames.isValid(src.name)) return null
        if (hashVerify && src.kind == NodeKind.RAW && Files.isSymbolicLink(File(src.id).toPath())) {
            return null
        }
        val destinationBackend = backendFor(destDir)
        val existing = destinationBackend.listAll(destDir).map { it.name.lowercase() }.toSet()
        val name = forcedName ?: FileNames.unique(src.name, src.isDir) { it.lowercase() in existing }
        if (src.isDir) {
            val newDir = destinationBackend.createDir(destDir, name) ?: return null
            val copied = try {
                backendFor(src).listAll(src).all {
                    copyNode(it, newDir, hashVerify = hashVerify) != null
                }
            } catch (error: Throwable) {
                runCatching { destinationBackend.delete(newDir) }
                throw error
            }
            if (!copied) runCatching { destinationBackend.delete(newDir) }
            return newDir.takeIf { copied }
        }
        val input = openInput(src) ?: return null
        val created = try {
            destinationBackend.createFile(destDir, name, src.mime.ifBlank { Mime.guess(name) })
        } catch (e: CancellationException) {
            input.close()
            throw e
        } catch (_: Exception) {
            null
        }
        if (created == null) {
            input.close()
            return null
        }
        val (node, output) = created
        val sourceHash = if (hashVerify) MessageDigest.getInstance("SHA-256") else null
        var written = 0L
        val copied = try {
            input.use { source ->
                output.use { destination ->
                    val buffer = ByteArray(BLOCK_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        destination.write(buffer, 0, count)
                        sourceHash?.update(buffer, 0, count)
                        written += count
                        done += count
                        report(PasteProgress(src.name, done, total))
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            (src.size <= 0 || src.size == written) &&
                verified(destinationBackend, destDir, node, written) &&
                (sourceHash == null || readBackMatches(destinationBackend, node, sourceHash.digest()))
        } catch (error: Throwable) {
            runCatching { destinationBackend.delete(node) }
            if (error is CancellationException) throw error
            if (error is IOException || error is RuntimeException) return null
            throw error
        }
        if (!copied) runCatching { destinationBackend.delete(node) }
        return node.takeIf { copied }
    }

    private suspend fun readBackMatches(
        backend: FileBackend, node: FileNode, expected: ByteArray,
    ): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = backend.openInput(node) ?: return false
        input.use {
            val buffer = ByteArray(BLOCK_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = it.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return MessageDigest.isEqual(expected, digest.digest())
    }

    private fun sameRawFile(source: FileNode, target: FileNode): Boolean = try {
        Files.isSameFile(File(source.id).toPath(), File(target.id).toPath())
    } catch (_: IOException) {
        true // If identity cannot be established, don't replace.
    } catch (_: SecurityException) {
        true
    }

    private fun verified(
        backend: FileBackend,
        dir: FileNode,
        node: FileNode,
        written: Long,
    ): Boolean = runCatching {
        backend.listAll(dir).firstOrNull { it.key == node.key }?.size == written
    }.getOrDefault(false)

    internal companion object {
        fun insideSource(src: FileNode, dest: FileNode): Boolean {
            if (!src.isDir || src.kind != dest.kind || src.treeUri != dest.treeUri) return false
            if (src.id == dest.id) return true
            val parent = src.path.trimEnd('/')
            return parent.isNotEmpty() && dest.path.startsWith("$parent/")
        }

        private const val BLOCK_SIZE = 256 * 1024
    }
}
