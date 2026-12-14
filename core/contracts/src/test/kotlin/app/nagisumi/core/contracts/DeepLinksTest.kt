// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.contracts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinksTest {
    @Test
    fun deepLinkRoundTripPreservesRouteAndParams() {
        val expected = SuiteDeepLink(
            app = SuiteApp.MUSIC,
            route = "library/now playing",
            params = mapOf("station" to "Night & Day", "theme" to "true black"),
        )
        val link = DeepLinks.build(expected.app, expected.route, expected.params)
        val expectedText = "nagisumi://music/library/now%20playing" +
            "?station=Night%20%26%20Day&theme=true%20black"

        assertEquals(expectedText, link)
        assertEquals(expected, DeepLinks.parse(link))
    }

    @Test
    fun unknownSuiteHostIsRejected() {
        assertNull(DeepLinks.parse("nagisumi://unknown/now-playing"))
    }

    @Test
    fun everySuiteAppHasAtLeastOneRoute() {
        for (app in SuiteApp.entries) {
            val routes = SuiteRoutes.routesFor(app)
            assertTrue("$app has no deep link routes", routes.isNotEmpty())
            assertTrue("$app has no home route", SuiteRoutes.HOME in routes)
            for (route in routes) {
                val link = DeepLinks.build(app, route)
                assertEquals(SuiteDeepLink(app, route), DeepLinks.parse(link))
            }
        }
    }

    @Test
    fun contractRoutesAreDeclared() {
        assertTrue(SuiteRoutes.isRoute(SuiteApp.MUSIC, SuiteRoutes.NOW_PLAYING))
        for (app in listOf(
            SuiteApp.PLAYER, SuiteApp.OFFICE, SuiteApp.NOTES, SuiteApp.GALLERY,
        )) {
            assertTrue("$app has no open route", SuiteRoutes.isRoute(app, SuiteRoutes.OPEN))
        }
    }
}
