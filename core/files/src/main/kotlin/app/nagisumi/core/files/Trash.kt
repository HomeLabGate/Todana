// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import app.nagisumi.core.media.data.db.MediaDatabase
import app.nagisumi.core.media.data.db.MediaEntity
import app.nagisumi.core.media.data.db.TrashEntity
import app.nagisumi.core.media.data.repo.LocalMediaTrash
import app.nagisumi.core.media.data.source.SourceType
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Moves local files into a hidden `.NagisumiTrash/<slot>/` folder on the same storage, so deletion
 * is a rename rather than a copy. Restore uses a collision-free name; expired entries are purged.
 * Server files are never trashed here.
 */
class Trash(private val context: Context, db: MediaDatabase) : LocalMediaTrash {
    private val dao = db.trash()
    private val mediaDao = db.media()
    private val resolver = context.contentResolver

    fun entries() = dao.observe()

    /** Move a local file to Trash. False means nothing was changed. */
    suspend fun put(node: FileNode, mediaId: Long? = null): Boolean = withContext(Dispatchers.IO) {
        val local = if (node.kind == NodeKind.MEDIA) {
            mediaFile(node)?.let { FileNode.raw(it) } ?: return@withContext false
        } else {
            node
        }
        val now = System.currentTimeMillis()
        val slot = "$now-${UUID.randomUUID().toString().take(8)}"
        val entry = runCatching {
            when (local.kind) {
                NodeKind.RAW -> putRaw(local, slot, now)
                NodeKind.SAF -> putSaf(local, slot, now)
                else -> null
            }
        }.getOrNull() ?: return@withContext false
        dao.insert(entry.copy(mediaId = mediaId))
        mediaId?.let { mediaDao.setMissing(listOf(it), true) }
        true
    }

    /** Adapter used by the media library, keeping :core:media independent of this module. */
    override suspend fun put(item: MediaEntity, sourceType: SourceType): Boolean {
        val uri = Uri.parse(item.uri)
        val node = when (sourceType) {
            SourceType.FILE -> {
                val path = uri.path ?: return false
                FileNode.raw(File(path))
            }
            SourceType.SAF_TREE -> {
                if (!DocumentsContract.isDocumentUri(context, uri) ||
                    !DocumentsContract.isTreeUri(uri)
                ) {
                    return false
                }
                val authority = uri.authority ?: return false
                val tree = DocumentsContract.buildTreeDocumentUri(
                    authority,
                    DocumentsContract.getTreeDocumentId(uri),
                )
                FileNode(
                    kind = NodeKind.SAF,
                    id = DocumentsContract.getDocumentId(uri),
                    name = item.name,
                    isDir = false,
                    size = item.size,
                    modified = item.dateModified,
                    mime = item.mime,
                    treeUri = tree.toString(),
                )
            }
            else -> {
                if (uri.scheme != "content") return false
                FileNode(
                    kind = NodeKind.MEDIA,
                    id = item.uri,
                    name = item.name,
                    isDir = false,
                    size = item.size,
                    modified = item.dateModified,
                    mime = item.mime,
                )
            }
        }
        return put(node, item.id)
    }

    /** Move an item back, renamed if its original name is now taken. */
    suspend fun restore(entry: TrashEntity): Boolean = withContext(Dispatchers.IO) {
        val name = runCatching {
            if (entry.kind == NodeKind.RAW.name) restoreRaw(entry) else restoreSaf(entry)
        }.getOrNull() ?: return@withContext false
        dao.delete(entry.id)
        // A renamed restore is a new file to the feed; the next scan picks it up.
        if (name == entry.name) entry.mediaId?.let { mediaDao.setMissing(listOf(it), false) }
        true
    }

    suspend fun deleteForever(entry: TrashEntity) = withContext(Dispatchers.IO) {
        val deleted = runCatching {
            if (entry.kind == NodeKind.RAW.name) {
                File(entry.slotId).deleteRecursively()
            } else {
                entry.treeUri?.let {
                    DocumentsContract.deleteDocument(resolver, doc(it, entry.slotId))
                } ?: false
            }
        }.getOrDefault(false)
        if (deleted) dao.delete(entry.id)
    }

    suspend fun purgeExpired(now: Long = System.currentTimeMillis()) {
        dao.olderThan(now - KEEP_MS).forEach { deleteForever(it) }
    }

    private fun putRaw(node: FileNode, slot: String, now: Long): TrashEntity? {
        val file = File(node.id)
        val volume = context.getSystemService(StorageManager::class.java).getStorageVolume(file)
        val root = volume?.directory ?: return null
        val trash = File(root, DIR)
        val dir = File(trash, slot)
        if (!dir.mkdirs()) return null
        runCatching { File(trash, ".nomedia").createNewFile() }
        val target = File(dir, file.name)
        if (!file.renameTo(target)) {
            dir.delete()
            return null
        }
        rescan(file, target)
        return TrashEntity(
            name = file.name,
            isDir = node.isDir,
            size = node.size,
            deletedAt = now,
            kind = NodeKind.RAW.name,
            treeUri = null,
            originalParent = file.parent ?: return null,
            slotId = dir.absolutePath,
            itemId = target.absolutePath,
        )
    }

