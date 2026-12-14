// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Fresh Nagisumi media schema; Scrollback migrations intentionally do not apply. */
@Database(
    entities = [
        SourceEntity::class,
        MediaEntity::class,
        TagEntity::class,
        MediaTagRef::class,
        PlaylistEntity::class,
        PlaylistEntry::class,
        SyncTombstone::class,
        TrashEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class MediaDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun media(): MediaDao
    abstract fun tags(): TagDao
    abstract fun playlists(): PlaylistDao
    abstract fun trash(): TrashDao

    companion object {
        fun build(context: Context): MediaDatabase = Room.databaseBuilder(
            context,
            MediaDatabase::class.java,
            "nagisumi-media.db",
        ).build()
    }
}
