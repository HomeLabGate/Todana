// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import android.content.Context
import android.net.Uri
import app.nagisumi.core.media.data.db.SourceEntity
import app.nagisumi.core.servers.accounts.AccountStore
import app.nagisumi.core.servers.remote.webdav.WebDavClient
import java.io.File

/** Builds the right [MediaSource] for a stored source row. */
class MediaSourceRegistry(
    private val context: Context,
    private val accounts: AccountStore,
    private val dav: WebDavClient,
    remoteFactories: Map<SourceType, (SourceEntity) -> MediaSource?> = emptyMap(),
) {
    /** Whether scans should index audio. */
    @Volatile
    var includeAudio: Boolean = true

    /** Factories for server-backed source types. */
    val factories: MutableMap<SourceType, (SourceEntity) -> MediaSource?> =
        remoteFactories.toMutableMap()

    fun forSource(entity: SourceEntity): MediaSource? {
        val type = SourceType.from(entity.type)
        return when (type) {
            SourceType.SAF_TREE -> SafMediaSource(
                sourceId = entity.id,
                treeUri = Uri.parse(entity.uri),
                resolver = context.contentResolver,
            )
            SourceType.FILE -> RawMediaSource(entity.id, File(entity.uri), context)
            SourceType.WEBDAV -> accounts.get(entity.accountId)?.let {
                WebDavMediaSource(entity.id, it, entity.uri, dav, includeAudio)
            }
            else -> factories[type]?.invoke(entity)
        }
    }
}
