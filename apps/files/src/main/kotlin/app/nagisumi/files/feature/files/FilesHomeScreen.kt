// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.feature.files

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nagisumi.core.files.Category
import app.nagisumi.core.servers.accounts.AccountType
import app.nagisumi.core.files.FileNode
import app.nagisumi.core.files.StorageSummary
import app.nagisumi.files.ui.ListRow
import app.nagisumi.files.ui.LocalContainer
import app.nagisumi.core.design.components.FloatingNavReserve
import app.nagisumi.files.ui.Fmt
import app.nagisumi.core.design.components.GlassPill
import app.nagisumi.core.design.components.GlassScreen
import app.nagisumi.core.design.components.LargeTitle
import app.nagisumi.core.design.components.SectionCard
import app.nagisumi.core.design.components.collapsedState
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.design.theme.NgSpace

private val MEDIA_PERMISSIONS = arrayOf(
    Manifest.permission.READ_MEDIA_VIDEO,
    Manifest.permission.READ_MEDIA_IMAGES,
    Manifest.permission.READ_MEDIA_AUDIO,
)

fun categoryIcon(c: Category) = when (c) {
    Category.VIDEOS -> Icons.Outlined.Movie
    Category.IMAGES -> Icons.Outlined.Image
    Category.AUDIO -> Icons.Outlined.MusicNote
    Category.DOCUMENTS -> Icons.Outlined.Description
    Category.DOWNLOADS -> Icons.Outlined.Download
    Category.APKS -> Icons.Outlined.Android
}

/** Shade per category for the monochrome storage bar. */
private fun shade(c: Category) = when (c) {
    Category.VIDEOS -> Color(0xFFF2F2F2)
    Category.IMAGES -> Color(0xFFBDBDC2)
    Category.AUDIO -> Color(0xFF8E8E93)
    Category.DOCUMENTS -> Color(0xFF636366)
    Category.APKS -> Color(0xFF48484A)
    Category.DOWNLOADS -> Color(0xFF3A3A3C)
}

