# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Pourya FA
# Commons Compress references optional codec libraries that are not bundled;
# those formats are simply unavailable at runtime (task 098 R8).
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.**
-dontwarn org.tukaani.xz.**
