// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDatabaseSchemaTest {
    @Test fun freshVersionOneSchemaContainsEveryMediaTable() {
        val schema = File(
            "schemas/app.nagisumi.core.media.data.db.MediaDatabase/1.json",
        )
        assertTrue("Room must export the version 1 schema", schema.isFile)
        val json = schema.readText()
        assertTrue(json.contains("\"version\": 1"))
        listOf(
            "sources",
            "media",
            "tags",
            "media_tags",
            "playlists",
            "playlist_entries",
            "sync_tombstones",
            "trash",
        ).forEach { table ->
            assertTrue("Missing $table", json.contains("\"tableName\": \"$table\""))
        }
    }
}
