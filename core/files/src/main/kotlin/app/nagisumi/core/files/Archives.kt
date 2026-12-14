// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

enum class ArchiveFormat(
    val label: String,
    val suffixes: List<String>,
    val isArchive: Boolean = true,
) {
    ZIP("ZIP", listOf(".zip", ".cbz")),
    TAR_GZ("TAR.GZ", listOf(".tar.gz", ".tgz")),
    TAR_BZ2("TAR.BZ2", listOf(".tar.bz2", ".tbz2", ".tbz")),
    TAR_XZ("TAR.XZ", listOf(".tar.xz", ".txz")),
    TAR("TAR", listOf(".tar")),
    SEVEN_Z("7z", listOf(".7z")),
    GZ("GZIP", listOf(".gz"), isArchive = false),
    BZ2("BZIP2", listOf(".bz2"), isArchive = false),
    XZ("XZ", listOf(".xz"), isArchive = false),
    ;

    companion object {
        /** Longest suffix wins, so "a.tar.gz" is TAR_GZ rather than GZ. */
        fun detect(name: String): ArchiveFormat? {
            val lower = name.lowercase()
            return entries.flatMap { format -> format.suffixes.map { it to format } }
                .filter { lower.endsWith(it.first) && lower.length > it.first.length }
                .maxByOrNull { it.first.length }?.second
        }

        /** "photos.tar.gz" -> "photos". */
        fun baseName(name: String): String {
            val format = detect(name) ?: return name.substringBeforeLast('.', name)
            val suffix = format.suffixes
                .filter { name.lowercase().endsWith(it) }
                .maxBy { it.length }
            return name.dropLast(suffix.length).ifBlank { name }
        }
    }
}

/** Extracted paths are already sanitised, slash-separated and relative. */
interface ArchiveSink {
    fun dir(path: String)
    fun file(path: String, input: InputStream)
}

data class ExtractResult(val files: Int, val dirs: Int, val skipped: Int, val bytes: Long)

enum class ArchiveLimit { ENTRIES, SIZE, RATIO }

/** The machine-readable reason lets callers supply a localized error message. */
class ArchiveLimitException(val limit: ArchiveLimit) : IOException(limit.name)

data class ExtractLimits(
    val maxBytes: Long = 32L shl 30,
    val maxEntries: Int = 200_000,
    /** Uncompressed/compressed ratio allowed after [ratioFloor] bytes are written. */
    val maxRatio: Long = 250,
    val ratioFloor: Long = 512L shl 20,
)

object ArchivePaths {
    /** Normalize an entry name; null if empty or escaping the destination (zip-slip). */
    fun safe(entryName: String): String? {
        val parts = ArrayDeque<String>()
        val cleaned = entryName.replace('\\', '/').replace(Regex("^[A-Za-z]:"), "")
        for (part in cleaned.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeLast()
                else -> parts.addLast(part.replace(Regex("[\\u0000-\\u001f]"), "_"))
            }
        }
        return parts.joinToString("/").ifEmpty { null }
    }

    fun parent(path: String): String = path.substringBeforeLast('/', "")

    fun name(path: String): String = path.substringAfterLast('/')
}

