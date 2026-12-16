// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.nagisumi.core.servers.remote.fs.RemoteEntry
import app.nagisumi.core.servers.remote.fs.RemotePaths
import app.nagisumi.core.servers.remote.fs.RemoteStorage
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlin.coroutines.cancellation.CancellationException

/** Operations one storage kind supports. Cross-backend copy/move is done by [FileCopier]. */
interface FileBackend {
    /** Only the browser hides dotfiles. A move needs every child or must fail. */
    fun list(dir: FileNode): List<FileNode> = listAll(dir).filterNot { it.name.startsWith(".") }
    fun listAll(dir: FileNode): List<FileNode>
    fun createDir(parent: FileNode, name: String): FileNode?
    fun createFile(parent: FileNode, name: String, mime: String): Pair<FileNode, OutputStream>?
    fun rename(node: FileNode, newName: String): FileNode?
    fun delete(node: FileNode): Boolean
    fun openInput(node: FileNode): InputStream?

    /** Overwrites an existing file. */
    fun openOutput(node: FileNode): OutputStream? = null

    /** Providers without atomic replacement must never remove an existing destination. */
    fun supportsAtomicReplace(target: FileNode): Boolean = false

    fun replaceVerified(staged: FileNode, expected: FileNode): Boolean = false

    /** Native move within this backend, or null when the caller must copy and delete. */
    fun move(node: FileNode, fromParent: FileNode, toDir: FileNode): FileNode?

    fun exists(parent: FileNode, name: String): Boolean =
        listAll(parent).any { it.name.equals(name, ignoreCase = true) }
}

class RawFileBackend : FileBackend {
    override fun listAll(dir: FileNode): List<FileNode> =
        File(dir.id).listFiles()?.map { FileNode.raw(it) }
            ?: throw IOException("Cannot list folder")

    override fun createDir(parent: FileNode, name: String): FileNode? {
        val file = File(parent.id, name)
        return if (file.mkdir()) FileNode.raw(file) else null
    }

    override fun createFile(
        parent: FileNode,
        name: String,
        mime: String,
    ): Pair<FileNode, OutputStream>? {
        val file = File(parent.id, name)
        return runCatching {
            if (!file.createNewFile()) return null
            try {
                FileNode.raw(file) to file.outputStream()
            } catch (error: IOException) {
                file.delete()
                throw error
            }
        }.getOrNull()
    }

    override fun rename(node: FileNode, newName: String): FileNode? {
        val source = File(node.id)
        val destination = File(source.parentFile, newName)
        return if (!destination.exists() && source.renameTo(destination)) {
            FileNode.raw(destination)
        } else {
            null
        }
    }

    override fun delete(node: FileNode): Boolean = File(node.id).deleteRecursively()

    override fun openInput(node: FileNode): InputStream? =
        runCatching { File(node.id).inputStream() }.getOrNull()

    override fun openOutput(node: FileNode): OutputStream? =
        runCatching { File(node.id).outputStream() }.getOrNull()

    override fun supportsAtomicReplace(target: FileNode): Boolean =
        target.kind == NodeKind.RAW && !target.isDir && target.canWrite &&
            Files.isRegularFile(File(target.id).toPath(), LinkOption.NOFOLLOW_LINKS)

    override fun replaceVerified(staged: FileNode, expected: FileNode): Boolean {
        val source = File(staged.id)
        val destination = File(expected.id)
        if (source.parentFile != destination.parentFile || source == destination) return false
        if (!supportsAtomicReplace(expected) ||
            !Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS)
        ) return false
        val current = FileNode.raw(destination)
        if (current.size != expected.size || current.modified != expected.modified) return false
        return try {
            Files.move(
                source.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override fun move(node: FileNode, fromParent: FileNode, toDir: FileNode): FileNode? {
        val destination = File(toDir.id, node.name)
        if (destination.exists()) return null
        return if (File(node.id).renameTo(destination)) FileNode.raw(destination) else null
    }
}

class SafFileBackend(private val resolver: ContentResolver) : FileBackend {
    private val projection = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
    )

    override fun listAll(dir: FileNode): List<FileNode> {
        val tree = Uri.parse(dir.treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir.id)
        val out = mutableListOf<FileNode>()
        val result = resolver.query(children, projection, null, null, null)
            ?: throw IOException("Cannot list folder")
        result.use { cursor ->
            if (cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                cursor.extras.containsKey(DocumentsContract.EXTRA_ERROR)
            ) {
                throw IOException("Incomplete folder listing")
            }
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: throw IOException("Missing name")
                val mime = cursor.getString(2) ?: throw IOException("Missing type")
                val flags = if (cursor.isNull(5)) 0 else cursor.getInt(5)
                val writableFlags = Document.FLAG_SUPPORTS_WRITE or
                    Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_DELETE
                out += FileNode(
                    kind = NodeKind.SAF,
                    id = cursor.getString(0),
                    name = name,
                    isDir = mime == Document.MIME_TYPE_DIR,
                    size = if (cursor.isNull(3)) 0 else cursor.getLong(3),
                    modified = if (cursor.isNull(4)) 0 else cursor.getLong(4),
                    mime = if (mime == Document.MIME_TYPE_DIR) {
                        mime
                    } else {
                        mime.ifBlank { Mime.guess(name) }
                    },
                    treeUri = dir.treeUri,
                    path = if (dir.path.isEmpty()) name else "${dir.path}/$name",
                    canWrite = flags and writableFlags != 0,
                )
            }
        }
        return out
    }

