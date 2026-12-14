// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.core

import android.net.Uri

/** Stable URIs for embedded local-audio artwork; decoding lives in the playback module. */
object AudioArtUri {
    const val SCHEME = "audioart"

    fun forFile(fileUri: String): String = "$SCHEME:" + Uri.encode(fileUri)
    fun fileUriOf(artUri: String): String = Uri.decode(artUri.removePrefix("$SCHEME:"))
}
