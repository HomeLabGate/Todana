// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchivesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class MapSink : ArchiveSink {
        val files = linkedMapOf<String, String>()
        val dirs = mutableListOf<String>()

        override fun dir(path: String) {
            dirs += path
        }

        override fun file(path: String, input: InputStream) {
            files[path] = input.readBytes().decodeToString()
        }
    }

    @Test
    fun detectsFormatsLongestSuffixFirst() {
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect("a.tar.gz"))
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect("A.TGZ"))
        assertEquals(ArchiveFormat.GZ, ArchiveFormat.detect("log.gz"))
        assertEquals(ArchiveFormat.SEVEN_Z, ArchiveFormat.detect("x.7z"))
        assertNull(ArchiveFormat.detect("movie.mp4"))
        assertNull(ArchiveFormat.detect(".zip"))
        assertEquals("photos", ArchiveFormat.baseName("photos.tar.gz"))
        assertEquals("notes.txt", ArchiveFormat.baseName("notes.txt.gz"))
    }

    @Test
    fun zipSlipIsBlocked() {
        assertNull(ArchivePaths.safe("../evil.sh"))
        assertNull(ArchivePaths.safe("a/../../evil"))
        assertEquals("etc/passwd", ArchivePaths.safe("/etc/passwd"))
        assertEquals("b/c.txt", ArchivePaths.safe("a/../b/./c.txt"))
        assertEquals("x/y", ArchivePaths.safe("C:\\x\\y"))
        assertNull(ArchivePaths.safe("./"))
    }

    @Test
    fun zipRoundTripWithTraversalEntrySkipped() {
        val bytes = ByteArrayOutputStream()
        Archives.createZip(
            bytes,
            listOf(
                Archives.ZipItem("dir", true) { null },
                Archives.ZipItem("dir/a.txt", false) { "hello".byteInputStream() },
                Archives.ZipItem("b.md", false) { "# hi".byteInputStream() },
            ),
        )
        val hostile = ByteArrayOutputStream()
        ZipOutputStream(hostile).use { zip ->
            zip.putNextEntry(ZipEntry("../../x"))
            zip.write(1)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("ok"))
            zip.write("y".toByteArray())
            zip.closeEntry()
        }
        val sink = MapSink()
        val result = Archives.extract(
            ArchiveFormat.ZIP,
            "t.zip",
            bytes.size().toLong(),
            { ByteArrayInputStream(bytes.toByteArray()) },
            null,
            sink,
        )
        assertEquals(mapOf("dir/a.txt" to "hello", "b.md" to "# hi"), sink.files)
        assertEquals(2, result.files)
        val hostileSink = MapSink()
        val hostileResult = Archives.extract(
            ArchiveFormat.ZIP,
            "h.zip",
            0,
            { ByteArrayInputStream(hostile.toByteArray()) },
            null,
            hostileSink,
        )
        assertEquals(mapOf("ok" to "y"), hostileSink.files)
        assertEquals(1, hostileResult.skipped)
    }

    @Test
    fun tarGzAndSevenZExtract() {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(GzipCompressorOutputStream(bytes)).use { tar ->
            val data = "tar body".toByteArray()
            val file = TarArchiveEntry("folder/file.txt").apply { size = data.size.toLong() }
            tar.putArchiveEntry(file)
            tar.write(data)
            tar.closeArchiveEntry()
            val link = TarArchiveEntry("link", TarArchiveEntry.LF_SYMLINK).apply {
                linkName = "/etc/passwd"
            }
            tar.putArchiveEntry(link)
            tar.closeArchiveEntry()
        }
        val sink = MapSink()
        val result = Archives.extract(
            ArchiveFormat.TAR_GZ,
            "a.tgz",
            bytes.size().toLong(),
            { ByteArrayInputStream(bytes.toByteArray()) },
            null,
            sink,
        )
        assertEquals(mapOf("folder/file.txt" to "tar body"), sink.files)
        assertEquals(1, result.skipped)

        val file = tmp.newFile("test.7z")
        SevenZOutputFile(file).use { sevenZip ->
            val entry = SevenZArchiveEntry().apply { name = "seven/one.txt" }
            sevenZip.putArchiveEntry(entry)
            sevenZip.write("7z!".toByteArray())
            sevenZip.closeArchiveEntry()
        }
        val sevenSink = MapSink()
        Archives.extract(
            ArchiveFormat.SEVEN_Z,
            file.name,
            file.length(),
            { file.inputStream() },
            file,
            sevenSink,
        )
        assertEquals(mapOf("seven/one.txt" to "7z!"), sevenSink.files)
    }

    @Test(expected = ArchiveLimitException::class)
    fun bombLimitTrips() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("zeros"))
            zip.write(ByteArray(4_000_000))
            zip.closeEntry()
        }
        Archives.extract(
            ArchiveFormat.ZIP,
            "b.zip",
            bytes.size().toLong(),
            { ByteArrayInputStream(bytes.toByteArray()) },
            null,
            MapSink(),
            ExtractLimits(maxRatio = 10, ratioFloor = 1_000_000),
        )
    }

    @Test
    fun gzipAndExpandedSizeLimit() {
        val compressed = ByteArrayOutputStream()
        GzipCompressorOutputStream(compressed).use { it.write("body".toByteArray()) }
        val sink = MapSink()
        val result = Archives.extract(
            ArchiveFormat.GZ,
            "note.txt.gz",
            compressed.size().toLong(),
            { ByteArrayInputStream(compressed.toByteArray()) },
            null,
            sink,
        )
        assertEquals(mapOf("note.txt" to "body"), sink.files)
        assertEquals(4L, result.bytes)

        val failure = runCatching {
            Archives.extract(
                ArchiveFormat.GZ,
                "note.txt.gz",
                compressed.size().toLong(),
                { ByteArrayInputStream(compressed.toByteArray()) },
                null,
                MapSink(),
                ExtractLimits(maxBytes = 3),
            )
        }
        val error = failure.exceptionOrNull() as? ArchiveLimitException
        assertEquals(ArchiveLimit.SIZE, error?.limit)
    }
}
