// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.files

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import app.nagisumi.core.contracts.DeepLinks
import app.nagisumi.core.contracts.SuiteApp
import app.nagisumi.core.contracts.SuiteRoutes

/**
 * Trampoline for `nagisumi://files/...` deep links (task 060, docs/INTENTS.md).
 * Guarded by the signature suite permission, so only suite-signed apps
 * (the launcher and sibling suite apps) can route into this app.
 */
class DeepLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent?.dataString?.let { DeepLinks.parse(it) }
        if (link != null && link.app == SuiteApp.FILES &&
            SuiteRoutes.isRoute(link.app, link.route)
        ) {
            startActivity(forward(link.route, link.params["uri"]))
        }
        finish()
    }

    private fun forward(route: String, uri: String?): Intent {
        if (route == SuiteRoutes.OPEN && !uri.isNullOrEmpty()) {
            // Reuse the existing ACTION_VIEW handling for the document.
            return Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                .setClass(this, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
        }
        return Intent(this, MainActivity::class.java)
            .putExtra(SuiteRoutes.EXTRA_ROUTE, route)
    }
}
