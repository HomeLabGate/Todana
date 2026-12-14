// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.repo

import app.nagisumi.core.media.core.hash.DuplicateFinder
import app.nagisumi.core.media.data.db.MediaDatabase
import app.nagisumi.core.media.data.db.MediaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Finds byte-identical files across all sources, caching hashes in the index. */
class DuplicateRepository(
    private val db: MediaDatabase,
    private val library: LibraryRepository,
) {
    suspend fun findDuplicates(
        showHidden: Boolean = true,
        onProgress: (Int, Int) -> Unit,
    ): List<List<MediaEntity>> =
        withContext(Dispatchers.IO) {
            val dao = db.media()
            val items = dao.sameSizeCandidates()
                .filter { showHidden || !it.hidden }
                .associateBy { it.id }
            val candidates = items.values.map {
                DuplicateFinder.Candidate(it.id, it.size, it.partialHash, it.fullHash)
            }
            val groups = DuplicateFinder.findGroups(
                candidates = candidates,
                open = { id ->
                    val media = items.getValue(id)
                    runBlocking { library.mediaSourceFor(media) }
                        ?.byteSource(media.uri, media.size)
                        ?: error("Source missing for ${media.name}")
                },
                onHashed = { id, partial, full ->
                    runBlocking { dao.setHashes(id, partial, full) }
                },
                onProgress = onProgress,
            )
            // Oldest copy first, so it is the one kept by default.
            groups.map { ids ->
                ids.mapNotNull { items[it] }
                    .sortedWith(compareBy({ it.dateModified }, { it.id }))
            }.sortedByDescending { it.first().size }
        }
}
