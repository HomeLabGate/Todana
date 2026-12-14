// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import app.nagisumi.core.servers.remote.fs.RemoteEntry
import app.nagisumi.core.servers.remote.fs.RemotePaths
import java.io.File

/** RAW = java.io.File, SAF = document tree, MEDIA = MediaStore, REMOTE = SFTP/SMB. */
enum class NodeKind { RAW, SAF, MEDIA, REMOTE }

/**
 * One file or folder. RAW ids are paths; SAF ids are document ids inside [treeUri]; MEDIA ids are
 * content URIs; REMOTE ids are server paths and [treeUri] holds the account id.
 */
data class FileNode(
    val kind: NodeKind,
    val id: String,
    val name: String,
    val isDir: Boolean,
    val size: Long = 0,
    val modified: Long = 0,
    val mime: String = "",
    val treeUri: String? = null,
    val path: String = "",
    val canWrite: Boolean = true,
) {
    val uri: Uri
        get() = when (kind) {
            NodeKind.RAW -> Uri.fromFile(File(id))
            NodeKind.SAF -> DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), id)
            NodeKind.MEDIA -> Uri.parse(id)
            NodeKind.REMOTE -> Uri.parse(RemotePaths.uri(treeUri.orEmpty(), id))
        }

    val key: String get() = "${kind.name}:${treeUri ?: ""}:$id"

    val extension: String get() = name.substringAfterLast('.', "").lowercase()

    /** A content URI other apps can read (FileProvider for raw files). */
    fun shareableUri(context: Context): Uri = when (kind) {
        NodeKind.RAW -> FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            File(id),
        )
        else -> uri
    }

    val isRemote: Boolean get() = kind == NodeKind.REMOTE

    companion object {
        fun remote(accountId: String, entry: RemoteEntry): FileNode = FileNode(
            kind = NodeKind.REMOTE,
            id = entry.path,
            name = entry.name,
            isDir = entry.isDir,
            size = entry.size,
            modified = entry.modified,
            mime = if (entry.isDir) {
                DocumentsContract.Document.MIME_TYPE_DIR
            } else {
                Mime.guess(entry.name)
            },
            treeUri = accountId,
            path = entry.path,
        )

        fun raw(file: File): FileNode = FileNode(
            kind = NodeKind.RAW,
            id = file.absolutePath,
            name = file.name.ifEmpty { file.absolutePath },
            isDir = file.isDirectory,
            size = if (file.isFile) file.length() else 0,
            modified = file.lastModified(),
            mime = if (file.isDirectory) {
                DocumentsContract.Document.MIME_TYPE_DIR
            } else {
                Mime.guess(file.name)
            },
            path = file.absolutePath,
            canWrite = file.canWrite(),
        )
    }
}

object Mime {
    private val map = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "3gp" to "video/3gpp",
        "avi" to "video/x-msvideo",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "bmp" to "image/bmp",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "wav" to "audio/wav",
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "json" to "application/json",
        "zip" to "application/zip",
        "apk" to "application/vnd.android.package-archive",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text",
        "epub" to "application/epub+zip",
        "html" to "text/html",
    )

    fun guess(name: String): String =
        map[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    fun category(mime: String): String = when {
        mime == DocumentsContract.Document.MIME_TYPE_DIR -> "folder"
        mime.startsWith("video/") -> "video"
        mime.startsWith("image/") -> "image"
        mime.startsWith("audio/") -> "audio"
        mime == "application/vnd.android.package-archive" -> "apk"
        mime.startsWith("text/") || mime == "application/pdf" ||
            mime.contains("document") || mime.contains("msword") ||
            mime.contains("sheet") || mime.contains("excel") ||
            mime.contains("presentation") || mime.contains("powerpoint") ||
            mime == "application/epub+zip" -> "document"
        mime.contains("zip") || mime.contains("compressed") || mime.contains("tar") -> "archive"
        else -> "other"
    }
}
