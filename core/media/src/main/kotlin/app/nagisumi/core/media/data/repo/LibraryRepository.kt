// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.repo

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.room.withTransaction
import app.nagisumi.core.media.R
import app.nagisumi.core.media.core.AudioArtUri
import app.nagisumi.core.media.core.music.MergedBrowse
import app.nagisumi.core.media.core.music.MusicGroups
import app.nagisumi.core.media.core.text.Tags
import app.nagisumi.core.media.data.db.AlbumRow
import app.nagisumi.core.media.data.db.ArtistRow
import app.nagisumi.core.media.data.db.MediaDatabase
import app.nagisumi.core.media.data.db.MediaEntity
import app.nagisumi.core.media.data.db.MediaTagRef
import app.nagisumi.core.media.data.db.PlaylistEntity
import app.nagisumi.core.media.data.db.PlaylistEntry
import app.nagisumi.core.media.data.db.SourceEntity
import app.nagisumi.core.media.data.db.SyncTombstone
import app.nagisumi.core.media.data.db.TagEntity
import app.nagisumi.core.media.data.prefs.SettingsStore
import app.nagisumi.core.media.data.source.MediaSource
import app.nagisumi.core.media.data.source.MediaSourceRegistry
import app.nagisumi.core.media.data.source.PlaybackRequest
import app.nagisumi.core.media.data.source.SourceType
import app.nagisumi.core.servers.accounts.AccountType
import app.nagisumi.core.servers.accounts.ServerAccount
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ScanState(
    val running: Boolean = false,
    val currentSource: String? = null,
    val found: Int = 0,
)

/** Implemented by the files app/module, which owns local file nodes and trash storage. */
fun interface LocalMediaTrash {
    /** Returns true when the local item was moved to trash and its library row was handled. */
    suspend fun put(item: MediaEntity, sourceType: SourceType): Boolean
}

