// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nagisumi.core.design.R
import app.nagisumi.core.design.theme.NagisumiTheme
import app.nagisumi.core.design.theme.NgColors
import app.nagisumi.core.design.theme.NgGlass
import app.nagisumi.core.design.theme.NgMotion
import app.nagisumi.core.design.theme.NgRadius
import app.nagisumi.core.design.theme.NgSpace
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.launch

/** The haze source of the current screen (scrolling content), if any. Null over video. */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

private val FrostStyle: HazeBlurStyle = HazeBlurStyle {
    blurRadius(NgGlass.blur)
    noiseFactor(NgGlass.noise)
    backgroundColor(NgColors.Background)
    colorEffects(listOf(HazeColorEffect.tint(NgColors.GlassScrim)))
}

private val glassBorder = Brush.verticalGradient(
    listOf(NgColors.GlassBorderTop, NgColors.GlassBorderBottom),
)

/**
 * Liquid-glass surface: frosted backdrop blur (RenderEffect on API 31+) when [hazeState] is
 * given, otherwise a cheap translucent dark fill — used over video, where a SurfaceView cannot
 * be sampled and blur would cost frames. Both get a light gradient border and a soft shadow.
 */
fun Modifier.glass(
    shape: Shape,
    hazeState: HazeState? = null,
    elevation: Dp = NgGlass.shadow,
    fill: Color = NgColors.GlassFill,
): Modifier {
    val base = (if (elevation > 0.dp) this.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black,
            spotColor = Color.Black,
        ) else this).clip(shape)
    val frosted = if (hazeState != null) {
        base.hazeBlur(HazeInput.Sources(hazeState), FrostStyle).background(fill)
    } else {
        base.background(NgColors.GlassOverVideo)
    }
    return frosted.border(NgGlass.border, glassBorder, shape)
}

/**
 * Persistent chrome surface (bottom nav, mini player): one fixed token on every screen, so the
 * bar never changes colour with what scrolls behind it. Same border and shadow as [glass].
 */
fun Modifier.chromeGlass(shape: Shape, elevation: Dp = NgGlass.shadow): Modifier =
    this
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black,
            spotColor = Color.Black,
        )
        .clip(shape)
        .background(NgColors.ChromeSurface)
        .border(NgGlass.border, glassBorder, shape)

/** Spring scale-down while pressed. */
@Composable
fun Modifier.pressable(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.9f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val reduced = NgMotion.rememberReduced()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) pressedScale else 1f,
        animationSpec = NgMotion.springOrFade(reduced),
        label = "press",
    )
    return this.scale(scale)
}

/** Round glass button for the feed overlay and floating bars. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = NgColors.TextPrimary,
    label: String? = null,
    hazeState: HazeState? = null,
    shadow: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .pressable(interaction)
                .size(size)
                .glass(NgRadius.Pill, hazeState, elevation = if (shadow) 10.dp else 0.dp)
                .semantics(mergeDescendants = true) {
                    this.contentDescription = contentDescription
                    role = Role.Button
                }
                .clickable(interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(size * 0.48f),
            )
        }
        if (label != null) {
            Text(
                text = label,
                color = NgColors.TextPrimary.copy(alpha = 0.85f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Frosted bottom sheet (translucent, 28dp corners, light top border). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = NgColors.SurfaceHigh.copy(alpha = 0.94f),
        scrimColor = NgColors.Background.copy(alpha = 0.55f),
        shape = NgRadius.Sheet,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = NgSpace.screenH)
                .padding(bottom = NgSpace.l),
        ) {
            content(close)
        }
    }
}

@Preview
@Composable
private fun GlassIconButtonPreview() {
    NagisumiTheme {
        Box(
            Modifier
                .background(NgColors.Background)
                .padding(NgSpace.l),
        ) {
            GlassIconButton(
                icon = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.settings_and_servers),
                onClick = {},
            )
        }
    }
}
