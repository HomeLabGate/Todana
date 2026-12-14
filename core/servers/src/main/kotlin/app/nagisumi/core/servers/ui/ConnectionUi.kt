// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.nagisumi.core.design.components.GlassSheet
import app.nagisumi.core.design.components.NgSwitch
import app.nagisumi.core.design.components.RowDivider
import app.nagisumi.core.design.components.SectionCard
import app.nagisumi.core.design.components.SettingsRow
import app.nagisumi.core.design.theme.NagisumiTheme
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgSpace
import app.nagisumi.core.servers.R
import app.nagisumi.core.servers.accounts.AccountType
import app.nagisumi.core.servers.accounts.ConnectionReport
import app.nagisumi.core.servers.accounts.ReportLine
import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.accounts.ServerManager
import app.nagisumi.core.servers.remote.LocalNetwork
import app.nagisumi.core.servers.remote.ServerProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Checks each address, redirects and sign-in, with the result in plain words. */
@Composable
fun TestConnectionSheet(
    a: ServerAccount,
    callbacks: ServersCallbacks,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    var report by remember { mutableStateOf<ConnectionReport?>(null) }
    var run by remember { mutableStateOf(0) }
    val failed = stringResource(R.string.test_failed)
    val permissionOff = stringResource(R.string.local_network_off)
    LaunchedEffect(a.id, run) {
        report = null
        val allowed = callbacks.onEnsureLocalNetwork(listOfNotNull(a.baseUrl, a.altUrl))
        val result = runCatching { callbacks.onTestConnection(a) }.getOrElse {
            if (it is CancellationException) throw it
            ConnectionReport(
                listOf(ReportLine(false, failed, it.javaClass.simpleName)),
                null,
                false,
            )
        }
        // Android 17 rejects LAN sockets without the local-network runtime permission.
        report = if (allowed) {
            result
        } else {
            result.copy(
                lines = listOf(
                    ReportLine(false, permissionOff, LocalNetwork.DENIED_MESSAGE),
                ) + result.lines,
                allGood = false,
            )
        }
    }
    GlassSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.test_connection))
        Text(
            a.displayName + " · " + a.type.label,
            style = MaterialTheme.typography.bodySmall,
            color = NgColors.TextSecondary,
        )
        Spacer(Modifier.height(NgSpace.m))
        val r = report
        if (r == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    color = NgColors.TextPrimary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.padding(NgSpace.s))
                Text(
                    stringResource(R.string.checking_addresses),
                    color = NgColors.TextSecondary,
                )
            }
        } else {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NgSpace.m),
            ) {
                r.lines.forEach { line ->
                    Row {
                        Icon(
                            when (line.ok) {
                                true -> Icons.Outlined.CheckCircle
                                false -> Icons.Outlined.ErrorOutline
                                null -> Icons.Outlined.Info
                            },
                            null,
                            tint = when (line.ok) {
                                true -> NgColors.Accent
                                false -> NgColors.Like
                                null -> NgColors.TextTertiary
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.padding(NgSpace.xs))
                        Column {
                            Text(
                                line.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NgColors.TextPrimary,
                            )
                            Text(
                                line.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = NgColors.TextSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(NgSpace.l))
            r.suggestedAddress?.let { suggested ->
                Button(
                    onClick = {
                        callbacks.onSaveAlternate(a.id, suggested, true)
                        Toast.makeText(
                            ctx,
                            resources.getString(
                                R.string.saved_alternate_using_first,
                                suggested.substringAfter("://"),
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                        close()
                    },
                    colors = primaryButtonColors(),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.use_address,
                            suggested.substringAfter("://"),
                        ),
                    )
                }
                Spacer(Modifier.height(NgSpace.s))
            }
            OutlinedButton(
                onClick = { run++ },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(R.string.test_again), color = NgColors.TextPrimary)
            }
        }
    }
}

/** Optional LAN/VPN address; requests switch between the two automatically. */
@Composable
fun AlternateAddressSheet(
    a: ServerAccount,
    callbacks: ServersCallbacks,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(a.altUrl.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    GlassSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.alternate_address))
        Text(
            stringResource(R.string.alternate_address_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = NgColors.TextSecondary,
        )
        Spacer(Modifier.height(NgSpace.m))
        OutlinedTextField(
            url,
            { url = it; error = null },
            label = { Text(stringResource(R.string.alternate_address)) },
            placeholder = { Text(stringResource(R.string.alternate_address_placeholder)) },
            singleLine = true,
            isError = error != null,
            supportingText = { error?.let { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        Spacer(Modifier.height(NgSpace.m))
        Button(
            onClick = {
                val kind = ServerManager.probeKind(a.type) ?: return@Button
                busy = true
                scope.launch {
                    if (!callbacks.onEnsureLocalNetwork(listOf(url))) {
                        busy = false
                        error = LocalNetwork.DENIED_MESSAGE
                        return@launch
                    }
                    val probe = callbacks.onResolveAddress(kind, url)
                    busy = false
                    if (!probe.recognised) {
                        error = probe.problem ?: resources.getString(R.string.not_reachable)
                        // It may only work on the other network, so saving is still allowed.
                        return@launch
                    }
                    callbacks.onSaveAlternate(a.id, probe.canonical ?: probe.address, false)
                    Toast.makeText(
                        ctx,
                        R.string.alternate_saved,
                        Toast.LENGTH_SHORT,
                    ).show()
                    close()
                }
            },
            enabled = !busy && url.isNotBlank(),
            colors = primaryButtonColors(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(stringResource(if (busy) R.string.checking else R.string.check_and_save))
        }
        if (error != null) {
            Spacer(Modifier.height(NgSpace.s))
            OutlinedButton(
                onClick = {
                    callbacks.onSaveAlternate(a.id, url, false)
                    close()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(R.string.save_anyway), color = NgColors.TextPrimary)
            }
        }
        if (a.altUrl != null) {
            Spacer(Modifier.height(NgSpace.s))
            OutlinedButton(
                onClick = {
                    callbacks.onSaveAlternate(a.id, null, false)
                    close()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(R.string.remove_alternate), color = NgColors.TextPrimary)
            }
        }
    }
}

data class MusicDuplicateStats(
    val mergedSongs: Int = 0,
    val hiddenCopies: Int = 0,
)

data class MusicSourceChoice(
    val id: Long,
    val displayName: String,
    val audioCount: Int,
)

/**
 * Music duplicate preference and preferred source order. View-level only; no files are changed.
 * The owning app supplies state from its media library, keeping this module free of Room media
 * types.
 */
@Composable
fun MusicDuplicatesCard(
    stats: MusicDuplicateStats,
    sources: List<MusicSourceChoice>,
    hideDuplicates: Boolean,
    preferredSourceIds: List<Long>,
    onHideDuplicatesChanged: (Boolean) -> Unit,
    onSourceOrderChanged: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val music = sources.filter { it.audioCount > 0 }
    val ordered = preferredSourceIds.mapNotNull { id ->
        music.firstOrNull { it.id == id }
    } + music.filter { it.id !in preferredSourceIds }

    fun move(from: Int, to: Int) {
        val ids = ordered.map { it.id }.toMutableList()
        java.util.Collections.swap(ids, from, to)
        onSourceOrderChanged(ids)
    }

    SectionCard(modifier, title = stringResource(R.string.music_from_several_sources)) {
        SettingsRow(
            stringResource(R.string.hide_music_duplicates),
            subtitle = when {
                stats.mergedSongs == 0 -> stringResource(R.string.duplicates_none)
                hideDuplicates -> stringResource(
                    R.string.duplicates_hidden,
                    stats.mergedSongs,
                    stats.hiddenCopies,
                )
                else -> stringResource(R.string.duplicates_available, stats.mergedSongs)
            },
            icon = Icons.Outlined.LayersClear,
            onClick = { onHideDuplicatesChanged(!hideDuplicates) },
            trailing = {
                NgSwitch(hideDuplicates) { onHideDuplicatesChanged(it) }
            },
        )
        if (hideDuplicates && ordered.size > 1) {
            RowDivider()
            Text(
                stringResource(R.string.preferred_music_source),
                style = MaterialTheme.typography.bodySmall,
                color = NgColors.TextSecondary,
                modifier = Modifier.padding(start = 54.dp, end = NgSpace.l, top = NgSpace.s),
            )
            ordered.forEachIndexed { i, source ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 54.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${i + 1}. ${source.displayName.removePrefix("♫ ")}",
                        color = NgColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${source.audioCount}",
                        color = NgColors.TextTertiary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    IconButton(onClick = { move(i, i - 1) }, enabled = i > 0) {
                        Icon(
                            Icons.Outlined.ArrowUpward,
                            stringResource(R.string.prefer_source, source.displayName),
                            tint = if (i > 0) NgColors.TextPrimary else NgColors.TextTertiary,
                        )
                    }
                    IconButton(
                        onClick = { move(i, i + 1) },
                        enabled = i < ordered.lastIndex,
                    ) {
                        Icon(
                            Icons.Outlined.ArrowDownward,
                            stringResource(R.string.prefer_less),
                            tint = if (i < ordered.lastIndex) {
                                NgColors.TextPrimary
                            } else {
                                NgColors.TextTertiary
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Address help shown before a new server is added. */
internal fun probeError(p: ServerProbe.Result): String? = if (p.reachable) null else p.problem

internal val AccountType.hasConnectionTest: Boolean
    get() = this == AccountType.NEXTCLOUD ||
        this == AccountType.SUBSONIC || this == AccountType.JELLYFIN

@Preview
@Composable
private fun MusicDuplicatesPreview() {
    NagisumiTheme {
        MusicDuplicatesCard(
            stats = MusicDuplicateStats(12, 8),
            sources = listOf(
                MusicSourceChoice(1, "Nextcloud", 120),
                MusicSourceChoice(2, "Jellyfin", 98),
            ),
            hideDuplicates = true,
            preferredSourceIds = listOf(1L, 2L),
            onHideDuplicatesChanged = {},
            onSourceOrderChanged = {},
        )
    }
}
