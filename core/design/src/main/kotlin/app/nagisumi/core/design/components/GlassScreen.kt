// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.nagisumi.core.design.R
import app.nagisumi.core.design.theme.NagisumiTheme
import app.nagisumi.core.design.theme.NgColors
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Standard non-feed screen: scrolling content that feeds the frosted glass, a One UI large title
 * (rendered by the content as its first item) and a compact bar that appears when it scrolls away.
 */
@Composable
fun GlassScreen(
    title: String,
    collapsed: Boolean,
    onBack: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    val provided = LocalHazeState.current
    val own = rememberHazeState()
    val haze = provided ?: own
    CompositionLocalProvider(LocalHazeState provides haze) {
        Box(
            Modifier
                .fillMaxSize()
                .background(NgColors.Background),
        ) {
            content(Modifier.fillMaxSize().hazeSource(haze))
            CollapsingTopBar(title, collapsed, onBack) {
                actions()
                if (onBack == null) {
                    onSettings?.let { SettingsButton(it) }
                }
            }
            overlay()
        }
    }
}

@Composable
fun LazyListState.collapsedState(): State<Boolean> =
    remember(this) {
        derivedStateOf { firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 220 }
    }

@Composable
fun LazyGridState.collapsedState(): State<Boolean> =
    remember(this) {
        derivedStateOf { firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 220 }
    }

/** Gear in the top bar of every main tab: Settings, servers and accounts live behind it. */
@Composable
fun SettingsButton(onClick: () -> Unit) = GlassIconButton(
    icon = Icons.Outlined.Settings,
    contentDescription = stringResource(R.string.settings_and_servers),
    onClick = onClick,
    size = 40.dp,
    hazeState = LocalHazeState.current,
)

@Preview
@Composable
private fun GlassScreenPreview() {
    NagisumiTheme {
        GlassScreen(
            title = stringResource(R.string.settings_and_servers),
            collapsed = true,
            onSettings = {},
        ) { modifier ->
            Box(modifier.background(NgColors.Background))
        }
    }
}
