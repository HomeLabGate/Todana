// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.ksp) apply false
}

// Release signing + R8 for every application module (task 098): one setup
// for the launcher, suite apps and packs. keystore/ is git-ignored and
// holds release.jks + keystore.properties (storeFile, storePassword,
// keyAlias, keyPassword); see docs/RELEASING.md. Without it,
// assembleRelease still builds, just unsigned, so CI can verify release
// builds with no secrets. (This lives in the root script rather than
// gradle/signing.gradle.kts because an applied script plugin cannot see
// the Android plugin's types on its compile classpath.)
val releaseKeys = file("keystore/keystore.properties")
    .takeIf { it.isFile }
    ?.let { propertiesFile ->
        Properties().apply { propertiesFile.inputStream().use { load(it) } }
    }

if (releaseKeys != null) {
    // Fail at configuration time with a clear message instead of a cryptic
    // signing error halfway through a release build.
    for (key in listOf("storeFile", "storePassword", "keyAlias", "keyPassword")) {
        require(!releaseKeys.getProperty(key).isNullOrBlank()) {
            "keystore/keystore.properties is missing '$key' (see docs/RELEASING.md)"
        }
    }
}

subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            // A locally signed preview must coexist with older debug APKs on Android.
            defaultConfig {
                manifestPlaceholders["nagisumiSuitePermission"] =
                    "app.nagisumi.permission.SUITE_RELEASE"
            }
            signingConfigs {
                if (releaseKeys != null) {
                    create("release") {
                        storeFile = rootProject.file(
                            "keystore/" + releaseKeys.getProperty("storeFile"),
                        )
                        storePassword = releaseKeys.getProperty("storePassword")
                        keyAlias = releaseKeys.getProperty("keyAlias")
                        keyPassword = releaseKeys.getProperty("keyPassword")
                    }
                }
            }
            buildTypes {
                getByName("debug") {
                    manifestPlaceholders["nagisumiSuitePermission"] =
                        "app.nagisumi.permission.SUITE"
                }
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    // A module may add its own proguard-rules.pro; the
                    // default optimized rules always apply.
                    val moduleRules = file("proguard-rules.pro")
                    if (moduleRules.isFile) {
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            moduleRules,
                        )
                    } else {
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                        )
                    }
                    if (releaseKeys != null) {
                        signingConfig = signingConfigs.getByName("release")
                    }
                }
            }
        }
    }
}