/** Single entry point for sources, scanning, feeds, likes, tags, playlists and history. */
class LibraryRepository(
    private val context: Context,
    private val db: MediaDatabase,
    private val sources: MediaSourceRegistry,
    private val scope: CoroutineScope,
    private val settings: SettingsStore? = null,
    private val trash: LocalMediaTrash? = null,
) {
    private val sourceDao = db.sources()
    private val mediaDao = db.media()
    private val tagDao = db.tags()
    private val playlistDao = db.playlists()
    private val scanMutex = Mutex()
    private val sourceCache = HashMap<Long, MediaSource>()

    private val _scanState = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    // ---- Sources -------------------------------------------------------------------------

    fun observeSources() = sourceDao.observeSummaries()

    /** Persists access to a folder picked with ACTION_OPEN_DOCUMENT_TREE and indexes it. */
    suspend fun addLocalFolder(treeUri: Uri, displayName: String): Long =
        withContext(Dispatchers.IO) {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            val existing = sourceDao.byUri(treeUri.toString())
            val id = existing?.id ?: sourceDao.insert(
                SourceEntity(
                    type = SourceType.SAF_TREE.id,
                    uri = treeUri.toString(),
                    displayName = displayName,
                    addedAt = System.currentTimeMillis(),
                ),
            )
            scan(listOf(id))
            id
        }

    /** Adds an SAF subfolder of a granted tree, or a raw filesystem path. */
    suspend fun addFolderSource(type: SourceType, uri: String, displayName: String): Long =
        withContext(Dispatchers.IO) {
            val id = sourceDao.byUri(uri)?.id ?: sourceDao.insert(
                SourceEntity(
                    type = type.id,
                    uri = uri,
                    displayName = displayName,
                    addedAt = System.currentTimeMillis(),
                ),
            )
            scan(listOf(id))
            id
        }

    /** Adds and indexes a folder/library on a server account. */
    suspend fun addRemoteSource(
        type: SourceType,
        uri: String,
        displayName: String,
        accountId: String,
    ): Long = withContext(Dispatchers.IO) {
        val id = sourceDao.byUri(uri)?.id ?: sourceDao.insert(
            SourceEntity(
                type = type.id,
                uri = uri,
                displayName = displayName,
                addedAt = System.currentTimeMillis(),
                accountId = accountId,
            ),
        )
        scan(listOf(id))
        id
    }

    /** Adds the default library for a signed-in Subsonic or Jellyfin account. */
    suspend fun addMusicServerSource(account: ServerAccount): Long {
        val type = when (account.type) {
            AccountType.SUBSONIC -> SourceType.SUBSONIC
            AccountType.JELLYFIN -> SourceType.JELLYFIN
            else -> error("Not a music server account")
        }
        return addRemoteSource(
            type = type,
            uri = "${type.id}:${account.id}/library",
            displayName = context.getString(R.string.music_source_name, account.displayName),
            accountId = account.id,
        )
    }

    /** Removes every source that belongs to a server account when it is signed out. */
    suspend fun removeAccountSources(accountId: String) = withContext(Dispatchers.IO) {
        sourceDao.all().filter { it.accountId == accountId }.forEach { removeSource(it.id) }
    }

    /** Drops cached sources, for example after account credentials changed. */
    fun invalidateSources() = sourceCache.clear()

    suspend fun rescan(sourceId: Long) = scan(listOf(sourceId))

    suspend fun removeSource(sourceId: Long) = withContext(Dispatchers.IO) {
        val source = sourceDao.byId(sourceId) ?: return@withContext
        val treePrefix = source.uri.substringBefore("/document/")
        val othersShareTree = sourceDao.all().any {
            it.id != source.id && it.uri.startsWith(treePrefix)
        }
        if (source.type == SourceType.SAF_TREE.id &&
            DocumentsContract.isTreeUri(Uri.parse(source.uri)) &&
            !source.uri.contains("/document/") && !othersShareTree
        ) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(source.uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        sourceDao.delete(sourceId)
        sourceCache.remove(sourceId)
        tagDao.deleteOrphans()
    }

    private suspend fun sourceFor(sourceId: Long): MediaSource? {
        sourceCache[sourceId]?.let { return it }
        val entity = sourceDao.byId(sourceId) ?: return null
        return sources.forSource(entity)?.also { sourceCache[sourceId] = it }
    }

    // ---- Scanning ------------------------------------------------------------------------

    suspend fun rescanAll() {
        scan(sourceDao.all().map { it.id })
    }

    private suspend fun scan(sourceIds: List<Long>) = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            var found = 0
            for (id in sourceIds) {
                val entity = sourceDao.byId(id) ?: continue
                _scanState.value = ScanState(true, entity.displayName, found)
                val source = sourceFor(id) ?: continue
                try {
                    found = scanOne(id, entity.displayName, source, found, entity.lastScanAt)
                    sourceDao.setScanned(id, System.currentTimeMillis())
                } catch (e: Exception) {
                    // Offline/error: keep the old index; do not mark every item missing.
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w("Nagisumi", "Scan of source $id failed: ${e.javaClass.simpleName}")
                }
            }
            _scanState.value = ScanState(false, null, found)
        }
        enrichMetadata()
    }

    private suspend fun scanOne(
        id: Long,
        displayName: String,
        source: MediaSource,
        foundSoFar: Int,
        lastScanAt: Long,
    ): Int {
        var found = foundSoFar
        val existing = mediaDao.indexRows(id).associateBy { it.uri }
        val seen = HashSet<Long>()
        val batch = ArrayList<MediaEntity>()
        val now = System.currentTimeMillis()
        for (entry in source.scan()) {
            found++
            if (found % 50 == 0) {
                _scanState.value = ScanState(true, displayName, found)
            }
            val row = existing[entry.uri]
            if (row == null) {
                batch += MediaEntity(
                    sourceId = id,
                    uri = entry.uri,
                    name = entry.name,
                    relativePath = entry.relativePath,
                    mime = entry.mime,
                    kind = entry.kind.id,
                    size = entry.size,
                    dateModified = entry.dateModified.takeIf { it > 0 } ?: now,
                    dateAdded = now,
                    thumbUri = entry.thumbUri,
                    remoteId = entry.remoteId,
                    artist = entry.artist,
                    album = entry.album,
                    title = entry.title,
                    trackNo = entry.trackNo,
                    discNo = entry.discNo,
                    durationMs = entry.durationMs,
                    liked = entry.remoteLiked == true,
                    likedAt = if (entry.remoteLiked == true) now else 0,
                )
                if (batch.size >= 200) {
                    mediaDao.insertAll(batch)
                    batch.clear()
                }
            } else {
                seen += row.id
                if (row.size != entry.size || row.dateModified != entry.dateModified) {
                    mediaDao.updateChanged(
                        row.id,
                        entry.name,
                        entry.relativePath,
                        entry.mime,
                        entry.size,
                        entry.dateModified,
                    )
                }
                if (entry.thumbUri != null || entry.remoteId != null ||
                    entry.artist != null || entry.title != null
                ) {
                    mediaDao.setExtras(
                        row.id,
                        entry.thumbUri,
                        entry.artist,
                        entry.album,
                        entry.title,
                        entry.trackNo,
                        entry.discNo,
                        entry.remoteId,
                        entry.durationMs,
                    )
                }
                val remoteLiked = entry.remoteLiked
                if (remoteLiked != null && remoteLiked != row.liked) {
                    // A local change since the last scan wins; otherwise the server's star wins.
                    if (row.metaUpdatedAt > lastScanAt && entry.remoteId != null) {
                        runCatching { source.setRemoteLiked(entry.remoteId, row.liked) }
                    } else {
                        mediaDao.setLiked(row.id, remoteLiked, if (remoteLiked) now else 0)
                    }
                }
            }
        }
        if (batch.isNotEmpty()) mediaDao.insertAll(batch)
        val gone = existing.values.filter { it.id !in seen && !it.missing }.map { it.id }
        val back = existing.values.filter { it.id in seen && it.missing }.map { it.id }
        gone.chunked(500).forEach { mediaDao.setMissing(it, true) }
        back.chunked(500).forEach { mediaDao.setMissing(it, false) }
        return found
    }

    /** Reads title/artist/album/track/duration and embedded-art presence from local audio. */
    private suspend fun enrichAudioTags() = withContext(Dispatchers.IO) {
        while (true) {
            val batch = mediaDao.missingAudioTags(40)
            if (batch.isEmpty()) break
            for (media in batch) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(media.uri))
                    fun key(key: Int) = retriever.extractMetadata(key)?.trim()?.ifEmpty { null }
                    val duration = key(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: -1L
                    val track = key(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                        ?.substringBefore('/')?.toIntOrNull() ?: 0
                    val disc = key(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                        ?.substringBefore('/')?.toIntOrNull() ?: 0
                    val art = if (retriever.embeddedPicture != null) {
                        AudioArtUri.forFile(media.uri)
                    } else {
                        null
                    }
                    mediaDao.setAudioTags(
                        media.id,
                        key(MediaMetadataRetriever.METADATA_KEY_TITLE),
                        key(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            ?: key(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                        key(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                        track,
                        disc,
                        if (duration > 0) duration else -1L,
                        art,
                    )
                } catch (_: Exception) {
                    mediaDao.setAudioTags(media.id, null, null, null, 0, 0, -1L, null)
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }

    /** Fills duration and resolution for videos in small batches after a scan. */
    private suspend fun enrichMetadata() = withContext(Dispatchers.IO) {
        enrichAudioTags()
        while (true) {
            val batch = mediaDao.missingMetadata(40)
            if (batch.isEmpty()) break
            for (media in batch) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(media.uri))
                    val duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION,
                    )?.toLongOrNull() ?: -1L
                    var width = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH,
                    )?.toIntOrNull() ?: 0
                    var height = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
                    )?.toIntOrNull() ?: 0
                    val rotation = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION,
                    )?.toIntOrNull() ?: 0
                    if (rotation == 90 || rotation == 270) {
                        val oldWidth = width
                        width = height
                        height = oldWidth
                    }
                    mediaDao.setMetadata(
                        media.id,
                        if (duration > 0) duration else -1L,
                        width,
                        height,
                    )
                } catch (_: Exception) {
                    // Unreadable files are marked as attempted so they are not retried forever.
                    mediaDao.setMetadata(media.id, -1L, 0, 0)
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }

    // ---- Feeds ---------------------------------------------------------------------------

    fun videos(showHidden: Boolean) = mediaDao.observeVideos(showHidden)

    fun videosByDate(newestFirst: Boolean, showHidden: Boolean) =
        mediaDao.observeVideosByDate(newestFirst, showHidden)

    fun images(newestFirst: Boolean, showHidden: Boolean) =
        mediaDao.observeImages(newestFirst, showHidden)

    fun gallery(newestFirst: Boolean, showHidden: Boolean) =
        mediaDao.observeGallery(newestFirst, showHidden)

    fun liked(showHidden: Boolean) = mediaDao.observeLiked(showHidden)
    fun history(showHidden: Boolean) = mediaDao.observeHistory(showHidden)
    fun hidden() = mediaDao.observeHidden()
    fun item(id: Long) = mediaDao.observeById(id)
    suspend fun itemNow(id: Long) = mediaDao.byId(id)

    fun search(query: String, tagIds: List<Long>, showHidden: Boolean): Flow<List<MediaEntity>> {
        val q = query.trim()
        return when {
            tagIds.isNotEmpty() -> mediaDao.observeWithAllTags(tagIds, tagIds.size, showHidden)
            q.isNotEmpty() -> {
                val escaped = q.replace("%", "").replace("_", "")
                mediaDao.observeSearch("%$escaped%", showHidden)
            }
            else -> flowOf(emptyList())
        }
    }

    // ---- Item actions --------------------------------------------------------------------

    /** Likes every copy of a merged song so it stays liked whichever source plays it. */
    suspend fun setLiked(id: Long, liked: Boolean) {
        val targets = withContext(Dispatchers.Default) { currentMusicGroups().likeTargets(id) }
        for (copyId in targets) setLikedOne(copyId, liked)
    }

    private suspend fun setLikedOne(id: Long, liked: Boolean) {
        mediaDao.setLiked(id, liked, if (liked) System.currentTimeMillis() else 0)
        val item = mediaDao.byId(id) ?: return
        val remoteId = item.remoteId ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { sourceFor(item.sourceId)?.setRemoteLiked(remoteId, liked) }
        }
    }

    // ---- Music ---------------------------------------------------------------------------

    private val mergePrefs: Flow<Pair<Boolean, List<Long>>> =
        (settings?.settings?.map { it.hideMusicDuplicates to it.musicSourceOrder }
            ?: flowOf(false to emptyList())).distinctUntilChanged()

    /** Copy groups are always computed for the Servers screen's duplicate counts. */
    val musicDuplicates: StateFlow<MusicGroups> =
        combine(mediaDao.observeSongs(true), mergePrefs) { songs, (_, order) ->
            MusicGroups.build(songs, order)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(60_000), MusicGroups.EMPTY)

    /** Groups used by music lists; empty while duplicate merging is disabled. */
    val musicGroups: StateFlow<MusicGroups> =
        combine(musicDuplicates, mergePrefs) { groups, (enabled, _) ->
            if (enabled) groups else MusicGroups.EMPTY
        }.stateIn(scope, SharingStarted.WhileSubscribed(60_000), MusicGroups.EMPTY)

    private val mergeOn: Flow<Boolean> = mergePrefs.map { it.first }.distinctUntilChanged()

    private suspend fun currentMusicGroups(): MusicGroups {
        val (enabled, order) = mergePrefs.first()
        if (!enabled) return MusicGroups.EMPTY
        return musicGroups.value.takeIf { it.groups.isNotEmpty() }
            ?: MusicGroups.build(mediaDao.observeSongs(true).first(), order)
    }

    private fun merged(flow: Flow<List<MediaEntity>>): Flow<List<MediaEntity>> =
        combine(flow, musicGroups) { list, groups -> groups.apply(list) }
            .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> whenMerged(on: () -> Flow<T>, off: () -> Flow<T>): Flow<T> =
        mergeOn.flatMapLatest { if (it) on() else off() }

    fun songs(showHidden: Boolean) = merged(mediaDao.observeSongs(showHidden))

    fun likedSongs(showHidden: Boolean): Flow<List<MediaEntity>> = whenMerged(
        on = {
            merged(mediaDao.observeSongs(showHidden)).map { all ->
                all.filter { it.liked }.sortedByDescending { it.likedAt }
            }
        },
        off = { mediaDao.observeLikedSongs(showHidden) },
    )

    fun recentSongs(showHidden: Boolean) = merged(mediaDao.observeRecentSongs(showHidden))

    fun artists(showHidden: Boolean): Flow<List<ArtistRow>> = whenMerged(
        on = { songs(showHidden).map(MergedBrowse::artists).flowOn(Dispatchers.Default) },
        off = { mediaDao.observeArtists(showHidden) },
    )

    fun albums(showHidden: Boolean): Flow<List<AlbumRow>> = whenMerged(
        on = { songs(showHidden).map(MergedBrowse::albums).flowOn(Dispatchers.Default) },
        off = { mediaDao.observeAlbums(showHidden) },
    )

    fun musicFolders(showHidden: Boolean) = mediaDao.observeMusicFolders(showHidden)

    fun artistSongs(artist: String, showHidden: Boolean): Flow<List<MediaEntity>> = whenMerged(
        on = { songs(showHidden).map { MergedBrowse.artistSongs(it, artist) } },
        off = { mediaDao.observeArtistSongs(artist, showHidden) },
    )

    fun albumSongs(album: String, showHidden: Boolean): Flow<List<MediaEntity>> = whenMerged(
        on = { songs(showHidden).map { MergedBrowse.albumSongs(it, album) } },
        off = { mediaDao.observeAlbumSongs(album, showHidden) },
    )

    fun folderSongs(folder: String, showHidden: Boolean) =
        merged(mediaDao.observeFolderSongs(folder, showHidden))

    fun searchSongs(query: String, showHidden: Boolean): Flow<List<MediaEntity>> {
        val escaped = songSearchPattern(query)
        return merged(mediaDao.observeSongSearch(escaped, showHidden))
    }

    /** Display names for "Play from…" and the preferred-source order list. */
    fun sourceNames(): Flow<Map<Long, String>> = sourceDao.observeSummaries().map { sources ->
        sources.associate { it.id to it.displayName }
    }

    suspend fun setHidden(id: Long, hidden: Boolean) = mediaDao.setHidden(id, hidden)

    suspend fun markWatched(id: Long) = mediaDao.markWatched(id, System.currentTimeMillis())

    suspend fun clearHistory() = mediaDao.clearHistory()

    fun tagsFor(mediaId: Long) = tagDao.observeTagsFor(mediaId)

    fun tagCounts(showHidden: Boolean) = tagDao.observeTagCounts(showHidden)

    suspend fun saveNoteAndTags(mediaId: Long, note: String, tagsInput: String) {
        val tags = Tags.parse(tagsInput)
        db.withTransaction {
            mediaDao.setNote(mediaId, note.trim())
            tagDao.clearRefs(mediaId)
            val ids = tags.map { name ->
                tagDao.byName(name)?.id ?: tagDao.insert(TagEntity(name = name)).let { newId ->
                    if (newId > 0) {
                        newId
                    } else {
                        tagDao.byName(name)?.id ?: error("Tag vanished while saving: $name")
                    }
                }
            }
            tagDao.insertRefs(ids.map { MediaTagRef(mediaId, it) })
            tagDao.deleteOrphans()
        }
    }

    /** Offline copies win over streaming. */
    suspend fun playback(item: MediaEntity): PlaybackRequest {
        item.localUri?.let { local ->
            if (exists(local)) return PlaybackRequest(Uri.parse(local))
        }
        return sourceFor(item.sourceId)?.playback(item.uri)
            ?: PlaybackRequest(Uri.parse(item.uri))
    }

    suspend fun shareUri(item: MediaEntity): Uri? {
        item.localUri?.let { local -> if (exists(local)) return Uri.parse(local) }
        return sourceFor(item.sourceId)?.shareUri(item.uri)
    }

    private fun exists(uri: String): Boolean = runCatching {
        context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    }.getOrDefault(false)

    suspend fun setLocalCopy(mediaId: Long, localUri: String?) =
        mediaDao.setLocalUri(mediaId, localUri)

    suspend fun mediaSourceFor(item: MediaEntity): MediaSource? = sourceFor(item.sourceId)

    /** Local items use caller-owned trash; remote items are deleted and dropped from the index. */
    suspend fun deleteFile(item: MediaEntity): Boolean = withContext(Dispatchers.IO) {
        val source = sourceFor(item.sourceId)
        val type = source?.type
        if (trash != null && (type == SourceType.FILE || type == SourceType.SAF_TREE)) {
            return@withContext trash.put(item, type)
        }
        val deleted = source?.delete(item.uri) ?: false
        if (deleted) mediaDao.delete(item.id)
        deleted
    }

    // ---- Playlists -----------------------------------------------------------------------

    fun playlists(showHidden: Boolean) = playlistDao.observeSummaries(showHidden)
    fun playlist(id: Long) = playlistDao.observe(id)
    fun playlistItems(id: Long, showHidden: Boolean) = playlistDao.observeItems(id, showHidden)
    fun membership(mediaId: Long) = playlistDao.observeMembership(mediaId)
    fun playlistEntryIds(id: Long) = playlistDao.observeEntryIds(id)
    fun rawPlaylistSongs() = mediaDao.observeSongs(false)

    suspend fun createPlaylist(name: String): Long {
        val now = System.currentTimeMillis()
        return playlistDao.insert(
            PlaylistEntity(
                name = name.trim().ifEmpty {
                    context.getString(R.string.default_playlist_name)
                },
                createdAt = now,
                uuid = UUID.randomUUID().toString(),
                updatedAt = now,
            ),
        )
    }

    suspend fun renamePlaylist(id: Long, name: String) = playlistDao.rename(id, name.trim())

    suspend fun deletePlaylist(id: Long) = db.withTransaction {
        playlistDao.byId(id)?.uuid?.takeIf { it.isNotEmpty() }?.let {
            playlistDao.insertTombstone(SyncTombstone("playlist:$it", System.currentTimeMillis()))
        }
        playlistDao.delete(id)
    }

    /** Gives legacy playlists without one a stable sync id. */
    suspend fun ensurePlaylistUuids() = playlistDao.all().filter { it.uuid.isEmpty() }.forEach {
        playlistDao.setUuid(it.id, UUID.randomUUID().toString())
    }

    suspend fun addToPlaylist(playlistId: Long, mediaId: Long) = db.withTransaction {
        playlistDao.insertEntry(
            PlaylistEntry(
                playlistId,
                mediaId,
                playlistDao.nextPosition(playlistId),
                System.currentTimeMillis(),
            ),
        )
        playlistDao.touch(playlistId)
    }

    suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long) = db.withTransaction {
        playlistDao.removeEntry(playlistId, mediaId)
        playlistDao.touch(playlistId)
    }

    /** Moves an entry one step up (-1) or down (+1) and renumbers positions densely. */
    suspend fun moveInPlaylist(playlistId: Long, mediaId: Long, delta: Int) = db.withTransaction {
        val ids = playlistDao.orderedMediaIds(playlistId).toMutableList()
        val from = ids.indexOf(mediaId)
        if (from < 0) return@withTransaction
        val to = (from + delta).coerceIn(0, ids.lastIndex)
        if (from == to) return@withTransaction
        ids.add(to, ids.removeAt(from))
        ids.forEachIndexed { index, id -> playlistDao.setPosition(playlistId, id, index) }
        playlistDao.touch(playlistId)
    }
}
