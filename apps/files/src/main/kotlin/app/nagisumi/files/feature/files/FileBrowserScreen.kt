// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.feature.files

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AddToPhotos
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nagisumi.core.media.data.prefs.Settings
import app.nagisumi.core.media.data.source.SourceType
import app.nagisumi.core.files.Clipboard
import app.nagisumi.files.R
import app.nagisumi.files.ui.Fmt
import app.nagisumi.core.files.FileNames
import app.nagisumi.core.files.FileNode
import app.nagisumi.core.files.FileSort
import app.nagisumi.core.files.NodeKind
import app.nagisumi.core.files.PasteChoice
import app.nagisumi.core.files.PasteItemResult
import app.nagisumi.core.files.PastePlan
import app.nagisumi.core.files.PasteStatus
import app.nagisumi.files.ui.LocalContainer
import app.nagisumi.files.ui.ConfirmDialog
import app.nagisumi.core.design.components.EmptyState
import app.nagisumi.core.design.components.GlassIconButton
import app.nagisumi.core.design.components.GlassPill
import app.nagisumi.core.design.components.GlassScreen
import app.nagisumi.core.design.components.LargeTitle
import app.nagisumi.core.design.components.LocalHazeState
import app.nagisumi.files.ui.TextInputDialog
import app.nagisumi.core.design.components.chromeGlass
import app.nagisumi.core.design.components.collapsedState
import app.nagisumi.core.design.components.rememberHaptics
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.design.theme.NgSpace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SORTS = listOf("name" to "Name", "date" to "Date modified", "size" to "Size", "type" to "Type")

/** One action in the floating selection bar. */
data class BarAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

@Composable
fun SelectionBar(actions: List<BarAction>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = NgSpace.l, vertical = NgSpace.m)
            .fillMaxWidth()
            .chromeGlass(NgRadius.Large)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = NgSpace.s, vertical = NgSpace.s),
        horizontalArrangement = Arrangement.spacedBy(NgSpace.xs),
    ) {
        actions.forEach { a ->
            Column(
                Modifier
                    .padding(horizontal = 6.dp)
                    .clip(NgRadius.Small)
                    .clickable(enabled = a.enabled, onClick = a.onClick)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(a.icon, a.label, tint = if (a.enabled) NgColors.TextPrimary else NgColors.TextTertiary, modifier = Modifier.size(22.dp))
                Text(a.label, style = MaterialTheme.typography.labelSmall, color = if (a.enabled) NgColors.TextSecondary else NgColors.TextTertiary)
            }
        }
    }
}

private val DirectoryStackSaver = listSaver<List<FileNode>, Any>(
    save = { nodes ->
        nodes.flatMap { node ->
            listOf(node.kind.name, node.id, node.name, node.treeUri.orEmpty(), node.path, node.canWrite)
        }
    },
    restore = { values ->
        values.chunked(6).map { fields ->
            FileNode(
                kind = NodeKind.valueOf(fields[0] as String),
                id = fields[1] as String,
                name = fields[2] as String,
                isDir = true,
                treeUri = (fields[3] as String).ifEmpty { null },
                path = fields[4] as String,
                canWrite = fields[5] as Boolean,
            )
        }
    },
)

