// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.ui

import android.content.Context
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.nagisumi.core.design.components.EmptyState
import app.nagisumi.core.design.components.FloatingNavReserve
import app.nagisumi.core.design.components.GlassPill
import app.nagisumi.core.design.components.GlassScreen
import app.nagisumi.core.design.components.GlassSheet
import app.nagisumi.core.design.components.LargeTitle
import app.nagisumi.core.design.components.NgSwitch
import app.nagisumi.core.design.components.RowDivider
import app.nagisumi.core.design.components.SectionCard
import app.nagisumi.core.design.components.SettingsRow
import app.nagisumi.core.design.components.collapsedState
import app.nagisumi.core.design.components.rememberHaptics
import app.nagisumi.core.design.theme.NagisumiTheme
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgSpace
import app.nagisumi.core.servers.R
import app.nagisumi.core.servers.accounts.AccountType
import app.nagisumi.core.servers.accounts.ConnectionReport
import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.accounts.SharedAccountsClient
import app.nagisumi.core.servers.remote.HttpException
import app.nagisumi.core.servers.remote.ProbeKind
import app.nagisumi.core.servers.remote.ServerProbe
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** App-owned operations; no suite app container or navigation is leaked into the shared UI. */
data class ServersCallbacks(
    val onSetSyncEnabled: (accountId: String, enabled: Boolean) -> Unit,
    val onSyncNow: suspend (accountId: String) -> String?,
    val onAddMusicSource: suspend (accountId: String) -> Unit,
    val onSignOut: suspend (accountId: String) -> Unit,
    val onTestConnection: suspend (ServerAccount) -> ConnectionReport,
    val onEnsureLocalNetwork: suspend (urls: List<String>) -> Boolean,
    val onResolveAddress: suspend (kind: ProbeKind, url: String) -> ServerProbe.Result,
    val onSaveAlternate: (accountId: String, address: String?, prefer: Boolean) -> Unit,
    /** Performs Login Flow v2, including opening the browser, and returns the saved account. */
    val onAddNextcloud: suspend (url: String) -> ServerAccount,
    val onAddMusicServer: suspend (
        type: AccountType,
        url: String,
        user: String,
        password: String,
    ) -> Unit,
)

