// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.StringRes
import app.nagisumi.core.servers.remote.fs.HostKeyMismatchException
import app.nagisumi.core.servers.remote.fs.RemoteStorage
import app.nagisumi.core.servers.remote.fs.UnknownHostKeyException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

enum class Category(@StringRes val labelRes: Int) {
    VIDEOS(R.string.category_videos),
    IMAGES(R.string.category_images),
    AUDIO(R.string.category_audio),
    DOCUMENTS(R.string.category_documents),
    DOWNLOADS(R.string.category_downloads),
    APKS(R.string.category_apks),
}

data class StorageSummary(
    val total: Long,
    val free: Long,
    val byCategory: Map<Category, Long>,
) {
    val used: Long get() = total - free
}

data class Clipboard(val nodes: List<FileNode>, val fromParent: FileNode, val move: Boolean)

data class OpResult(val ok: Int, val failed: Int)

/** Roots, browsing, MediaStore categories, storage summaries and file operations. */
class FileRepository(
    private val context: Context,
    storage: RemoteStorage,
    private val trash: Trash? = null,
) {
    private val resolver = context.contentResolver
    val raw = RawFileBackend()
    val saf = SafFileBackend(resolver)
    val remote = RemoteFileBackend(storage)

    /** Last listing or server error, displayed by the browser. */
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors

    private val _clipboard = MutableStateFlow<Clipboard?>(null)
    val clipboard: StateFlow<Clipboard?> = _clipboard.asStateFlow()

    fun setClipboard(value: Clipboard?) {
        _clipboard.value = value
    }

    fun backend(node: FileNode): FileBackend = when (node.kind) {
        NodeKind.RAW -> raw
        NodeKind.REMOTE -> remote
        else -> saf
    }

    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    fun internalRoot(): FileNode = FileNode.raw(Environment.getExternalStorageDirectory())
        .copy(name = context.getString(R.string.internal_storage))

    /** SAF folders the user granted through persisted tree permissions. */
    fun grantedTrees(): List<FileNode> = resolver.persistedUriPermissions
        .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
        .map { permission ->
            val documentId = DocumentsContract.getTreeDocumentId(permission.uri)
            val fallback = if (documentId.startsWith("primary")) {
                context.getString(R.string.internal_storage)
            } else {
                documentId
            }
            FileNode(
                kind = NodeKind.SAF,
                id = documentId,
                name = documentId.substringAfter(':').substringAfterLast('/').ifBlank { fallback },
                isDir = true,
                mime = DocumentsContract.Document.MIME_TYPE_DIR,
                treeUri = permission.uri.toString(),
                canWrite = permission.isWritePermission,
            )
        }

    suspend fun list(dir: FileNode): List<FileNode> = withContext(Dispatchers.IO) {
        try {
            backend(dir).list(dir)
        } catch (error: Exception) {
            _errors.tryEmit(describeError(error))
            emptyList()
        }
    }

    /** Copy a remote file into app cache so another app can open or share it. */
    suspend fun fetchToCache(
        node: FileNode,
        onProgress: (Float) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        if (node.kind != NodeKind.REMOTE) return@withContext null
        val path = "remote/${node.treeUri}/${node.id.hashCode().toUInt()}"
        val dir = File(context.cacheDir, path).apply { mkdirs() }
        val out = File(dir, node.name)
        if (out.isFile && out.length() == node.size && out.lastModified() >= node.modified) {
            return@withContext out
        }
        try {
            remote.openInput(node)?.use { input ->
                out.outputStream().use { output ->
                    val buffer = ByteArray(BLOCK_SIZE)
                    var done = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        done += count
                        if (node.size > 0) onProgress(done.toFloat() / node.size)
                    }
                }
            } ?: return@withContext null
            out
        } catch (error: Exception) {
            out.delete()
            _errors.tryEmit(describeError(error))
            null
        }
    }

    /** Convert common backend failures to user-facing, localized messages. */
    fun describeError(error: Exception): String = when (error) {
        is HostKeyMismatchException -> context.getString(R.string.server_host_key_changed)
        is UnknownHostKeyException -> context.getString(R.string.server_host_key_untrusted)
        is UnknownHostException -> context.getString(R.string.server_not_found)
        is ConnectException, is SocketTimeoutException -> {
            context.getString(R.string.server_connection_failed)
        }
        is ArchiveLimitException -> when (error.limit) {
            ArchiveLimit.ENTRIES -> context.getString(R.string.archive_too_many_entries)
            ArchiveLimit.SIZE -> context.getString(R.string.archive_too_large)
            ArchiveLimit.RATIO -> context.getString(R.string.archive_suspicious_ratio)
        }
        else -> error.message?.take(MAX_ERROR_LENGTH) ?: error.javaClass.simpleName
    }

    suspend fun createDir(parent: FileNode, name: String): FileNode? = withContext(Dispatchers.IO) {
        val backend = backend(parent)
        try {
            val existing = backend.listAll(parent).map { it.name.lowercase() }.toSet()
            backend.createDir(parent, FileNames.unique(name, true) { it.lowercase() in existing })
        } catch (error: Exception) {
            _errors.tryEmit(describeError(error))
            null
        }
    }

    suspend fun rename(node: FileNode, newName: String): FileNode? = withContext(Dispatchers.IO) {
        backend(node).rename(node, newName)
    }

    /** Local files go to Trash when available; server files are deleted on the server. */
    suspend fun delete(nodes: List<FileNode>): OpResult = withContext(Dispatchers.IO) {
        var ok = 0
        var failed = 0
        nodes.forEach { node ->
            val done = when {
                node.kind == NodeKind.REMOTE -> backend(node).delete(node)
                trash != null -> trash.put(node)
                node.kind == NodeKind.MEDIA -> {
                    runCatching { resolver.delete(node.uri, null, null) > 0 }.getOrDefault(false)
                }
                else -> backend(node).delete(node)
            }
            if (done) ok++ else failed++
        }
        OpResult(ok, failed)
    }

    /**
     * Paste into [dest]. Native moves stay on one storage; other moves delete sources only after a
     * verified copy. Cancelling the caller removes a half-written destination at the next block.
     */
    suspend fun paste(
        clip: Clipboard,
        dest: FileNode,
        onProgress: (PasteProgress) -> Unit = {},
    ): OpResult = withContext(Dispatchers.IO) {
        var ok = 0
        var failed = 0
        val copier = FileCopier(::backend) { node ->
            if (node.kind == NodeKind.MEDIA) {
                resolver.openInputStream(node.uri)
            } else {
                backend(node).openInput(node)
            }
        }
        val sizes = clip.nodes.map { node ->
            ensureActive()
            copier.totalSize(listOf(node))
        }
        val total = sizes.sum()
        var completed = 0L
        for ((index, node) in clip.nodes.withIndex()) {
            ensureActive()
            onProgress(PasteProgress(node.name, completed, total))
            if (FileCopier.insideSource(node, dest)) {
                failed++
                continue
            }
            val success = runCatching {
                val native = if (clip.move && node.kind == dest.kind &&
                    !backend(dest).exists(dest, node.name)
                ) {
                    backend(node).move(node, clip.fromParent, dest)
                } else {
                    null
                }
                if (native != null) {
                    true
                } else {
                    val copied = copier.copy(node, dest, total) { progress ->
                        onProgress(progress.copy(doneBytes = completed + progress.doneBytes))
                    }
                    ensureActive()
                    copied && (!clip.move || backend(node).delete(node))
                }
            }.onFailure {
                if (it is kotlin.coroutines.cancellation.CancellationException) throw it
            }.getOrDefault(false)
            if (success) {
                completed += sizes[index]
                onProgress(PasteProgress(node.name, completed, total))
                ok++
            } else {
                failed++
            }
        }
        // Keep the clipboard on cancellation and never clear a newer selection.
        if (clip.move && failed == 0) _clipboard.compareAndSet(clip, null)
        OpResult(ok, failed)
    }

    /** Bounded recursive name search below [root]. */
    suspend fun search(
        root: FileNode,
        query: String,
        limit: Int = 300,
    ): List<FileNode> = withContext(Dispatchers.IO) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return@withContext emptyList()
        val out = mutableListOf<FileNode>()
        val stack = ArrayDeque<FileNode>().apply { add(root) }
        var visited = 0
        while (stack.isNotEmpty() && out.size < limit && visited < MAX_SEARCH_VISITS) {
            val dir = stack.removeLast()
            for (child in list(dir)) {
                if (out.size >= limit || visited >= MAX_SEARCH_VISITS) break
                visited++
                if (child.name.lowercase().contains(needle)) out += child
                if (child.isDir) stack.addLast(child)
            }
        }
        out
    }

    private fun categoryQuery(category: Category): Triple<Uri, String?, Array<String>?> {
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        return when (category) {
            Category.VIDEOS -> Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.IMAGES -> Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.AUDIO -> Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.DOWNLOADS -> Triple(MediaStore.Downloads.EXTERNAL_CONTENT_URI, null, null)
            Category.APKS -> Triple(
                files,
                "${MediaStore.Files.FileColumns.MIME_TYPE} = ?",
                arrayOf("application/vnd.android.package-archive"),
            )
            Category.DOCUMENTS -> Triple(
                files,
                documentSelection(),
                arrayOf(
                    "text/%",
                    "text/csv",
                    "text/comma-separated-values",
                    "text/tab-separated-values",
                    "application/pdf",
                    "application/msword",
                    "application/vnd.ms-excel",
                    "application/vnd.ms-powerpoint",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                    "application/vnd.oasis.opendocument.text",
                    "application/epub+zip",
                    "%.csv",
                    "%.tsv",
                ),
            )
        }
    }

    private fun documentSelection(): String {
        val mime = MediaStore.Files.FileColumns.MIME_TYPE
        val name = MediaStore.MediaColumns.DISPLAY_NAME
        // Match .csv/.tsv by name as MediaStore may not classify them as text.
        return "$mime LIKE ? OR $mime IN (?,?,?,?,?,?,?,?,?,?,?,?)" +
            " OR $name LIKE ? OR $name LIKE ?"
    }

    suspend fun category(category: Category, limit: Int = 5000): List<FileNode> =
        withContext(Dispatchers.IO) {
            val (uri, selection, args) = categoryQuery(category)
            queryMedia(
                uri,
                selection,
                args,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                limit,
            )
        }

    suspend fun recent(limit: Int = 40): List<FileNode> = withContext(Dispatchers.IO) {
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val mediaType = MediaStore.Files.FileColumns.MEDIA_TYPE
        val mime = MediaStore.Files.FileColumns.MIME_TYPE
        queryMedia(
            files,
            "$mediaType IN (1,2,3) OR $mime = 'application/pdf'",
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            limit,
        )
    }

    private fun queryMedia(
        uri: Uri,
        selection: String?,
        args: Array<String>?,
        order: String,
        limit: Int,
    ): List<FileNode> {
        val columns = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val out = mutableListOf<FileNode>()
        runCatching {
            resolver.query(uri, columns, selection, args, order)?.use { cursor ->
                while (cursor.moveToNext() && out.size < limit) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1) ?: continue
                    out += FileNode(
                        kind = NodeKind.MEDIA,
                        id = ContentUris.withAppendedId(uri, id).toString(),
                        name = name,
                        isDir = false,
                        size = cursor.getLong(2),
                        modified = cursor.getLong(3) * 1000,
                        mime = cursor.getString(4) ?: Mime.guess(name),
                        path = (cursor.getString(5) ?: "") + name,
                    )
                }
            }
        }
        return out
    }

    suspend fun storageSummary(): StorageSummary = withContext(Dispatchers.IO) {
        val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
        val sizes = Category.entries.filter { it != Category.DOWNLOADS }.associateWith { category ->
            val (uri, selection, args) = categoryQuery(category)
            var sum = 0L
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.SIZE),
                    selection,
                    args,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) sum += cursor.getLong(0)
                }
            }
            sum
        }
        StorageSummary(stat.totalBytes, stat.availableBytes, sizes)
    }

    /** Resolve a raw path for deep links. */
    fun rawNode(path: String): FileNode = FileNode.raw(File(path))

    /** Read UTF-8 text up to [max] bytes; null if larger or unreadable. */
    suspend fun readText(node: FileNode, max: Int = 2_000_000): String? =
        withContext(Dispatchers.IO) {
            try {
                backend(node).openInput(node)?.use { input ->
                    val bytes = input.readNBytes(max + 1)
                    if (bytes.size > max) null else String(bytes, Charsets.UTF_8).removePrefix(BOM)
                }
            } catch (error: Exception) {
                _errors.tryEmit(describeError(error))
                null
            }
        }

    suspend fun writeText(node: FileNode, text: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val out = backend(node).openOutput(node) ?: return@withContext false
            out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            // Raw writes bypass MediaStore, so refresh Documents and Recent.
            if (node.kind == NodeKind.RAW) {
                MediaScannerConnection.scanFile(context, arrayOf(node.id), null, null)
            }
            true
        } catch (error: Exception) {
            _errors.tryEmit(describeError(error))
            false
        }
    }

    suspend fun createTextFile(dir: FileNode, name: String, text: String): FileNode? =
        withContext(Dispatchers.IO) {
            try {
                val backend = backend(dir)
                val existing = backend.listAll(dir).map { it.name.lowercase() }.toSet()
                val unique = FileNames.unique(name, false) { it.lowercase() in existing }
                val (node, out) = backend.createFile(dir, unique, Mime.guess(unique))
                    ?: return@withContext null
                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                node
            } catch (error: Exception) {
                _errors.tryEmit(describeError(error))
                null
            }
        }

    /** Markdown/plain-text notes under [root], paired with their relative folder, newest first. */
    suspend fun listNotes(
        root: FileNode,
        depth: Int = 4,
        limit: Int = 1000,
    ): List<Pair<FileNode, String>> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Pair<FileNode, String>>()

        fun walk(dir: FileNode, relative: String, currentDepth: Int) {
            if (out.size >= limit) return
            val children = runCatching { backend(dir).list(dir) }.getOrDefault(emptyList())
            for (child in children) {
                if (child.isDir) {
                    if (currentDepth < depth && !child.name.startsWith(".")) {
                        val path = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                        walk(child, path, currentDepth + 1)
                    }
                } else if (child.extension in NOTE_EXTENSIONS) {
                    out += child to relative
                }
            }
        }

        walk(root, "", 0)
        out.sortedByDescending { it.first.modified }
    }

    /** Extract into [dest], or a new subfolder named after the archive. */
    suspend fun extract(
        archive: FileNode,
        dest: FileNode,
        intoFolder: Boolean,
        onProgress: (String) -> Unit = {},
    ): Pair<FileNode, ExtractResult> = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.detect(archive.name)
            ?: throw IOException(context.getString(R.string.archive_unsupported))
        val destinationBackend = backend(dest)
        val target = if (intoFolder && format.isArchive) {
            val existing = destinationBackend.list(dest).map { it.name.lowercase() }.toSet()
            val name = FileNames.unique(ArchiveFormat.baseName(archive.name), true) {
                it.lowercase() in existing
            }
            destinationBackend.createDir(dest, name)
                ?: throw IOException(context.getString(R.string.archive_create_folder_failed))
        } else {
            dest
        }
        var local: File? = null
        try {
            if (format == ArchiveFormat.SEVEN_Z) {
                local = if (archive.kind == NodeKind.RAW) {
                    File(archive.id)
                } else {
                    onProgress(context.getString(R.string.archive_preparing, archive.name))
                    File(context.cacheDir, "extract-${System.nanoTime()}.7z").also { file ->
                        val input = backend(archive).openInput(archive)
                            ?: throw IOException(context.getString(R.string.archive_read_failed))
                        input.use { source ->
                            file.outputStream().use { source.copyTo(it, BLOCK_SIZE) }
                        }
                    }
                }
            }
            val sink = BackendSink(destinationBackend, target)
            var last = 0L
            val result = Archives.extract(
                format = format,
                archiveName = archive.name,
                archiveSize = archive.size,
                open = {
                    backend(archive).openInput(archive)
                        ?: throw IOException(context.getString(R.string.archive_read_failed))
                },
                file = local,
                sink = sink,
            ) { path ->
                val now = System.currentTimeMillis()
                if (now - last > PROGRESS_INTERVAL_MS) {
                    last = now
                    val entryName = path.substringAfterLast('/')
                    onProgress(context.getString(R.string.archive_extracting, entryName))
                }
            }
            target to result
        } finally {
            if (local != null && archive.kind != NodeKind.RAW) local.delete()
        }
    }

    /** Zip [nodes], including folders recursively, into [dir]/[name]. */
    suspend fun compress(
        nodes: List<FileNode>,
        dir: FileNode,
        name: String,
        onProgress: (String) -> Unit = {},
    ): FileNode? = withContext(Dispatchers.IO) {
        val items = mutableListOf<Archives.ZipItem>()

        fun add(node: FileNode, prefix: String) {
            val path = if (prefix.isEmpty()) node.name else "$prefix/${node.name}"
            if (node.isDir) {
                items += Archives.ZipItem(path, true) { null }
                backend(node).list(node).forEach { add(it, path) }
            } else {
                items += Archives.ZipItem(path, false) { backend(node).openInput(node) }
            }
        }

        nodes.forEach { add(it, "") }
        val destinationBackend = backend(dir)
        val existing = destinationBackend.list(dir).map { it.name.lowercase() }.toSet()
        val requested = if (name.lowercase().endsWith(".zip")) name else "$name.zip"
        val fileName = FileNames.unique(requested, false) { it.lowercase() in existing }
        val (node, out) = destinationBackend.createFile(dir, fileName, "application/zip")
            ?: return@withContext null
        try {
            var last = 0L
            Archives.createZip(out, items) { path ->
                val now = System.currentTimeMillis()
                if (now - last > PROGRESS_INTERVAL_MS) {
                    last = now
                    val entryName = path.substringAfterLast('/')
                    onProgress(context.getString(R.string.archive_adding, entryName))
                }
            }
            node
        } catch (error: Exception) {
            runCatching { destinationBackend.delete(node) }
            throw error
        }
    }

    /** Write entries through any backend, creating folders and never overwriting existing files. */
    private class BackendSink(
        private val backend: FileBackend,
        root: FileNode,
    ) : ArchiveSink {
        private val dirs = HashMap<String, FileNode>().apply { put("", root) }
        private val names = HashMap<String, MutableSet<String>>()

        private fun namesIn(path: String): MutableSet<String> = names.getOrPut(path) {
            backend.list(dirs.getValue(path)).map { it.name.lowercase() }.toMutableSet()
        }

        private fun ensure(path: String): FileNode {
            dirs[path]?.let { return it }
            val parentPath = ArchivePaths.parent(path)
            val parent = ensure(parentPath)
            val name = ArchivePaths.name(path)
            val existing = if (name.lowercase() in namesIn(parentPath)) {
                backend.list(parent).firstOrNull { it.isDir && it.name.equals(name, true) }
            } else {
                null
            }
            val node = existing ?: (
                backend.createDir(parent, name) ?: throw IOException("Couldn't create folder $path")
                ).also {
                    namesIn(parentPath).add(name.lowercase())
                    names[path] = mutableSetOf()
                }
            dirs[path] = node
            return node
        }

        override fun dir(path: String) {
            ensure(path)
        }

        override fun file(path: String, input: InputStream) {
            val parentPath = ArchivePaths.parent(path)
            val parent = ensure(parentPath)
            val taken = namesIn(parentPath)
            val name = FileNames.unique(ArchivePaths.name(path), false) { it.lowercase() in taken }
            val (_, out) = backend.createFile(parent, name, Mime.guess(name))
                ?: throw IOException("Couldn't write $path")
            out.use { input.copyTo(it, BLOCK_SIZE) }
            taken.add(name.lowercase())
        }
    }

    private companion object {
        const val BLOCK_SIZE = 256 * 1024
        const val MAX_ERROR_LENGTH = 140
        const val MAX_SEARCH_VISITS = 20_000
        const val PROGRESS_INTERVAL_MS = 150L
        val BOM = 0xFEFF.toChar().toString()
        val NOTE_EXTENSIONS = setOf("md", "txt")
    }
}
