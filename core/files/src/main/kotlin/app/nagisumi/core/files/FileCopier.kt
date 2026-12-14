// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.IOException
import java.io.InputStream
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
        return copyNode(src, destDir)
    }

    private suspend fun copyNode(src: FileNode, destDir: FileNode): Boolean {
        currentCoroutineContext().ensureActive()
        if (!FileNames.isValid(src.name)) return false
        val destinationBackend = backendFor(destDir)
        val existing = destinationBackend.listAll(destDir).map { it.name.lowercase() }.toSet()
        val name = FileNames.unique(src.name, src.isDir) { it.lowercase() in existing }
        if (src.isDir) {
            val newDir = destinationBackend.createDir(destDir, name) ?: return false
            val copied = try {
                backendFor(src).listAll(src).all { copyNode(it, newDir) }
            } catch (error: Throwable) {
                destinationBackend.delete(newDir)
                throw error
            }
            if (!copied) destinationBackend.delete(newDir)
            return copied
        }
        val input = openInput(src) ?: return false
        val created = runCatching {
            destinationBackend.createFile(
                destDir,
                name,
                src.mime.ifBlank { Mime.guess(name) },
            )
        }.getOrNull()
        if (created == null) {
            input.close()
            return false
        }
        val (node, output) = created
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
                        written += count
                        done += count
                        report(PasteProgress(src.name, done, total))
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            (src.size <= 0 || src.size == written) &&
                verified(destinationBackend, destDir, node, written)
        } catch (error: Throwable) {
            runCatching { destinationBackend.delete(node) }
            if (error is kotlin.coroutines.cancellation.CancellationException) throw error
            if (error is IOException || error is RuntimeException) return false
            throw error
        }
        if (!copied) runCatching { destinationBackend.delete(node) }
        return copied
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