/** Settings → Servers. SFTP/SMB remain in Files → Tools → Network storage. */
@Composable
fun ServersScreen(
    accounts: List<ServerAccount>,
    callbacks: ServersCallbacks,
    onBack: () -> Unit,
    onBrowseNextcloud: (String) -> Unit,
    musicServersReady: Boolean = true,
    musicDuplicatesContent: (@Composable (Modifier) -> Unit)? = null,
    /** Imports accounts shared by the launcher; returns the count, null if unavailable. */
    onImportShared: (suspend () -> Int?)? = null,
) {
    val visibleAccounts = accounts.filterNot { it.type.isNetworkStorage }
    val list = rememberLazyListState()
    val collapsed by list.collapsedState()
    var adding by rememberSaveable { mutableStateOf<AccountType?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val title = stringResource(R.string.servers_title)
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val sharedAvailable by produceState(false, onImportShared) {
        value = onImportShared != null && withContext(Dispatchers.IO) {
            SharedAccountsClient.isAvailable(context)
        }
    }

    GlassScreen(
        title = title,
        collapsed = collapsed,
        onBack = onBack,
        overlay = {
            GlassPill(
                stringResource(R.string.add_server),
                selected = true,
                icon = Icons.Outlined.Add,
                onClick = { choosing = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = NgSpace.xl),
            )
        },
    ) { mod ->
        LazyColumn(
            modifier = mod,
            state = list,
            contentPadding = PaddingValues(
                start = NgSpace.m,
                end = NgSpace.m,
                bottom = WindowInsets.navigationBars.asPaddingValues()
                    .calculateBottomPadding() + FloatingNavReserve,
            ),
            verticalArrangement = Arrangement.spacedBy(NgSpace.s),
        ) {
            item {
                LargeTitle(
                    title,
                    stringResource(R.string.servers_subtitle),
                    horizontalPadding = NgSpace.s,
                )
            }
            if (sharedAvailable && onImportShared != null) {
                item {
                    SectionCard {
                        SettingsRow(
                            title = stringResource(R.string.use_shared_servers),
                            subtitle = stringResource(R.string.use_shared_servers_subtitle),
                            icon = Icons.Outlined.CloudSync,
                            onClick = {
                                scope.launch {
                                    val count = onImportShared()
                                    val message = if (count == null || count == 0) {
                                        resources.getString(R.string.shared_servers_none)
                                    } else {
                                        resources.getString(
                                            R.string.shared_servers_imported,
                                            count,
                                        )
                                    }
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }
            }
            if (visibleAccounts.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Outlined.Dns,
                        stringResource(R.string.servers_empty_title),
                        stringResource(R.string.servers_empty_body),
                    )
                }
            }
            items(visibleAccounts, key = { it.id }) { a ->
                SectionCard {
                    SettingsRow(
                        title = a.displayName,
                        subtitle = accountSubtitle(a),
                        icon = if (a.type == AccountType.NEXTCLOUD) {
                            Icons.Outlined.Cloud
                        } else {
                            Icons.Outlined.LibraryMusic
                        },
                        onClick = { selected = a.id },
                    )
                }
            }
            musicDuplicatesContent?.let { content ->
                item { content(Modifier.padding(top = NgSpace.l)) }
            }
        }
    }

    if (choosing) {
        GlassSheet({ choosing = false }) { close ->
            SheetTitle(stringResource(R.string.add_server))
            AccountType.entries.filter {
                !it.isNetworkStorage && (it == AccountType.NEXTCLOUD || musicServersReady)
            }.forEach { t ->
                SettingsRow(
                    t.label,
                    subtitle = stringResource(
                        when (t) {
                            AccountType.NEXTCLOUD -> R.string.nextcloud_description
                            AccountType.SUBSONIC -> R.string.subsonic_description
                            AccountType.JELLYFIN -> R.string.jellyfin_description
                            else -> R.string.network_storage_description
                        },
                    ),
                    icon = if (t == AccountType.NEXTCLOUD) {
                        Icons.Outlined.Cloud
                    } else {
                        Icons.Outlined.LibraryMusic
                    },
                    onClick = {
                        adding = t
                        close()
                    },
                )
            }
        }
    }
    when (val type = adding) {
        AccountType.NEXTCLOUD -> AddNextcloudSheet(
            callbacks = callbacks,
            onDismiss = { adding = null },
        )
        null -> Unit
        else -> AddPasswordServerSheet(
            type = type,
            callbacks = callbacks,
            onDismiss = { adding = null },
        )
    }
    selected?.let { id ->
        visibleAccounts.firstOrNull { it.id == id }?.let { a ->
            AccountSheet(
                a = a,
                callbacks = callbacks,
                onBrowse = onBrowseNextcloud,
                onDismiss = { selected = null },
            )
        }
    }
}

@Composable
private fun accountSubtitle(a: ServerAccount): String {
    val base = "${a.type.label} · ${a.baseUrl.substringAfter("://")}"
    if (a.type != AccountType.NEXTCLOUD || !a.syncEnabled) return base
    val sync = when {
        a.lastSyncError != null -> stringResource(R.string.sync_error, a.lastSyncError)
        a.lastSyncAt > 0 -> stringResource(R.string.synced_relative, relativeTime(a.lastSyncAt))
        else -> stringResource(R.string.sync_on)
    }
    return "$base · $sync"
}

private fun relativeTime(time: Long): String = DateUtils.getRelativeTimeSpanString(
    time,
    System.currentTimeMillis(),
    DateUtils.MINUTE_IN_MILLIS,
).toString()

@Composable
private fun AccountSheet(
    a: ServerAccount,
    callbacks: ServersCallbacks,
    onBrowse: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var testing by rememberSaveable { mutableStateOf(false) }
    var editingAlt by rememberSaveable { mutableStateOf(false) }
    if (testing) {
        TestConnectionSheet(a, callbacks, onDismiss = { testing = false })
        return
    }
    if (editingAlt) {
        AlternateAddressSheet(a, callbacks, onDismiss = { editingAlt = false })
        return
    }
    GlassSheet(onDismiss) { close ->
        SheetTitle(a.displayName)
        Text(
            a.baseUrl,
            style = MaterialTheme.typography.bodySmall,
            color = NgColors.TextSecondary,
            modifier = Modifier.padding(bottom = NgSpace.m),
        )
        if (a.type == AccountType.NEXTCLOUD) {
            SettingsRow(
                stringResource(R.string.browse_files),
                subtitle = stringResource(R.string.browse_files_subtitle),
                icon = Icons.Outlined.FolderOpen,
                onClick = {
                    close()
                    onBrowse(a.id)
                },
            )
            RowDivider()
            SettingsRow(
                stringResource(R.string.sync_library),
                subtitle = stringResource(R.string.sync_library_subtitle),
                icon = Icons.Outlined.CloudSync,
                trailing = {
                    NgSwitch(a.syncEnabled) { enabled ->
                        haptics.tick()
                        callbacks.onSetSyncEnabled(a.id, enabled)
                    }
                },
            )
            RowDivider()
            SettingsRow(
                stringResource(R.string.sync_now),
                subtitle = a.lastSyncError?.let {
                    stringResource(R.string.sync_last_failed, it)
                } ?: if (a.lastSyncAt > 0) {
                    stringResource(R.string.sync_last_success, relativeTime(a.lastSyncAt))
                } else {
                    stringResource(R.string.sync_never)
                },
                icon = Icons.Outlined.Refresh,
                enabled = a.syncEnabled,
                onClick = {
                    scope.launch {
                        val error = callbacks.onSyncNow(a.id)
                        val message = error?.let { resources.getString(R.string.sync_failed, it) }
                            ?: resources.getString(R.string.synced)
                        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        } else {
            SettingsRow(
                stringResource(R.string.add_music_library),
                subtitle = stringResource(R.string.add_music_library_subtitle),
                icon = Icons.Outlined.LibraryMusic,
                onClick = {
                    scope.launch { callbacks.onAddMusicSource(a.id) }
                    Toast.makeText(
                        ctx,
                        R.string.indexing_music,
                        Toast.LENGTH_SHORT,
                    ).show()
                    close()
                },
            )
        }
        if (a.type.hasConnectionTest) {
            RowDivider()
            SettingsRow(
                stringResource(R.string.test_connection),
                subtitle = stringResource(R.string.test_connection_subtitle),
                icon = Icons.Outlined.NetworkCheck,
                onClick = { testing = true },
            )
            RowDivider()
            SettingsRow(
                stringResource(R.string.alternate_address),
                subtitle = a.altUrl?.let {
                    stringResource(
                        R.string.alternate_address_active,
                        it.substringAfter("://"),
                    )
                } ?: stringResource(R.string.alternate_address_subtitle),
                icon = Icons.AutoMirrored.Outlined.AltRoute,
                onClick = { editingAlt = true },
            )
        }
        RowDivider()
        SettingsRow(
            stringResource(R.string.sign_out),
            subtitle = stringResource(R.string.sign_out_subtitle),
            icon = Icons.AutoMirrored.Outlined.Logout,
            onClick = { confirm = true },
        )
        if (confirm) {
            ConfirmDialog(
                title = stringResource(R.string.sign_out_confirm_title, a.displayName),
                body = stringResource(R.string.sign_out_confirm_body),
                confirm = stringResource(R.string.sign_out),
                onConfirm = {
                    scope.launch { callbacks.onSignOut(a.id) }
                    close()
                },
                onDismiss = { confirm = false },
                destructive = true,
            )
        }
    }
}

@Composable
private fun AddNextcloudSheet(
    callbacks: ServersCallbacks,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    GlassSheet({
        job?.cancel()
        onDismiss()
    }) { close ->
        SheetTitle(AccountType.NEXTCLOUD.label)
        Text(
            stringResource(R.string.nextcloud_signin_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = NgColors.TextSecondary,
        )
        Spacer(Modifier.height(NgSpace.m))
        OutlinedTextField(
            url,
            { url = it; error = null },
            label = { Text(stringResource(R.string.server_address)) },
            placeholder = { Text(stringResource(R.string.server_address_placeholder)) },
            singleLine = true,
            isError = error != null,
            supportingText = { error?.let { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
            enabled = !waiting,
        )
        Spacer(Modifier.height(NgSpace.m))
        if (waiting) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    color = NgColors.TextPrimary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.padding(NgSpace.s))
                Text(
                    stringResource(R.string.waiting_for_browser),
                    color = NgColors.TextSecondary,
                )
            }
        } else {
            Button(
                onClick = {
                    waiting = true
                    job = scope.launch {
                        try {
                            val account = callbacks.onAddNextcloud(url.trim())
                            Toast.makeText(
                                ctx,
                                resources.getString(R.string.signed_in_as, account.displayName),
                                Toast.LENGTH_SHORT,
                            ).show()
                            close()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = connectionError(ctx, e)
                            waiting = false
                        }
                    }
                },
                enabled = url.isNotBlank(),
                colors = primaryButtonColors(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(stringResource(R.string.sign_in_browser))
            }
        }
    }
}

private fun connectionError(ctx: Context, e: Exception): String = when (e) {
    is UnknownHostException -> ctx.getString(R.string.server_not_found)
    is HttpException -> e.message ?: ctx.getString(R.string.couldnt_connect)
    is IOException -> e.message ?: ctx.getString(R.string.couldnt_connect)
    else -> ctx.getString(R.string.couldnt_connect_reason, e.javaClass.simpleName)
}

/** Username/password sign-in for Subsonic and Jellyfin. */
@Composable
private fun AddPasswordServerSheet(
    type: AccountType,
    callbacks: ServersCallbacks,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    GlassSheet(onDismiss) { close ->
        SheetTitle(type.label)
        Text(
            stringResource(
                if (type == AccountType.SUBSONIC) {
                    R.string.subsonic_signin_explanation
                } else {
                    R.string.jellyfin_signin_explanation
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = NgColors.TextSecondary,
        )
        Spacer(Modifier.height(NgSpace.m))
        OutlinedTextField(
            url,
            { url = it; error = null },
            label = { Text(stringResource(R.string.server_address)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        OutlinedTextField(
            user,
            { user = it; error = null },
            label = { Text(stringResource(R.string.username)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        OutlinedTextField(
            pass,
            { pass = it; error = null },
            label = { Text(stringResource(R.string.password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = error != null,
            supportingText = { error?.let { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        Spacer(Modifier.height(NgSpace.m))
        Button(
            onClick = {
                busy = true
                scope.launch {
                    val result = runCatching {
                        callbacks.onAddMusicServer(type, url.trim(), user.trim(), pass)
                    }
                    busy = false
                    result.onSuccess {
                        Toast.makeText(
                            ctx,
                            R.string.connected_indexing_music,
                            Toast.LENGTH_SHORT,
                        ).show()
                        close()
                    }
                    result.onFailure { e ->
                        error = when (e) {
                            is UnknownHostException -> resources.getString(R.string.server_not_found)
                            is HttpException -> e.message
                            else -> e.message ?: e.javaClass.simpleName
                        }
                    }
                }
            },
            enabled = !busy && url.isNotBlank() && user.isNotBlank() && pass.isNotEmpty(),
            colors = primaryButtonColors(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                stringResource(
                    if (busy) R.string.connecting else R.string.connect,
                ),
            )
        }
    }
}

@Composable
internal fun primaryButtonColors() = ButtonDefaults.buttonColors(
    containerColor = NgColors.Accent,
    contentColor = NgColors.OnAccent,
)

@Composable
internal fun SheetTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        color = NgColors.TextPrimary,
        modifier = Modifier.padding(bottom = NgSpace.l),
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (destructive) NgColors.Danger else NgColors.Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.not_now))
            }
        },
    )
}

@Preview
@Composable
private fun ServersScreenPreview() {
    val account = ServerAccount(
        type = AccountType.NEXTCLOUD,
        baseUrl = stringResource(R.string.preview_server_url),
        loginName = stringResource(R.string.preview_server_name),
    )
    val callbacks = ServersCallbacks(
        onSetSyncEnabled = { _, _ -> },
        onSyncNow = { null },
        onAddMusicSource = {},
        onSignOut = {},
        onTestConnection = { ConnectionReport(emptyList(), null, true) },
        onEnsureLocalNetwork = { true },
        onResolveAddress = { _, url ->
            ServerProbe.Result(url, false, false, null, emptyList(), null, null)
        },
        onSaveAlternate = { _, _, _ -> },
        onAddNextcloud = { account },
        onAddMusicServer = { _, _, _, _ -> },
    )
    NagisumiTheme {
        ServersScreen(
            accounts = listOf(account),
            callbacks = callbacks,
            onBack = {},
            onBrowseNextcloud = {},
        )
    }
}