    private fun restoreRaw(entry: TrashEntity): String? {
        val source = File(entry.itemId)
        if (!source.exists()) return null
        val parent = File(entry.originalParent).apply { mkdirs() }
        val name = FileNames.unique(entry.name, entry.isDir) { File(parent, it).exists() }
        val target = File(parent, name)
        if (!source.renameTo(target)) return null
        File(entry.slotId).delete()
        rescan(source, target)
        return name
    }

    /** Update MediaStore for old and new paths, including children of moved folders. */
    private fun rescan(from: File, to: File) {
        val moved = to.walk().map { it.absolutePath }.toList()
        val old = moved.map { from.absolutePath + it.removePrefix(to.absolutePath) }
        MediaScannerConnection.scanFile(context, (old + moved).toTypedArray(), null, null)
    }

    /** MediaStore deletion needs all-files access and a usable raw path. */
    private fun mediaFile(node: FileNode): File? = runCatching {
        @Suppress("DEPRECATION")
        val column = MediaStore.MediaColumns.DATA
        resolver.query(node.uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.let(::File) else null
        }
    }.getOrNull()

    private fun doc(tree: String, id: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), id)

    private fun putSaf(node: FileNode, slot: String, now: Long): TrashEntity? {
        val tree = node.treeUri ?: return null
        val item = doc(tree, node.id)
        val path = DocumentsContract.findDocumentPath(resolver, item)?.path ?: return null
        if (path.size < 2) return null
        val parentId = path[path.size - 2]
        val trashId = childId(tree, path.first(), DIR) ?: createSafTrash(tree, path.first())
            ?: return null
        val slotUri = DocumentsContract.createDocument(
            resolver,
            doc(tree, trashId),
            Document.MIME_TYPE_DIR,
            slot,
        ) ?: return null
        val moved = runCatching {
            DocumentsContract.moveDocument(resolver, item, doc(tree, parentId), slotUri)
        }.getOrNull()
        if (moved == null) {
            runCatching { DocumentsContract.deleteDocument(resolver, slotUri) }
            return null
        }
        return TrashEntity(
            name = node.name,
            isDir = node.isDir,
            size = node.size,
            deletedAt = now,
            kind = NodeKind.SAF.name,
            treeUri = tree,
            originalParent = parentId,
            slotId = DocumentsContract.getDocumentId(slotUri),
            itemId = DocumentsContract.getDocumentId(moved),
        )
    }

    private fun createSafTrash(tree: String, rootId: String): String? {
        val uri = DocumentsContract.createDocument(
            resolver,
            doc(tree, rootId),
            Document.MIME_TYPE_DIR,
            DIR,
        ) ?: return null
        runCatching {
            DocumentsContract.createDocument(resolver, uri, "application/octet-stream", ".nomedia")
        }
        return DocumentsContract.getDocumentId(uri)
    }

    private fun restoreSaf(entry: TrashEntity): String? {
        val tree = entry.treeUri ?: return null
        val rootId = DocumentsContract.getTreeDocumentId(Uri.parse(tree))
        // If the original folder is gone, restore to the top of the granted folder.
        val parentId = if (exists(tree, entry.originalParent)) entry.originalParent else rootId
        val taken = names(tree, parentId)
        val name = FileNames.unique(entry.name, entry.isDir) { it.lowercase() in taken }
        var item = doc(tree, entry.itemId)
        if (name != entry.name) {
            item = DocumentsContract.renameDocument(resolver, item, name) ?: return null
        }
        DocumentsContract.moveDocument(
            resolver,
            item,
            doc(tree, entry.slotId),
            doc(tree, parentId),
        ) ?: return null
        runCatching { DocumentsContract.deleteDocument(resolver, doc(tree, entry.slotId)) }
        return name
    }

    private fun exists(tree: String, id: String): Boolean = runCatching {
        resolver.query(
            doc(tree, id),
            arrayOf(Document.COLUMN_DOCUMENT_ID),
            null,
            null,
            null,
        )?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    /** Include hidden children, which the normal browser omits. */
    private fun children(tree: String, dirId: String): List<Pair<String, String>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(tree), dirId)
        val out = mutableListOf<Pair<String, String>>()
        resolver.query(
            uri,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                out += (cursor.getString(0) ?: continue) to (cursor.getString(1) ?: continue)
            }
        }
        return out
    }

    private fun childId(tree: String, dirId: String, name: String) =
        children(tree, dirId).firstOrNull { it.second == name }?.first

    private fun names(tree: String, dirId: String) =
        children(tree, dirId).map { it.second.lowercase() }.toSet()

    companion object {
        const val DIR = ".NagisumiTrash"
        const val KEEP_DAYS = 30
        const val KEEP_MS = KEEP_DAYS * 24L * 60 * 60 * 1000

        /** Days left before purge, rounded up (30 right after deleting), never below zero. */
        fun daysLeft(deletedAt: Long, now: Long): Int {
            val day = 24L * 60 * 60 * 1000
            return ((deletedAt + KEEP_MS - now).coerceAtLeast(0) + day - 1).div(day).toInt()
        }
    }
}