@Composable
fun FilesHomeScreen(
    onBrowse: (FileNode) -> Unit,
    onCategory: (Category) -> Unit,
    onTrash: () -> Unit = {},
    onTool: (String) -> Unit = {},
    onNextcloud: (String) -> Unit = {},
    onAbout: () -> Unit = {},
) {
    val container = LocalContainer.current
    val files = container.files
    val ctx = LocalContext.current
    val list = rememberLazyListState()
    val collapsed by list.collapsedState()
    var resumeTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val allFiles = remember(resumeTick) { files.hasAllFilesAccess() }
    val mediaGranted = remember(resumeTick) {
        MEDIA_PERMISSIONS.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }
    var permTick by remember { mutableIntStateOf(0) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resumeTick++; permTick++ }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            resumeTick++
        }
    }
    val summary by produceState<StorageSummary?>(null, resumeTick) { value = files.storageSummary() }
    val recent by produceState(emptyList<FileNode>(), resumeTick, mediaGranted) { value = if (mediaGranted || allFiles) files.recent() else emptyList() }
    val trees = remember(resumeTick) { files.grantedTrees() }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + FloatingNavReserve

    GlassScreen(title = "Files", collapsed = collapsed, onSettings = onAbout) { mod ->
        LazyColumn(modifier = mod, state = list, contentPadding = PaddingValues(bottom = bottom)) {
            item { LargeTitle("Files") }
            item { summary?.let { StorageCard(it) } }
            item {
                SectionCard(title = "Categories") {
                    Category.entries.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = NgSpace.s, vertical = NgSpace.xs)) {
                            row.forEach { c ->
                                Column(
                                    Modifier.weight(1f).clip(NgRadius.Card).clickable { onCategory(c) }.padding(vertical = NgSpace.m),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(Modifier.size(44.dp).clip(NgRadius.Pill).background(NgColors.SurfaceHigh), contentAlignment = Alignment.Center) {
                                        Icon(categoryIcon(c), null, tint = NgColors.TextPrimary)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(c.labelRes), style = MaterialTheme.typography.labelMedium, color = NgColors.TextPrimary, maxLines = 1)
                                    summary?.byCategory?.get(c)?.let {
                                        Text(Fmt.size(ctx, it), style = MaterialTheme.typography.labelSmall, color = NgColors.TextTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!mediaGranted && !allFiles) {
                item {
                    SectionCard {
                        ListRow(
                            title = "Allow media access",
                            subtitle = "Needed for categories and recent files. Videos, images and audio only.",
                            leading = { Icon(Icons.Outlined.Shield, null, tint = NgColors.TextPrimary) },
                            onClick = { permLauncher.launch(MEDIA_PERMISSIONS) },
                        )
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    Text("RECENT", style = MaterialTheme.typography.labelSmall, color = NgColors.TextTertiary, modifier = Modifier.padding(start = 32.dp, top = NgSpace.m, bottom = NgSpace.s))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NgSpace.l),
                        horizontalArrangement = Arrangement.spacedBy(NgSpace.s),
                    ) {
                        recent.forEach { n ->
                            Column(Modifier.width(96.dp).clip(NgRadius.Card).clickable { openWith(ctx, n) }) {
                                FileThumb(n, Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)), iconSize = 32.dp)
                                Text(n.name, style = MaterialTheme.typography.labelSmall, color = NgColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(4.dp))
                            }
                        }
                    }
                }
            }
            item {
                SectionCard(title = "Locations") {
                    if (allFiles) {
                        ListRow(
                            title = "Internal storage",
                            subtitle = summary?.let { "${Fmt.size(ctx, it.free)} free of ${Fmt.size(ctx, it.total)}" },
                            leading = { Icon(Icons.Outlined.PhoneAndroid, null, tint = NgColors.TextPrimary) },
                            onClick = { onBrowse(files.internalRoot()) },
                        )
                    }
                    trees.forEach { t ->
                        ListRow(
                            title = t.name,
                            subtitle = "Granted folder",
                            leading = { Icon(Icons.Outlined.Folder, null, tint = NgColors.TextPrimary) },
                            onClick = { onBrowse(t) },
                        )
                    }
                    ListRow(
                        title = "Add folder access",
                        subtitle = "Pick a folder to browse and manage (works without extra permissions)",
                        leading = { Icon(Icons.Outlined.Add, null, tint = NgColors.TextPrimary) },
                        onClick = { treePicker.launch(null) },
                    )
                }
            }
            item { ToolsCard(onTrash, onTool, onNextcloud) }
            if (!allFiles) {
                item {
                    SectionCard(title = "Optional") {
                        Column(Modifier.padding(NgSpace.l)) {
                            Text("All files access", style = MaterialTheme.typography.titleMedium, color = NgColors.TextPrimary)
                            Spacer(Modifier.height(NgSpace.xs))
                            Text(
                                "Lets Nagisumi browse your whole internal storage like My Files, without picking folders one by one. " +
                                    "It's optional: everything else works with folder access. Nagisumi has no ads or tracking, and file access stays on the device.",
                                style = MaterialTheme.typography.bodySmall, color = NgColors.TextSecondary,
                            )
                            Spacer(Modifier.height(NgSpace.m))
                            GlassPill("Open permission settings", selected = true, onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                                }.onFailure { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageCard(s: StorageSummary) {
    val ctx = LocalContext.current
    SectionCard(title = "Storage") {
        Column(Modifier.padding(NgSpace.l)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.size(ctx, s.used), style = MaterialTheme.typography.headlineMedium, color = NgColors.TextPrimary)
                Spacer(Modifier.width(NgSpace.s))
                Text("used of ${Fmt.size(ctx, s.total)}", style = MaterialTheme.typography.bodyMedium, color = NgColors.TextSecondary, modifier = Modifier.padding(bottom = 4.dp))
            }
            Spacer(Modifier.height(NgSpace.m))
            Row(Modifier.fillMaxWidth().height(10.dp).clip(NgRadius.Pill).background(NgColors.SurfaceHigh)) {
                val total = s.total.coerceAtLeast(1).toFloat()
                var known = 0L
                s.byCategory.forEach { (c, bytes) ->
                    if (bytes > 0) {
                        known += bytes
                        Box(Modifier.weight((bytes / total).coerceAtLeast(0.004f)).fillMaxHeight().background(shade(c)))
                    }
                }
                val other = (s.used - known).coerceAtLeast(0)
                if (other > 0) Box(Modifier.weight((other / total).coerceAtLeast(0.004f)).fillMaxHeight().background(Color(0xFF2C2C2E)))
                val free = s.free.coerceAtLeast(0)
                if (free > 0) Spacer(Modifier.weight((free / total).coerceAtLeast(0.004f)))
            }
            Spacer(Modifier.height(NgSpace.m))
            Row(horizontalArrangement = Arrangement.spacedBy(NgSpace.m), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                s.byCategory.filter { it.value > 0 }.forEach { (c, _) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(NgRadius.Pill).background(shade(c)))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(c.labelRes), style = MaterialTheme.typography.labelSmall, color = NgColors.TextSecondary)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(NgRadius.Pill).background(Color(0xFF2C2C2E)))
                    Spacer(Modifier.width(4.dp))
                    Text("System & other", style = MaterialTheme.typography.labelSmall, color = NgColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun ToolsCard(
    onTrash: () -> Unit,
    onTool: (String) -> Unit,
    onNextcloud: (String) -> Unit,
) {
    val container = LocalContainer.current
    val ctx = LocalContext.current
    val accounts by container.accounts.accounts.collectAsStateWithLifecycle()
    SectionCard(title = "Tools") {
        ListRow(
            title = "Network storage",
            subtitle = "SFTP and SMB servers: browse, copy, stream into your feeds",
            leading = { Icon(Icons.Outlined.Dns, null, tint = NgColors.TextPrimary) },
            onClick = { onTool("remotes") },
        )
        accounts.filter { it.type == AccountType.NEXTCLOUD }.forEach { a ->
            ListRow(
                title = a.displayName,
                subtitle = "Nextcloud files",
                leading = { Icon(Icons.Outlined.Cloud, null, tint = NgColors.TextPrimary) },
                onClick = { onNextcloud(a.id) },
            )
        }
        ListRow(
            title = "Archives",
            subtitle = "Extract ZIP, TAR, GZ, XZ and 7z; compress files to ZIP",
            leading = { Icon(Icons.Outlined.FolderZip, null, tint = NgColors.TextPrimary) },
            onClick = { onTool("archives") },
        )
        ListRow(
            title = "Convert (VERT)",
            subtitle = "Convert videos via vertd; images, audio and docs in VERT",
            leading = { Icon(Icons.Outlined.Transform, null, tint = NgColors.TextPrimary) },
            onClick = { onTool("convert") },
        )
        // Notes and Office are separate suite apps now; hide the rows if they are missing.
        listOf(
            "app.nagisumi.notes" to ("Open Notes" to "Markdown and text notes"),
            "app.nagisumi.office" to ("Open Office" to "Documents, spreadsheets and PDFs"),
        ).forEach { (pkg, labels) ->
            val launch = remember(pkg) {
                ctx.packageManager.getLaunchIntentForPackage(pkg)
                    ?: ctx.packageManager.getLaunchIntentForPackage("$pkg.debug")
            }
            if (launch != null) {
                ListRow(
                    title = labels.first,
                    subtitle = labels.second,
                    leading = {
                        Icon(
                            if (pkg.endsWith("notes")) Icons.AutoMirrored.Outlined.Notes
                            else Icons.Outlined.Description,
                            null,
                            tint = NgColors.TextPrimary,
                        )
                    },
                    onClick = { runCatching { ctx.startActivity(launch) } },
                )
            }
        }
        ListRow(
            title = "Trash",
            subtitle = "Restore files deleted in the last 30 days",
            leading = { Icon(Icons.Outlined.DeleteOutline, null, tint = NgColors.TextPrimary) },
            onClick = onTrash,
        )
    }
}
