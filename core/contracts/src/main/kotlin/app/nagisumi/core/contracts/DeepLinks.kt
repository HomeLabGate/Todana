// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class SuiteDeepLink(
    val app: SuiteApp,
    val route: String,
    val params: Map<String, String> = emptyMap(),
)

/** Builds and parses suite links without Android Uri, keeping the contract JVM-testable. */
object DeepLinks {
    const val SCHEME = "nagisumi"

    fun build(
        app: SuiteApp,
        route: String,
        params: Map<String, String> = emptyMap(),
    ): String {
        val segments = route.split('/').filter { it.isNotEmpty() }
        require(segments.isNotEmpty()) { "A deep link route is required" }
        val path = segments.joinToString("/") { encode(it) }
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        return "$SCHEME://${app.role.linkName}/$path" +
            if (query.isEmpty()) "" else "?$query"
    }

    fun parse(value: String): SuiteDeepLink? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (uri.scheme != SCHEME || uri.rawFragment != null || uri.rawAuthority != uri.host) {
            return null
        }
        val app = SuiteApp.entries.firstOrNull { it.role.linkName == uri.host } ?: return null
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null

        return runCatching {
            SuiteDeepLink(
                app = app,
                route = segments.joinToString("/") { decode(it) },
                params = parseParams(uri.rawQuery),
            )
        }.getOrNull()
    }

    private fun parseParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        return buildMap {
            rawQuery.split('&').filter { it.isNotEmpty() }.forEach { part ->
                val separator = part.indexOf('=')
                val key = if (separator < 0) part else part.substring(0, separator)
                val value = if (separator < 0) "" else part.substring(separator + 1)
                put(decode(key), decode(value))
            }
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

    private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8)
}

/**
 * Routes each suite app answers on `nagisumi://<app>/<route>` (task 060).
 * `home` opens the app; `open` takes a `uri` query parameter naming the
 * document to open; Music also answers `now-playing`. Icons and Wallpapers
 * are listed ahead of their apps so the contract stays complete.
 */
object SuiteRoutes {
    const val HOME = "home"
    const val OPEN = "open"
    const val NOW_PLAYING = "now-playing"

    /** Intent extra carrying the matched route into the app's MainActivity. */
    const val EXTRA_ROUTE = "app.nagisumi.extra.ROUTE"

    val routes: Map<SuiteApp, List<String>> = mapOf(
        SuiteApp.FEED to listOf(HOME),
        SuiteApp.GALLERY to listOf(HOME, OPEN),
        SuiteApp.MUSIC to listOf(HOME, NOW_PLAYING),
        SuiteApp.PLAYER to listOf(HOME, OPEN),
        SuiteApp.FILES to listOf(HOME),
        SuiteApp.NOTES to listOf(HOME, OPEN),
        SuiteApp.OFFICE to listOf(HOME, OPEN),
        SuiteApp.NEARBY to listOf(HOME),
        SuiteApp.ICONS to listOf(HOME),
        SuiteApp.WALLPAPERS to listOf(HOME),
    )

    fun routesFor(app: SuiteApp): List<String> = routes[app].orEmpty()

    fun isRoute(app: SuiteApp, route: String): Boolean = route in routesFor(app)
}
