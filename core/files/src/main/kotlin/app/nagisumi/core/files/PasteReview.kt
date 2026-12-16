// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.files

import java.io.IOException
import java.util.Locale

enum class PasteChoice { KEEP_BOTH, SKIP, REPLACE }

enum class PasteStatus { COPIED, MOVED, SOURCE_RETAINED, SKIPPED, FAILED, NOT_STARTED }

data class PasteItem(
    val source: FileNode,
    val clash: FileNode?,
    val batchClash: Boolean,
    val canReplace: Boolean,
) {
    val hasClash: Boolean get() = clash != null || batchClash
}

data class PastePlan(val clip: Clipboard, val target: FileNode, val items: List<PasteItem>)

data class PasteItemResult(val item: PasteItem, val status: PasteStatus) {
    val canRetry: Boolean get() = status == PasteStatus.FAILED || status == PasteStatus.NOT_STARTED
}

class PasteReview(private val backendFor: (FileNode) -> FileBackend) {
    fun plan(clip: Clipboard, target: FileNode): PastePlan {
        if (!target.canWrite) throw IOException("Destination is not writable")
        val backend = backendFor(target)
        val byName = backend.listAll(target).groupBy { it.name.lowercase(Locale.ROOT) }
        val batch = clip.nodes.groupingBy { it.name.lowercase(Locale.ROOT) }.eachCount()
        val items = clip.nodes.map { source ->
            val name = source.name.lowercase(Locale.ROOT)
            val matches = byName[name].orEmpty()
            val duplicates = (batch[name] ?: 0) > 1
            val exact = matches.singleOrNull()
            PasteItem(
                source = source,
                clash = matches.firstOrNull(),
                batchClash = duplicates,
                canReplace = !duplicates && exact != null && exact.key != source.key &&
                    !source.isDir && backend.supportsAtomicReplace(exact),
            )
        }
        return PastePlan(clip, target, items)
    }
}
