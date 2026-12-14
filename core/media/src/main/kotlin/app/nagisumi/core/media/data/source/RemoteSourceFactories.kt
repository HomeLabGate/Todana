// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.source

import app.nagisumi.core.servers.accounts.AccountStore
import app.nagisumi.core.servers.remote.fs.RemoteStorage
import app.nagisumi.core.servers.remote.music.JellyfinClient
import app.nagisumi.core.servers.remote.music.SubsonicClient
import okhttp3.OkHttpClient

/**
 * Connects account-backed music and remote-filesystem sources without a servers/media dependency
 * cycle.
 */
fun MediaSourceRegistry.installRemoteFactories(
    accounts: AccountStore,
    http: OkHttpClient,
    storage: RemoteStorage,
) {
    factories[SourceType.SUBSONIC] = factory@{ entity ->
        val account = accounts.get(entity.accountId) ?: return@factory null
        val secret = accounts.secret(account.id) ?: return@factory null
        SubsonicMediaSource(entity.id, account, SubsonicClient(http, account, secret), http)
    }
    factories[SourceType.JELLYFIN] = factory@{ entity ->
        val account = accounts.get(entity.accountId) ?: return@factory null
        JellyfinMediaSource(entity.id, account, JellyfinClient(http, account), http)
    }
    for (type in listOf(SourceType.SFTP, SourceType.SMB)) {
        factories[type] = factory@{ entity ->
            val accountId = entity.accountId ?: return@factory null
            RemoteFsMediaSource(entity.id, type, accountId, entity.uri, storage, includeAudio)
        }
    }
}
