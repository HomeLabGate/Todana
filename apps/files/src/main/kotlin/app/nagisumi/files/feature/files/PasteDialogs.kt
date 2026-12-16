// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.nagisumi.core.design.theme.NgSpace
import app.nagisumi.core.design.theme.NgType
import app.nagisumi.core.files.PasteChoice
import app.nagisumi.core.files.PasteItemResult
import app.nagisumi.core.files.PastePlan
import app.nagisumi.core.files.PasteStatus
import app.nagisumi.files.R

@Composable
internal fun PasteReviewDialog(
    plan: PastePlan,
    choices: Map<String, PasteChoice>,
    onChoice: (String, PasteChoice) -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clashes = plan.items.filter { it.hasClash }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_review_paste)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NgSpace.s)) {
                Text(stringResource(R.string.files_review_destination, plan.items.size, plan.target.name))
                if (clashes.isEmpty()) Text(stringResource(R.string.files_no_name_conflicts))
                LazyColumn(Modifier.heightIn(max = NgSpace.xxl * 8)) {
                    items(clashes, key = { it.source.key }) { item ->
                        Text(item.source.name, style = NgType.title)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(NgSpace.xs)) {
                            val actions = if (item.canReplace) PasteChoice.entries
                                else listOf(PasteChoice.KEEP_BOTH, PasteChoice.SKIP)
                            actions.forEach { option ->
                                val title = when (option) {
                                    PasteChoice.KEEP_BOTH -> R.string.files_keep_both
                                    PasteChoice.SKIP -> R.string.files_skip
                                    PasteChoice.REPLACE -> R.string.files_replace
                                }
                                FilterChip(
                                    selected = (choices[item.source.key] ?: PasteChoice.KEEP_BOTH) ==
                                        option,
                                    onClick = { onChoice(item.source.key, option) },
                                    label = { Text(stringResource(title)) },
                                )
                            }
                        }
                        if (!item.canReplace) {
                            Text(
                                stringResource(R.string.files_replace_not_supported),
                                style = NgType.caption,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onContinue) { Text(stringResource(R.string.files_continue_paste)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
internal fun PasteResultsDialog(
    results: List<PasteItemResult>,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_paste_results)) },
        text = {
            LazyColumn(
                Modifier.heightIn(max = NgSpace.xxl * 9),
                verticalArrangement = Arrangement.spacedBy(NgSpace.s),
            ) {
                items(results, key = { it.item.source.key }) { outcome ->
                    Text(outcome.item.source.name, style = NgType.title)
                    val label = when (outcome.status) {
                        PasteStatus.COPIED -> R.string.files_paste_copied
                        PasteStatus.MOVED -> R.string.files_paste_moved
                        PasteStatus.SOURCE_RETAINED -> R.string.files_paste_source_retained
                        PasteStatus.SKIPPED -> R.string.files_paste_skipped
                        PasteStatus.FAILED -> R.string.files_paste_failed
                        PasteStatus.NOT_STARTED -> R.string.files_paste_not_started
                    }
                    Text(stringResource(label), style = NgType.caption)
                }
            }
        },
        confirmButton = {
            if (results.any(PasteItemResult::canRetry)) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.files_retry_failed)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
            }
        },
        dismissButton = {
            if (results.any(PasteItemResult::canRetry)) {
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    )
}
