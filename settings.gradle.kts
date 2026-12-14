// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Nagisumi-Files"
include(":apps:files")
include(":core:common")
include(":core:contracts")
include(":core:crash")
include(":core:design")
include(":core:files")
include(":core:media")
include(":core:servers")
