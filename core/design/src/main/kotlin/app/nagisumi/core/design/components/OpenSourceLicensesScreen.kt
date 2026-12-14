// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgSpace

/** A full licence or notices text that expands when its row is tapped. */
data class LicenseText(val title: String, val summary: String, val text: String)

/**
 * Reusable licences screen for every Nagisumi app: an intro, then one expandable row per
 * [LicenseText]. Apps load the texts from their own assets and pass them in, so this module
 * stays free of resource and asset paths.
 */
@Composable
fun OpenSourceLicensesScreen(
    title: String,
    intro: String,
    texts: List<LicenseText>,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val collapsed by listState.collapsedState()
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    GlassScreen(title = title, collapsed = collapsed, onBack = onBack) { contentModifier ->
        LazyColumn(
            modifier = contentModifier,
            state = listState,
            contentPadding = PaddingValues(bottom = bottom + NgSpace.xxl),
        ) {
            item { LargeTitle(title = title, subtitle = intro) }
            items(texts, key = { it.title }) { entry ->
                val open = expanded == entry.title
                SectionCard {
                    SettingsRow(
                        title = entry.title,
                        subtitle = entry.summary,
                        onClick = { expanded = if (open) null else entry.title },
                    )
                }
                if (open) {
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = NgColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = NgSpace.xl, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
