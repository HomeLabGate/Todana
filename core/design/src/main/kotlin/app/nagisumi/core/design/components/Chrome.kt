// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.nagisumi.core.design.R
import app.nagisumi.core.design.theme.NagisumiTheme
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgMotion
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.design.theme.NgSpace

/** Height reserved at the bottom of scrolling screens for the floating nav pill. */
val FloatingNavReserve: Dp = 96.dp

data class NavItem(val key: String, val label: String, val icon: ImageVector)

/** Detached, pill-shaped frosted-glass bottom navigation with a springy selection bubble. */
@Composable
fun FloatingGlassNav(
    items: List<NavItem>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    BoxWithConstraints(
        modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = NgSpace.xl, vertical = NgSpace.m)
            .fillMaxWidth()
            // Fixed height: the children use fillMaxHeight, so a min-only
            // height let the bar grow to the whole screen (a giant pill over
            // Feed and Music on device).
            .height(64.dp)
            .chromeGlass(NgRadius.Pill),
    ) {
        val itemWidth = maxWidth / items.size
        val index = items.indexOfFirst { it.key == selected }.coerceAtLeast(0)
        val bubbleX by animateDpAsState(
            targetValue = itemWidth * index,
            animationSpec = NgMotion.springOrFade(NgMotion.rememberReduced()),
            label = "bubble",
        )
        Box(
            Modifier
                .offset { IntOffset(bubbleX.roundToPx(), 0) }
                .width(itemWidth)
                .fillMaxHeight()
                .padding(6.dp)
                .clip(NgRadius.Pill)
                .background(NgColors.ChromeHighlight),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            items.forEach { item ->
                val isSel = item.key == selected
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .width(itemWidth)
                        .fillMaxHeight()
                        .pressable(interaction, 0.92f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = item.label
                            role = Role.Tab
                            this.selected = isSel
                        }
                        .clickable(interaction, indication = null) {
                            if (!isSel) haptics.tick()
                            onSelect(item.key)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (isSel) NgColors.TextPrimary else NgColors.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) NgColors.TextPrimary else NgColors.TextSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** One UI-style large title shown as the first item of a scrolling screen. */
@Composable
fun LargeTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = NgSpace.screenH,
) {
    Column(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 72.dp,
                bottom = NgSpace.xl,
            ),
    ) {
        Text(title, style = MaterialTheme.typography.displaySmall, color = NgColors.TextPrimary)
        if (subtitle != null) {
            Spacer(Modifier.height(NgSpace.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = NgColors.TextSecondary,
            )
        }
    }
}

/**
 * Compact top bar that fades in (frosted) once the large title has scrolled away.
 * Actions are always visible; the back arrow shows when [onBack] is set.
 */
@Composable
fun CollapsingTopBar(
    title: String,
    collapsed: Boolean,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val haze = LocalHazeState.current
    Box(Modifier.fillMaxWidth()) {
        AnimatedVisibility(collapsed, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .glass(
                        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                        hazeState = haze,
                        elevation = 0.dp,
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .height(56.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(56.dp)
                .padding(horizontal = NgSpace.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    onClick = onBack,
                    size = 40.dp,
                    hazeState = haze,
                )
                Spacer(Modifier.width(NgSpace.m))
            }
            AnimatedVisibility(
                visible = collapsed,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NgColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!collapsed) Spacer(Modifier.weight(1f))
            Row(
                horizontalArrangement = Arrangement.spacedBy(NgSpace.s),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** One UI grouped-list card. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.padding(horizontal = NgSpace.l, vertical = NgSpace.s)) {
        if (title != null) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = NgColors.TextTertiary,
                modifier = Modifier.padding(start = NgSpace.l, bottom = NgSpace.s),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(NgRadius.Large)
                .background(NgColors.Surface),
            content = content,
        )
    }
}

@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = NgSpace.l, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) NgColors.TextPrimary else NgColors.TextTertiary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(NgSpace.l))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) NgColors.TextPrimary else NgColors.TextTertiary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NgColors.TextSecondary,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(NgSpace.m))
            trailing()
        }
    }
}

@Composable
fun RowDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = 54.dp),
    thickness = 0.5.dp,
    color = NgColors.Divider,
)

/** Small glass pill (segmented control item / chip). */
@Composable
fun GlassPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressable(interaction, 0.94f)
            .clip(NgRadius.Pill)
            .background(if (selected) NgColors.Accent else NgColors.GlassFill)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) NgColors.OnAccent else NgColors.TextPrimary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) NgColors.OnAccent else NgColors.TextPrimary,
        )
    }
}

/** Calm empty state. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(NgSpace.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = NgColors.TextTertiary, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(NgSpace.l))
        Text(title, style = MaterialTheme.typography.titleLarge, color = NgColors.TextPrimary)
        Spacer(Modifier.height(NgSpace.s))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = NgColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(NgSpace.xl))
            action()
        }
    }
}

/** Monochrome switch used across settings screens. */
@Composable
fun NgSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Switch(
    checked = checked,
    onCheckedChange = onChange,
    enabled = enabled,
    colors = SwitchDefaults.colors(
        checkedThumbColor = NgColors.OnAccent,
        checkedTrackColor = NgColors.Accent,
        uncheckedThumbColor = NgColors.TextSecondary,
        uncheckedTrackColor = NgColors.SurfaceHigh,
        uncheckedBorderColor = NgColors.Divider,
    ),
)

/** Compact segmented control on the fixed chrome surface. */
@Composable
fun SegmentedToggle(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.chromeGlass(NgRadius.Pill, elevation = 0.dp).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) NgColors.OnAccent else NgColors.TextSecondary,
                modifier = Modifier
                    .clip(NgRadius.Pill)
                    .background(if (on) NgColors.Accent else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Preview
@Composable
private fun FloatingGlassNavPreview() {
    NagisumiTheme {
        Box(Modifier.fillMaxWidth().background(NgColors.Background)) {
            FloatingGlassNav(
                items = listOf(
                    NavItem("home", stringResource(R.string.preview_nav_home), Icons.Outlined.Home),
                    NavItem(
                        "search",
                        stringResource(R.string.preview_nav_search),
                        Icons.Outlined.Search,
                    ),
                    NavItem(
                        "settings",
                        stringResource(R.string.settings_and_servers),
                        Icons.Outlined.Settings,
                    ),
                ),
                selected = "home",
                onSelect = {},
            )
        }
    }
}

@Preview
@Composable
private fun SettingsRowPreview() {
    NagisumiTheme {
        Box(Modifier.fillMaxWidth().background(NgColors.Background)) {
            SectionCard(title = stringResource(R.string.preview_settings_section)) {
                SettingsRow(
                    title = stringResource(R.string.preview_settings_row_title),
                    subtitle = stringResource(R.string.preview_settings_row_subtitle),
                    icon = Icons.Outlined.Settings,
                    trailing = { NgSwitch(checked = true, onChange = {}) },
                )
            }
        }
    }
}

@Preview
@Composable
private fun SegmentedTogglePreview() {
    NagisumiTheme {
        Box(Modifier.fillMaxWidth().background(NgColors.Background).padding(NgSpace.l)) {
            SegmentedToggle(
                options = listOf(
                    stringResource(R.string.preview_segmented_all),
                    stringResource(R.string.preview_segmented_saved),
                ),
                selected = 0,
                onSelect = {},
            )
        }
    }
}