    private fun nodeFor(
        parent: FileNode,
        documentUri: Uri,
        name: String,
        isDir: Boolean,
        mime: String,
    ) = FileNode(
        kind = NodeKind.SAF,
        id = DocumentsContract.getDocumentId(documentUri),
        name = name,
        isDir = isDir,
        mime = mime,
        modified = System.currentTimeMillis(),
        treeUri = parent.treeUri,
        path = if (parent.path.isEmpty()) name else "${parent.path}/$name",
    )

    override fun createDir(parent: FileNode, name: String): FileNode? = runCatching {
        val uri = DocumentsContract.createDocument(
            resolver,
            parent.uri,
            Document.MIME_TYPE_DIR,
            name,
        ) ?: return null
        nodeFor(parent, uri, name, true, Document.MIME_TYPE_DIR)
    }.getOrNull()

    override fun createFile(
        parent: FileNode,
        name: String,
        mime: String,
    ): Pair<FileNode, OutputStream>? = runCatching {
        val uri = DocumentsContract.createDocument(resolver, parent.uri, mime, name) ?: return null
        val out = try {
            resolver.openOutputStream(uri) ?: throw IOException("Cannot open new document")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
        nodeFor(parent, uri, name, false, mime) to out
    }.getOrNull()

    override fun rename(node: FileNode, newName: String): FileNode? = runCatching {
        val uri = DocumentsContract.renameDocument(resolver, node.uri, newName) ?: return null
        val parentPath = node.path.substringBeforeLast('/', "")
        node.copy(
            id = DocumentsContract.getDocumentId(uri),
            name = newName,
            path = if (parentPath.isEmpty()) newName else "$parentPath/$newName",
        )
    }.getOrNull()

    override fun delete(node: FileNode): Boolean =
        runCatching { DocumentsContract.deleteDocument(resolver, node.uri) }.getOrDefault(false)

    override fun openInput(node: FileNode): InputStream? =
        runCatching { resolver.openInputStream(node.uri) }.getOrNull()

    override fun openOutput(node: FileNode): OutputStream? =
        runCatching { resolver.openOutputStream(node.uri, "wt") }.getOrNull()

    override fun move(node: FileNode, fromParent: FileNode, toDir: FileNode): FileNode? {
        if (node.treeUri != toDir.treeUri) return null
        return runCatching {
            val uri = DocumentsContract.moveDocument(
                resolver,
                node.uri,
                fromParent.uri,
                toDir.uri,
            ) ?: return null
            node.copy(
                id = DocumentsContract.getDocumentId(uri),
                path = "${toDir.path}/${node.name}".trimStart('/'),
            )
        }.getOrNull()
    }
}

/** Turns server failures into null without swallowing coroutine cancellation. */
internal fun <T> serverOp(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: IOException) {
    null
} catch (_: RuntimeException) {
    null
}

/** SFTP/SMB through [RemoteStorage]. List errors surface to the repository. */
class RemoteFileBackend(private val storage: RemoteStorage) : FileBackend {
    private fun account(node: FileNode) = node.treeUri ?: throw IOException("No account")

    private fun child(parent: FileNode, name: String) = RemotePaths.join(parent.id, name)

    override fun listAll(dir: FileNode): List<FileNode> = storage.use(account(dir)) { fs ->
        fs.list(dir.id).filterNot { it.name == "." || it.name == ".." }
            .map { FileNode.remote(account(dir), it) }
    }

    override fun createDir(parent: FileNode, name: String): FileNode? = serverOp {
        storage.use(account(parent)) { fs ->
            val path = child(parent, name)
            fs.mkdir(path)
            val entry = RemoteEntry(path, name, true, 0, System.currentTimeMillis())
            FileNode.remote(account(parent), entry)
        }
    }

    override fun createFile(
        parent: FileNode,
        name: String,
        mime: String,
    ): Pair<FileNode, OutputStream>? = serverOp {
        storage.use(account(parent)) { fs ->
            val path = child(parent, name)
            val entry = RemoteEntry(path, name, false, 0, System.currentTimeMillis())
            FileNode.remote(account(parent), entry) to fs.openWrite(path)
        }
    }

    override fun rename(node: FileNode, newName: String): FileNode? = serverOp {
        storage.use(account(node)) { fs ->
            val to = RemotePaths.join(RemotePaths.parent(node.id), newName)
            fs.rename(node.id, to)
            node.copy(id = to, name = newName, path = to)
        }
    }

    override fun delete(node: FileNode): Boolean = runCatching {
        storage.use(account(node)) { it.delete(node.id, node.isDir) }
        true
    }.getOrDefault(false)

    override fun openInput(node: FileNode): InputStream? = serverOp {
        storage.use(account(node)) { it.openRead(node.id) }
    }

    override fun openOutput(node: FileNode): OutputStream? = serverOp {
        storage.use(account(node)) { it.openWrite(node.id) }
    }

    override fun move(node: FileNode, fromParent: FileNode, toDir: FileNode): FileNode? {
        if (node.treeUri != toDir.treeUri) return null
        return runCatching {
            storage.use(account(node)) { fs ->
                val to = child(toDir, node.name)
                fs.rename(node.id, to)
                node.copy(id = to, path = to)
            }
        }.getOrNull()
    }
}