@Composable
fun FileBrowserScreen(root: FileNode, onBack: () -> Unit) {
    val container = LocalContainer.current
    val files = container.files
    val ctx = LocalContext.current
    val pasteCancelled = stringResource(R.string.files_paste_cancelled)
    val pasteChecking = stringResource(R.string.files_paste_checking)
    val pasteUnavailable = stringResource(R.string.files_paste_cannot_review)
    val pasteStarting = stringResource(R.string.files_paste_starting)
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val clipboard by files.clipboard.collectAsStateWithLifecycle()
    var stack by rememberSaveable(root.key, stateSaver = DirectoryStackSaver) { mutableStateOf(listOf(root)) }
    val dir = stack.last()
    var refresh by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf(setOf<String>()) }
    var searching by rememberSaveable(root.key) { mutableStateOf(false) }
    var query by rememberSaveable(root.key) { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var pasteJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var plan by remember { mutableStateOf<PastePlan?>(null) }
    var choices by remember { mutableStateOf<Map<String, PasteChoice>>(emptyMap()) }
    var confirmReplace by remember { mutableStateOf(false) }
    var pasteResults by remember { mutableStateOf<List<PasteItemResult>>(emptyList()) }
    var resultsPlan by remember { mutableStateOf<PastePlan?>(null) }
    var resultOpen by remember { mutableStateOf(false) }

    var sortMenu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<FileNode?>(null) }
    var deleting by remember { mutableStateOf<List<FileNode>?>(null) }
    var info by remember { mutableStateOf<FileNode?>(null) }

    val needle = query.trim()
    val isQuery = searching && needle.isNotEmpty()
    val loaded by key(dir.key, refresh, isQuery, needle) {
        produceState<List<FileNode>?>(null) {
            value = if (isQuery) {
                delay(300)
                files.search(dir, needle)
            } else {
                files.list(dir)
            }
        }
    }
    val shown = remember(loaded, settings.filesSort, settings.filesAscending) {
        FileSort.sort(loaded.orEmpty(), settings.filesSort, settings.filesAscending)
    }
    val visibleKeys = remember(shown) { shown.mapTo(hashSetOf()) { it.key } }
    val selectedNodes = remember(shown, selection) { shown.filter { it.key in selection } }
    val grid = rememberLazyGridState()
    val collapsed by grid.collapsedState()
    LaunchedEffect(loaded, visibleKeys) {
        if (loaded != null) selection = selection.intersect(visibleKeys)
    }
    LaunchedEffect(Unit) { files.errors.collect { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() } }

    /** Remote files are copied to the cache first so other apps can open or share them. */
    fun withLocal(nodes: List<FileNode>, then: (List<FileNode>) -> Unit) {
        if (nodes.none { it.isRemote }) { then(nodes); return }
        scope.launch {
            val out = mutableListOf<FileNode>()
            for (n in nodes) {
                if (!n.isRemote) { out += n; continue }
                busy = "Downloading ${n.name}…"
                val f = files.fetchToCache(n) { p -> busy = "Downloading ${n.name}… ${(p * 100).toInt()}%" }
                if (f != null) out += FileNode.raw(f).copy(mime = n.mime)
            }
            busy = null
            if (out.isNotEmpty()) then(out)
        }
    }

    fun leaveSearch() {
        selection = emptySet()
        searching = false
        query = ""
    }

    fun goBack() {
        when (browserBackAction(selection.isNotEmpty(), searching, stack.size)) {
            BrowserBack.CLEAR_SELECTION -> selection = emptySet()
            BrowserBack.CLOSE_SEARCH -> leaveSearch()
            BrowserBack.PARENT -> {
                leaveSearch()
                stack = stack.dropLast(1)
            }
            BrowserBack.LEAVE -> onBack()
        }
    }

    BackHandler(enabled = selection.isNotEmpty() || searching || stack.size > 1, onBack = ::goBack)

    fun open(n: FileNode) {
        if (selection.isNotEmpty()) {
            selection = if (n.key in selection) selection - n.key else selection + n.key
            return
        }
        when {
            n.isDir -> { leaveSearch(); stack = stack + n }
            else -> withLocal(listOf(n)) { openWith(ctx, it.first()) }
        }
    }
    fun longPress(n: FileNode) { haptics.tick(); selection = selection + n.key }
    fun done(msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show(); refresh++; selection = emptySet() }

    fun preflight(clip: Clipboard, destination: FileNode) {
        if (busy != null) return
        scope.launch {
            busy = pasteChecking
            try {
                choices = emptyMap()
                plan = files.planPaste(clip, destination)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(ctx, pasteUnavailable, Toast.LENGTH_LONG).show()
                resultOpen = pasteResults.isNotEmpty()
            } finally {
                busy = null
            }
        }
    }

    fun executePlan(review: PastePlan) {
        val decisions = choices
        plan = null
        confirmReplace = false
        resultsPlan = review
        val retained = pasteResults.filter { old ->
            review.items.none { it.source.key == old.item.source.key }
        }
        pasteResults = retained + review.items.map {
            PasteItemResult(it, PasteStatus.NOT_STARTED)
        }
        resultOpen = false
        pasteJob = scope.launch {
            busy = pasteStarting
            try {
                files.pasteReviewed(
                    review, decisions,
                    onProgress = { p ->
                        Snapshot.withMutableSnapshot {
                            busy = if (p.totalBytes > 0) {
                                "${p.name} · ${Fmt.size(ctx, p.doneBytes)} / " +
                                    Fmt.size(ctx, p.totalBytes)
                            } else p.name
                        }
                    },
                    onItem = { outcome ->
                        Snapshot.withMutableSnapshot {
                            pasteResults = pasteResults.map {
                                if (it.item.source.key == outcome.item.source.key) outcome else it
                            }
                        }
                    },
                )
            } catch (e: CancellationException) {
                Toast.makeText(ctx, pasteCancelled, Toast.LENGTH_SHORT).show()
                throw e
            } finally {
                busy = null
                pasteJob = null
                refresh++
                resultOpen = true
            }
        }
    }

    BackHandler(enabled = pasteJob != null) { pasteJob?.cancel() }
    val review = plan
    if (review != null && !confirmReplace) {
        PasteReviewDialog(
            plan = review,
            choices = choices,
            onChoice = { id, choice -> choices = choices + (id to choice) },
            onContinue = {
                if (PasteChoice.REPLACE in choices.values) confirmReplace = true
                else executePlan(review)
            },
            onDismiss = { plan = null; resultOpen = pasteResults.isNotEmpty() },
        )
    }
    if (review != null && confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.files_confirm_replacement)) },
            text = {
                Text(stringResource(
                    R.string.files_confirm_replacement_body,
                    choices.values.count { it == PasteChoice.REPLACE },
                ))
            },
            confirmButton = {
                TextButton(onClick = { executePlan(review) }) {
                    Text(stringResource(R.string.files_replace))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
    if (resultOpen && pasteResults.isNotEmpty()) {
        PasteResultsDialog(
            results = pasteResults,
            onRetry = {
                val previous = resultsPlan
                if (previous != null) {
                    val remaining = pasteResults.filter(PasteItemResult::canRetry)
                        .map { it.item.source }
                    resultOpen = false
                    preflight(previous.clip.copy(nodes = remaining), previous.target)
                }
            },
            onDismiss = { resultOpen = false; pasteResults = emptyList(); resultsPlan = null },
        )
    }


    GlassScreen(
        title = dir.name,
        collapsed = collapsed,
        onBack = ::goBack,
        actions = {
            val haze = LocalHazeState.current
            GlassIconButton(Icons.Outlined.Search, "Search", {
                if (searching) leaveSearch()
                else { selection = emptySet(); searching = true }
            }, size = 40.dp, hazeState = haze)
            if (dir.canWrite) GlassIconButton(Icons.Outlined.CreateNewFolder, "New folder", { creating = true }, size = 40.dp, hazeState = haze)
            Box {
                GlassIconButton(Icons.AutoMirrored.Outlined.Sort, "Sort", { sortMenu = true }, size = 40.dp, hazeState = haze)
                DropdownMenu(sortMenu, { sortMenu = false }, containerColor = NgColors.SurfaceHigh, shape = NgRadius.Card) {
                    SORTS.forEach { (k, label) ->
                        val sel = settings.filesSort == k
                        DropdownMenuItem(
                            text = { Text(label + if (sel) (if (settings.filesAscending) "  ↑" else "  ↓") else "") },
                            onClick = {
                                sortMenu = false
                                container.appScope.launch { container.settings.setFilesSort(k, if (sel) !settings.filesAscending else true) }
                            },
                        )
                    }
                }
            }
            GlassIconButton(
                if (settings.filesGrid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, "Layout",
                { container.appScope.launch { container.settings.setFilesGrid(!settings.filesGrid) } }, size = 40.dp, hazeState = haze,
            )
        },
        overlay = {
            Column(Modifier.align(Alignment.BottomCenter)) {
                AnimatedVisibility(busy != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    Row(
                        Modifier.padding(NgSpace.l).fillMaxWidth().chromeGlass(NgRadius.Large).padding(NgSpace.l),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = NgColors.TextPrimary, strokeWidth = 2.dp)
                        Text("  ${busy ?: ""}", color = NgColors.TextPrimary, maxLines = 1)
                    }
                }
                if (selectedNodes.isNotEmpty()) {
                    val single = selectedNodes.singleOrNull()
                    SelectionBar(
                        listOf(
                            BarAction("Copy", Icons.Outlined.ContentCopy) {
                                files.setClipboard(Clipboard(selectedNodes, dir, move = false)); selection = emptySet()
                                Toast.makeText(ctx, "Open the destination, then Paste", Toast.LENGTH_SHORT).show()
                            },
                            BarAction("Move", Icons.AutoMirrored.Outlined.DriveFileMove, enabled = dir.canWrite) {
                                files.setClipboard(Clipboard(selectedNodes, dir, move = true)); selection = emptySet()
                                Toast.makeText(ctx, "Open the destination, then Paste", Toast.LENGTH_SHORT).show()
                            },
                            BarAction("Rename", Icons.Outlined.DriveFileRenameOutline, enabled = single != null && dir.canWrite) { renaming = single },
                            BarAction("Delete", Icons.Outlined.Delete, enabled = dir.canWrite) { deleting = selectedNodes },
                            BarAction("Share", Icons.Outlined.Share) { val sel = selectedNodes; withLocal(sel.filter { !it.isDir }) { shareNodes(ctx, it) } },
                            BarAction("Open with", Icons.AutoMirrored.Outlined.OpenInNew, enabled = single != null && !single.isDir) { single?.let { n -> selection = emptySet(); withLocal(listOf(n)) { openWith(ctx, it.first()) } } },
                            BarAction("Info", Icons.Outlined.Info, enabled = single != null) { info = single },
                            BarAction("Add source", Icons.Outlined.AddToPhotos, enabled = single?.isDir == true) {
                                val n = single ?: return@BarAction
                                container.appScope.launch {
                                    when (n.kind) {
                                        NodeKind.RAW -> container.library.addFolderSource(SourceType.FILE, n.id, n.name)
                                        NodeKind.REMOTE -> {
                                            val acc = container.accounts.get(n.treeUri)
                                            val t = if (acc?.type == app.nagisumi.core.servers.accounts.AccountType.SMB) SourceType.SMB else SourceType.SFTP
                                            container.library.addRemoteSource(t, n.id, n.name, n.treeUri.orEmpty())
                                        }
                                        else -> container.library.addFolderSource(SourceType.SAF_TREE, n.uri.toString(), n.name)
                                    }
                                }
                                done("Added “${n.name}” to Nagisumi")
                            },
                            BarAction("All", Icons.Outlined.SelectAll) { selection = shown.map { it.key }.toSet() },
                            BarAction("Cancel", Icons.Outlined.Close) { selection = emptySet() },
                        ),
                    )
                } else if (pasteJob != null) {
                    SelectionBar(listOf(
                        BarAction(stringResource(android.R.string.cancel), Icons.Outlined.Close) {
                            pasteJob?.cancel()
                        },
                    ))
                } else clipboard?.let { clip ->
                    SelectionBar(
                        listOf(
                            BarAction(
                                stringResource(R.string.files_paste_here, clip.nodes.size),
                                Icons.Outlined.ContentPaste,
                                enabled = dir.canWrite && busy == null,
                            ) {
                                pasteResults = emptyList()
                                resultsPlan = null
                                preflight(clip, dir)
                            },
                            BarAction(stringResource(android.R.string.cancel), Icons.Outlined.Close) {
                                files.setClipboard(null)
                            },
                        ),
                    )
                }
            }
        },
    ) { mod ->
        val bottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 110.dp
        LazyVerticalGrid(
            columns = if (settings.filesGrid) GridCells.Adaptive(104.dp) else GridCells.Fixed(1),
            state = grid,
            modifier = mod,
            contentPadding = PaddingValues(start = NgSpace.s, end = NgSpace.s, bottom = bottomPad),
        ) {
            full { LargeTitle(dir.name, if (searching) "Searching in this folder and below" else null, horizontalPadding = NgSpace.m) }
            full {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NgSpace.s, vertical = NgSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    stack.forEachIndexed { i, n ->
                        if (i > 0) Icon(Icons.Outlined.ChevronRight, null, tint = NgColors.TextTertiary, modifier = Modifier.size(18.dp))
                        GlassPill(n.name, selected = i == stack.lastIndex, onClick = {
                            if (i != stack.lastIndex) {
                                leaveSearch()
                                stack = stack.take(i + 1)
                            }
                        })
                    }
                }
            }
            if (searching) {
                full {
                    OutlinedTextField(
                        query, { selection = emptySet(); query = it }, singleLine = true, shape = NgRadius.Pill,
                        placeholder = { Text("Search file names") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        modifier = Modifier.fillMaxWidth().padding(NgSpace.s),
                    )
                }
            }
            val loading = loaded == null
            if (loading) {
                full { Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = NgColors.TextSecondary) } }
            } else if (shown.isEmpty()) {
                full { EmptyState(Icons.Outlined.FolderOpen, if (searching) "No matches" else "Empty folder", if (searching) "Try another name." else "Nothing here yet.") }
            }
            items(shown, key = { it.key }, span = { GridItemSpan(1) }) { n ->
                val sel = n.key in selection
                if (settings.filesGrid) FileTile(n, sel, { open(n) }, { longPress(n) })
                else FileRow(n, sel, { open(n) }, { longPress(n) })
            }
        }
    }

    if (creating) {
        TextInputDialog("New folder", "New folder", "Create", onConfirm = { name ->
            if (!FileNames.isValid(name)) { Toast.makeText(ctx, "Invalid name", Toast.LENGTH_SHORT).show() }
            else scope.launch { if (files.createDir(dir, name) != null) done("Folder created") else done("Couldn't create the folder") }
        }, onDismiss = { creating = false })
    }
    renaming?.let { n ->
        TextInputDialog("Rename", n.name, "Rename", onConfirm = { name ->
            if (!FileNames.isValid(name)) { Toast.makeText(ctx, "Invalid name", Toast.LENGTH_SHORT).show() }
            else scope.launch { if (files.rename(n, name) != null) done("Renamed") else done("Couldn't rename") }
        }, onDismiss = { renaming = null })
    }
    deleting?.let { nodes ->
        ConfirmDialog(
            "Delete ${nodes.size} item${if (nodes.size == 1) "" else "s"}?",
            if (dir.isRemote) "This permanently deletes " + (nodes.singleOrNull()?.let { "“${it.name}”" } ?: "the selected items") +
                (if (nodes.any { it.isDir }) " and everything inside" else "") + " on the server."
            else (nodes.singleOrNull()?.let { "“${it.name}” moves to the Trash. You can restore it" } ?: "The selected items move to the Trash. You can restore them") +
                " from Files → Tools → Trash for 30 days.",
            "Delete",
            destructive = true,
            onConfirm = {
                scope.launch {
                    busy = "Deleting…"
                    val r = files.delete(nodes)
                    busy = null
                    val verb = if (dir.isRemote) "deleted" else "moved to Trash"
                    done(if (r.failed == 0) "${r.ok} $verb" else "${r.ok} $verb, ${r.failed} failed")
                }
            },
            onDismiss = { deleting = null },
        )
    }
    info?.let { FileInfoSheet(it) { info = null } }
}

fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }
