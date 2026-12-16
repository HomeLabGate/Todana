// SPDX-License-Identifier: GPL-3.0-or-later
package app.nagisumi.core.media.data.repo

/** Match a literal substring, even if the title contains SQL LIKE wildcards. */
internal fun songSearchPattern(query: String): String =
    "%" + query.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%"
