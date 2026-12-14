// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

import app.nagisumi.core.common.Outcome
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SuiteCatalogAsset(
    val abi: String,
    val file: String,
    val sizeBytes: Long,
    val sha256: String,
)

@Serializable
data class SuiteCatalogApp(
    val id: String,
    val name: String,
    val summary: String,
    val versionCode: Long,
    val versionName: String,
    val minLauncherVersion: Int,
    val assets: List<SuiteCatalogAsset>,
    val certSha256: String,
)

/** Release metadata used by the optional-app installer; parsing never throws to its caller. */
@Serializable
data class SuiteCatalog(
    val schemaVersion: Int,
    val apps: List<SuiteCatalogApp>,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1

        fun parse(text: String): Outcome<SuiteCatalog> {
            val catalog = try {
                Json.decodeFromString(serializer(), text)
            } catch (error: SerializationException) {
                return Outcome.Err(error, "Invalid suite catalog")
            } catch (error: IllegalArgumentException) {
                return Outcome.Err(error, "Invalid suite catalog")
            }
            if (catalog.schemaVersion !in 1..CURRENT_SCHEMA_VERSION) {
                val error = IllegalArgumentException(
                    "Unsupported suite catalog schema ${catalog.schemaVersion}",
                )
                return Outcome.Err(error, "Unsupported suite catalog schema")
            }
            return Outcome.Ok(catalog)
        }
    }
}
