// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import app.nagisumi.core.design.theme.NgMotion

private const val ARRIVE_MS = 200
private const val LEAVE_MS = 145

/** Shared short, direction-aware page motion, not a transition for each scrolling item. */
@Composable
fun NagisumiNavHost(
    navController: NavHostController,
    startDestination: String,
    builder: NavGraphBuilder.() -> Unit,
) {
    val reduced = NgMotion.rememberReduced()
    val end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { if (reduced) EnterTransition.None else arrive(end) },
        exitTransition = { if (reduced) ExitTransition.None else leave(-end) },
        popEnterTransition = { if (reduced) EnterTransition.None else arrive(-end) },
        popExitTransition = { if (reduced) ExitTransition.None else leave(end) },
        builder = builder,
    )
}

private fun arrive(direction: Int): EnterTransition =
    fadeIn(tween(ARRIVE_MS)) + slideInHorizontally(tween(ARRIVE_MS, easing = FastOutSlowInEasing)) {
        direction * minOf(it / 14, 84)
    }

private fun leave(direction: Int): ExitTransition =
    fadeOut(tween(LEAVE_MS)) + slideOutHorizontally(tween(LEAVE_MS, easing = FastOutSlowInEasing)) {
        direction * minOf(it / 24, 48)
    }
