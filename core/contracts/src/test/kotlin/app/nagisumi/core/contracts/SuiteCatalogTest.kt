// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

import app.nagisumi.core.common.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuiteCatalogTest {
    private val sha256 = "a".repeat(64)
    private val certSha256 = "b".repeat(64)
    private val validJson = """
        {
          "schemaVersion":1,
          "apps":[{
            "id":"app.nagisumi.music",
            "name":"Music",
            "summary":"On-device and server music",
            "versionCode":12,
            "versionName":"1.2.0",
            "minLauncherVersion":3,
            "assets":[{
              "abi":"arm64-v8a",
              "file":"nagisumi-music-arm64-v8a.apk",
              "sizeBytes":123456,
              "sha256":"$sha256"
            }],
            "certSha256":"$certSha256"
          }]
        }
    """.trimIndent()

    @Test
    fun parsesValidCatalog() {
        val expected = SuiteCatalog(
            schemaVersion = 1,
            apps = listOf(
                SuiteCatalogApp(
                    id = "app.nagisumi.music",
                    name = "Music",
                    summary = "On-device and server music",
                    versionCode = 12,
                    versionName = "1.2.0",
                    minLauncherVersion = 3,
                    assets = listOf(
                        SuiteCatalogAsset(
                            abi = "arm64-v8a",
                            file = "nagisumi-music-arm64-v8a.apk",
                            sizeBytes = 123_456,
                            sha256 = sha256,
                        ),
                    ),
                    certSha256 = certSha256,
                ),
            ),
        )

        assertEquals(expected, SuiteCatalog.parse(validJson).getOrNull())
    }

    @Test
    fun missingRequiredFieldIsRejected() {
        val invalid = validJson.replace(
            "\"summary\":\"On-device and server music\",",
            "",
        )
        assertTrue(SuiteCatalog.parse(invalid) is Outcome.Err)
    }

    @Test
    fun newerSchemaIsRejected() {
        val invalid = validJson.replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        assertTrue(SuiteCatalog.parse(invalid) is Outcome.Err)
    }
}
