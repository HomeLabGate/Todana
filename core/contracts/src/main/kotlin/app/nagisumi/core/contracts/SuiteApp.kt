// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

const val SUITE_PERMISSION = "app.nagisumi.permission.SUITE_RELEASE"
const val DEBUG_SUITE_PERMISSION = "app.nagisumi.permission.SUITE"

/** Stable role names are also the hosts used by suite deep links. */
enum class SuiteRole(internal val linkName: String) {
    FEED("feed"),
    GALLERY("gallery"),
    MUSIC("music"),
    PLAYER("player"),
    FILES("files"),
    NOTES("notes"),
    OFFICE("office"),
    NEARBY("nearby"),
    ICONS("icons"),
    WALLPAPERS("wallpapers"),
}

/** Every optional suite package, including its side-by-side debug application ID. */
enum class SuiteApp(
    val applicationId: String,
    val displayNameRes: Int,
    val role: SuiteRole,
) {
    FEED("app.nagisumi.feed", R.string.suite_app_feed, SuiteRole.FEED),
    GALLERY("app.nagisumi.gallery", R.string.suite_app_gallery, SuiteRole.GALLERY),
    MUSIC("app.nagisumi.music", R.string.suite_app_music, SuiteRole.MUSIC),
    PLAYER("app.nagisumi.player", R.string.suite_app_player, SuiteRole.PLAYER),
    FILES("app.nagisumi.files", R.string.suite_app_files, SuiteRole.FILES),
    NOTES("app.nagisumi.notes", R.string.suite_app_notes, SuiteRole.NOTES),
    OFFICE("app.nagisumi.office", R.string.suite_app_office, SuiteRole.OFFICE),
    NEARBY("app.nagisumi.nearby", R.string.suite_app_nearby, SuiteRole.NEARBY),
    ICONS("app.nagisumi.icons", R.string.suite_app_icons, SuiteRole.ICONS),
    WALLPAPERS(
        "app.nagisumi.wallpapers",
        R.string.suite_app_wallpapers,
        SuiteRole.WALLPAPERS,
    ),
    ;

    val debugId: String get() = "$applicationId.debug"
}
