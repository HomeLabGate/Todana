// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import app.nagisumi.core.design.components.NagisumiNavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.nagisumi.core.design.components.LicenseText
import app.nagisumi.core.design.components.OpenSourceLicensesScreen
import app.nagisumi.core.files.Category
import app.nagisumi.files.AppContainer
import app.nagisumi.files.BuildConfig
import app.nagisumi.files.R
import app.nagisumi.files.feature.convert.ConvertScreen
import app.nagisumi.files.feature.files.ArchivesToolScreen
import app.nagisumi.files.feature.files.CategoryScreen
import app.nagisumi.files.feature.files.RemoteStorageScreen
import app.nagisumi.files.feature.servers.NextcloudBrowseScreen
import app.nagisumi.files.feature.files.FileBrowserScreen
import app.nagisumi.files.feature.files.FileRoute
import app.nagisumi.files.feature.files.FilesHomeScreen
import app.nagisumi.files.feature.files.TrashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun FilesNav(container: AppContainer) {
    val nav = rememberNavController()
    NagisumiNavHost(navController = nav, startDestination = "home") {
        composable("home") {
            FilesHomeScreen(
                onBrowse = { nav.navigate("browse/${FileRoute.encode(it)}") },
                onCategory = { nav.navigate("category/${it.name}") },
                onTrash = { nav.navigate("trash") },
                onTool = { nav.navigate(it) },
                onNextcloud = { nav.navigate("nextcloud/$it") },
                onAbout = { nav.navigate("about") },
            )
        }
        composable(
            "browse/{route}",
            arguments = listOf(navArgument("route") { type = NavType.StringType }),
        ) { entry ->
            val root = entry.arguments?.getString("route")?.let(FileRoute::decode)
            if (root != null) {
                FileBrowserScreen(root, onBack = { nav.popBackStack() })
            }
        }
        composable(
            "category/{name}",
            arguments = listOf(navArgument("name") { type = NavType.StringType }),
        ) { entry ->
            val category = entry.arguments?.getString("name")
                ?.let { name -> Category.entries.firstOrNull { it.name == name } }
            if (category != null) {
                CategoryScreen(category, onBack = { nav.popBackStack() })
            }
        }
        composable("archives") {
            ArchivesToolScreen(
                onBack = { nav.popBackStack() },
                onBrowse = { nav.navigate("browse/${FileRoute.encode(it)}") },
            )
        }
        composable("remotes") {
            RemoteStorageScreen(
                onBack = { nav.popBackStack() },
                onBrowse = { nav.navigate("browse/${FileRoute.encode(it)}") },
            )
        }
        composable(
            "nextcloud/{account}",
            arguments = listOf(navArgument("account") { type = NavType.StringType }),
        ) { entry ->
            NextcloudBrowseScreen(
                entry.arguments?.getString("account").orEmpty(),
                onBack = { nav.popBackStack() },
            )
        }
        composable("convert") {
            ConvertScreen(initial = null, onBack = { nav.popBackStack() })
        }
        composable("trash") {
            TrashScreen(onBack = { nav.popBackStack() })
        }
        composable("about") {
            val context = LocalContext.current
            val texts by produceState(initialValue = emptyList<LicenseText>(), context) {
                value = withContext(Dispatchers.IO) { loadLicenseTexts(context) }
            }
            OpenSourceLicensesScreen(
                title = stringResource(R.string.about_title),
                intro = stringResource(R.string.about_intro, BuildConfig.VERSION_NAME),
                texts = texts,
                onBack = { nav.popBackStack() },
            )
        }
    }
}

private fun loadLicenseTexts(context: Context): List<LicenseText> = listOf(
    LicenseText(
        title = context.getString(R.string.licenses_gpl_title),
        summary = context.getString(R.string.licenses_gpl_summary),
        text = readAsset(context, "licenses/GPL-3.0.txt"),
    ),
    LicenseText(
        title = context.getString(R.string.licenses_third_party_title),
        summary = context.getString(R.string.licenses_third_party_summary),
        text = readAsset(context, "licenses/third-party.md"),
    ),
)

private fun readAsset(context: Context, path: String): String =
    runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }
        .getOrDefault("")
