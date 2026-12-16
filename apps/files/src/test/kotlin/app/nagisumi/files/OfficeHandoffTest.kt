// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files

import app.nagisumi.core.files.FileNode
import app.nagisumi.core.files.NodeKind
import app.nagisumi.files.feature.files.viewMime
import org.junit.Assert.assertEquals
import org.junit.Test

class OfficeHandoffTest {
    @Test
    fun genericContainersUseOfficeTypeOnlyForKnownExtensions() {
        val node = FileNode(NodeKind.SAF, "42", "Deck.PPTX", false)
        val prefix = "application/vnd.openxmlformats-officedocument."
        for (mime in listOf("", "*/*", "application/octet-stream", "application/zip")) {
            val doc = node.copy(mime = mime)
            assertEquals(prefix + "presentationml.presentation", doc.viewMime())
            assertEquals(prefix + "wordprocessingml.document", doc.copy(name = "a.docx").viewMime())
            assertEquals(prefix + "spreadsheetml.sheet", doc.copy(name = "a.xlsx").viewMime())
            assertEquals("application/pdf", doc.copy(name = "a.pdf").viewMime())
            assertEquals(mime.ifBlank { "*/*" }, doc.copy(name = "a.zip").viewMime())
        }
        assertEquals("application/pdf", node.copy(mime = "application/pdf").viewMime())
    }
}
