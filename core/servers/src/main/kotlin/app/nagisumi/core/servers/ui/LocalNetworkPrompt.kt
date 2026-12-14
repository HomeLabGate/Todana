// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.servers.R
import app.nagisumi.core.servers.remote.LocalNetwork
import app.nagisumi.core.servers.remote.LocalNetworkAccess

private var checkedSavedServers = false

/**
 * Hosts Android 17's local-network permission prompt once at the app root. Also checks saved
 * server addresses once per launch so existing LAN servers keep working after an update or reset.
 */
@Composable
fun LocalNetworkPrompt(
    access: LocalNetworkAccess,
    savedServerUrls: List<String>,
) {
    val ctx = LocalContext.current
    val pending by access.pending.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf<String?>(null) }

    DisposableEffect(access) {
        access.uiAttached++
        onDispose { access.uiAttached-- }
    }
    LaunchedEffect(access, savedServerUrls) {
        if (checkedSavedServers || savedServerUrls.isEmpty()) return@LaunchedEffect
        checkedSavedServers = true
        access.ensure(*savedServerUrls.toTypedArray(), userAction = false)
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { ok ->
        val request = access.pending.value
            ?: return@rememberLauncherForActivityResult
        if (!ok) denied = request.host
        request.result.complete(ok)
    }

    val request = pending
    if (request != null && !request.result.isCompleted) {
        var asked by remember(request) { mutableStateOf(false) }
        if (!asked) {
            AlertDialog(
                onDismissRequest = { request.result.complete(false) },
                containerColor = NgColors.SurfaceHigh,
                shape = NgRadius.Large,
                title = { Text(stringResource(R.string.allow_local_network)) },
                text = {
                    Text(
                        stringResource(R.string.local_network_explanation, request.host),
                        color = NgColors.TextSecondary,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            asked = true
                            launcher.launch(LocalNetwork.PERMISSION)
                        },
                    ) {
                        Text(stringResource(R.string.continue_action), color = NgColors.Accent)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            denied = request.host
                            request.result.complete(false)
                        },
                    ) {
                        Text(stringResource(R.string.not_now), color = NgColors.TextSecondary)
                    }
                },
            )
        }
    }

    denied?.let { host ->
        AlertDialog(
            onDismissRequest = { denied = null },
            containerColor = NgColors.SurfaceHigh,
            shape = NgRadius.Large,
            title = { Text(stringResource(R.string.local_network_off)) },
            text = {
                Text(
                    stringResource(R.string.local_network_denied_explanation, host),
                    color = NgColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        denied = null
                        runCatching {
                            val uri = Uri.fromParts("package", ctx.packageName, null)
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.open_settings), color = NgColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { denied = null }) {
                    Text(stringResource(R.string.ok), color = NgColors.TextSecondary)
                }
            },
        )
    }
}