object Archives {
    /**
     * Extract [format]. Seven-zip needs random access through [file]. Symlinks and special files
     * are skipped; [ArchiveLimitException] stops extraction when a limit is exceeded.
     */
    fun extract(
        format: ArchiveFormat,
        archiveName: String,
        archiveSize: Long,
        open: () -> InputStream,
        file: File?,
        sink: ArchiveSink,
        limits: ExtractLimits = ExtractLimits(),
        onEntry: (String) -> Unit = {},
    ): ExtractResult {
        val counter = Counter(limits, archiveSize)
        when (format) {
            ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                val out = ArchivePaths.safe(ArchiveFormat.baseName(archiveName)) ?: "extracted"
                open().use { raw ->
                    val inner = decompress(format, BufferedInputStream(raw))
                    onEntry(out)
                    sink.file(out, counter.wrap(inner))
                }
                counter.files++
            }
            ArchiveFormat.SEVEN_Z -> {
                val local = file ?: throw IOException("7z needs a local copy")
                SevenZFile.builder().setFile(local).get().use { archive ->
                    while (true) {
                        val entry = archive.nextEntry ?: break
                        counter.entry()
                        val path = ArchivePaths.safe(entry.name)
                        if (path == null || entry.isAntiItem) {
                            counter.skipped++
                            continue
                        }
                        onEntry(path)
                        if (entry.isDirectory) {
                            sink.dir(path)
                            counter.dirs++
                            continue
                        }
                        val stream = object : InputStream() {
                            override fun read(): Int = archive.read()

                            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                                archive.read(buffer, offset, length)
                        }
                        sink.file(path, counter.wrap(stream))
                        counter.files++
                    }
                }
            }
            else -> open().use { raw ->
                val buffered = BufferedInputStream(raw)
                val archive: ArchiveInputStream<out ArchiveEntry> = when (format) {
                    ArchiveFormat.ZIP -> ZipArchiveInputStream(buffered, "UTF-8", true, true)
                    ArchiveFormat.TAR -> TarArchiveInputStream(buffered)
                    else -> TarArchiveInputStream(
                        BufferedInputStream(decompress(format, buffered)),
                    )
                }
                archive.use { input ->
                    while (true) {
                        val entry = input.nextEntry ?: break
                        counter.entry()
                        val path = ArchivePaths.safe(entry.name)
                        if (path == null || entry.isSpecial() || !input.canReadEntryData(entry)) {
                            counter.skipped++
                            continue
                        }
                        onEntry(path)
                        if (entry.isDirectory) {
                            sink.dir(path)
                            counter.dirs++
                            continue
                        }
                        sink.file(path, counter.wrap(NonClosing(input)))
                        counter.files++
                    }
                }
            }
        }
        return ExtractResult(counter.files, counter.dirs, counter.skipped, counter.bytes)
    }

    private fun ArchiveEntry.isSpecial(): Boolean = when (this) {
        is TarArchiveEntry -> isSymbolicLink || isLink || isCharacterDevice ||
            isBlockDevice || isFIFO
        is ZipArchiveEntry -> isUnixSymlink
        else -> false
    }

    private fun decompress(format: ArchiveFormat, input: InputStream): InputStream = when (format) {
        ArchiveFormat.GZ, ArchiveFormat.TAR_GZ -> GzipCompressorInputStream(input, true)
        ArchiveFormat.BZ2, ArchiveFormat.TAR_BZ2 -> BZip2CompressorInputStream(input, true)
        ArchiveFormat.XZ, ArchiveFormat.TAR_XZ -> XZCompressorInputStream(input, true)
        else -> input
    }

    data class ZipItem(val path: String, val isDir: Boolean, val open: () -> InputStream?)

    /** Write a UTF-8 zip with safe paths and Zip64 support; return the number of files written. */
    fun createZip(
        out: OutputStream,
        items: List<ZipItem>,
        onEntry: (String) -> Unit = {},
    ): Int {
        var files = 0
        ZipOutputStream(out.buffered()).use { zip ->
            for (item in items) {
                val path = ArchivePaths.safe(item.path) ?: continue
                onEntry(path)
                if (item.isDir) {
                    zip.putNextEntry(ZipEntry("$path/"))
                    zip.closeEntry()
                    continue
                }
                val input = item.open() ?: continue
                zip.putNextEntry(ZipEntry(path))
                input.use { it.copyTo(zip, BLOCK_SIZE) }
                zip.closeEntry()
                files++
            }
        }
        return files
    }

    private class NonClosing(input: InputStream) : FilterInputStream(input) {
        override fun close() = Unit
    }

    private class Counter(val limits: ExtractLimits, val archiveSize: Long) {
        var files = 0
        var dirs = 0
        var skipped = 0
        var bytes = 0L
        var entries = 0

        fun entry() {
            if (++entries > limits.maxEntries) throw ArchiveLimitException(ArchiveLimit.ENTRIES)
        }

        fun add(count: Long) {
            bytes += count
            if (bytes > limits.maxBytes) throw ArchiveLimitException(ArchiveLimit.SIZE)
            if (archiveSize > 0 && bytes > limits.ratioFloor &&
                bytes / archiveSize > limits.maxRatio
            ) {
                throw ArchiveLimitException(ArchiveLimit.RATIO)
            }
        }

        fun wrap(input: InputStream): InputStream = object : FilterInputStream(input) {
            override fun read(): Int = super.read().also { if (it >= 0) add(1) }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                super.read(buffer, offset, length).also { if (it > 0) add(it.toLong()) }
        }
    }

    private const val BLOCK_SIZE = 256 * 1024
}
