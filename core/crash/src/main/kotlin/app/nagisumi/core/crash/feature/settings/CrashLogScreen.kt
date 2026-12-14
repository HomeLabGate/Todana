// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.crash.feature.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import app.nagisumi.core.crash.CrashEntry
import app.nagisumi.core.crash.CrashLogStore
import app.nagisumi.core.crash.R
import app.nagisumi.core.design.components.GlassPill
import app.nagisumi.core.design.components.GlassScreen
import app.nagisumi.core.design.components.LargeTitle
import app.nagisumi.core.design.components.RowDivider
import app.nagisumi.core.design.components.SectionCard
import app.nagisumi.core.design.components.SettingsRow
import app.nagisumi.core.design.components.chromeGlass
import app.nagisumi.core.design.components.collapsedState
import app.nagisumi.core.design.components.rememberHaptics
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.design.theme.NgSpace
import app.nagisumi.core.design.theme.NgType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val EXPORT_FILE_NAME = "nagisumi-crash-log.txt"

/** Settings → About → Crash log. Local-only crash viewer with system share sheet export. */
@Composable
fun CrashLogScreen(store: CrashLogStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val list = rememberLazyListState()
    val collapsed by list.collapsedState()

    var entries by remember { mutableStateOf<List<CrashEntry>>(emptyList()) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var expandedBody by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    val shareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        scope.launch(Dispatchers.IO) { File(context.cacheDir, EXPORT_FILE_NAME).delete() }
    }

    LaunchedEffect(store) {
        entries = withContext(Dispatchers.IO) { store.listEntries() }
    }
    LaunchedEffect(expandedId) {
        expandedBody = expandedId?.let { id ->
            withContext(Dispatchers.IO) { store.readEntry(id).orEmpty() }
        }.orEmpty()
    }

    val shareChooserTitle = stringResource(R.string.crash_log_share_chooser)
    val shareSubject = stringResource(R.string.crash_log_share_subject)
    val shareFailedText = stringResource(R.string.crash_log_share_failed)

    GlassScreen(
        title = stringResource(R.string.crash_log_title),
        collapsed = collapsed,
        onBack = onBack,
    ) { contentModifier ->
        LazyColumn(
            modifier = contentModifier,
            state = list,
            contentPadding = PaddingValues(
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                    NgSpace.xxl + NgSpace.l,
            ),
        ) {
            item {
                LargeTitle(
                    stringResource(R.string.crash_log_title),
                    stringResource(R.string.crash_log_intro),
                )
            }
            item {
                SectionCard(title = stringResource(R.string.crash_log_actions_section)) {
                    SettingsRow(
                        title = stringResource(R.string.crash_log_share_button),
                        subtitle = stringResource(
                            if (entries.isEmpty()) {
                                R.string.crash_log_share_empty_subtitle
                            } else {
                                R.string.crash_log_share_subtitle
                            },
                        ),
                        icon = Icons.Outlined.Share,
                        enabled = entries.isNotEmpty(),
                        onClick = {
                            haptics.tick()
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    store.exportToFile(File(context.cacheDir, EXPORT_FILE_NAME))
                                }
                                val succeeded = file != null && runCatching {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.files",
                                        file,
                                    )
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    shareLauncher.launch(
                                        Intent.createChooser(send, shareChooserTitle),
                                    )
                                }.isSuccess
                                if (!succeeded) {
                                    withContext(Dispatchers.IO) { file?.delete() }
                                    Toast.makeText(
                                        context,
                                        shareFailedText,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.crash_log_clear_button),
                        subtitle = stringResource(R.string.crash_log_clear_subtitle),
                        icon = Icons.Outlined.DeleteOutline,
                        enabled = entries.isNotEmpty(),
                        onClick = { confirmClear = true },
                    )
                }
            }
            if (entries.isEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.crash_log_entries_section)) {
                        SettingsRow(
                            title = stringResource(R.string.crash_log_empty_title),
                            subtitle = stringResource(R.string.crash_log_empty_subtitle),
                            icon = Icons.Outlined.BugReport,
                        )
                    }
                }
            } else {
                item {
                    BasicText(
                        text = stringResource(R.string.crash_log_entries_section)
                            .uppercase(locale),
                        style = NgType.label.copy(color = NgColors.TextTertiary),
                        modifier = Modifier.padding(
                            start = NgSpace.xl,
                            top = NgSpace.l,
                            bottom = NgSpace.s,
                        ),
                    )
                }
                items(entries, key = { it.id }) { entry ->
                    val expanded = expandedId == entry.id
                    SectionCard {
                        SettingsRow(
                            title = entry.headline,
                            subtitle = CrashLogStore.formatUtc(entry.timestampMillis),
                            icon = Icons.Outlined.BugReport,
                            onClick = {
                                haptics.tick()
                                expandedId = if (expanded) null else entry.id
                            },
                        )
                        if (expanded && expandedBody.isNotEmpty()) {
                            RowDivider()
                            SelectionContainer {
                                BasicText(
                                    text = expandedBody,
                                    style = NgType.body.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = NgColors.TextSecondary,
                                    ),
                                    modifier = Modifier.padding(
                                        horizontal = NgSpace.l,
                                        vertical = NgSpace.m,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.crash_log_clear_confirm_title),
            body = stringResource(R.string.crash_log_clear_confirm_body),
            confirmLabel = stringResource(R.string.crash_log_clear_confirm_action),
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        store.clear()
                        File(context.cacheDir, EXPORT_FILE_NAME).delete()
                    }
                    expandedId = null
                    expandedBody = ""
                    entries = emptyList()
                }
            },
            onDismiss = { confirmClear = false },
            destructive = true,
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .chromeGlass(NgRadius.Large)
                .padding(NgSpace.xl),
            verticalArrangement = Arrangement.spacedBy(NgSpace.l),
        ) {
            BasicText(
                text = title,
                style = NgType.title.copy(color = NgColors.TextPrimary),
            )
            BasicText(
                text = body,
                style = NgType.body.copy(color = NgColors.TextSecondary),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(NgSpace.s)) {
                GlassPill(
                    text = stringResource(R.string.crash_log_clear_cancel),
                    selected = false,
                    onClick = onDismiss,
                )
                GlassPill(
                    text = confirmLabel,
                    selected = destructive,
                    onClick = {
                        onConfirm()
                        onDismiss()
                    },
                )
            }
        }
    }
}
