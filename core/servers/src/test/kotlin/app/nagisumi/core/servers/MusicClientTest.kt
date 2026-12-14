// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers

import app.nagisumi.core.servers.accounts.AccountType
import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.remote.music.JellyfinClient
import app.nagisumi.core.servers.remote.music.SubsonicClient
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicClientTest {
    /** Server-side portion of the merged-library like test; merging belongs to :core:media. */
    @Test fun likeRequestsReachSubsonicAndJellyfin() {
        val seen = CopyOnWriteArrayList<RecordedRequest>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                return when {
                    request.url.encodedPath.startsWith("/rest/star") -> MockResponse.Builder()
                        .code(200)
                        .body("""{"subsonic-response":{"status":"ok","version":"1.16.1"}}""")
                        .build()
                    request.url.encodedPath.startsWith("/UserFavoriteItems/") ->
                        MockResponse.Builder().code(200).body("{}").build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        server.use {
            val base = server.url("/").toString().trimEnd('/')
            val http = OkHttpClient()
            val sub = SubsonicClient(
                http,
                ServerAccount(type = AccountType.SUBSONIC, baseUrl = base, loginName = "u"),
                "pw",
            )
            val jf = JellyfinClient(
                http,
                ServerAccount(
                    type = AccountType.JELLYFIN,
                    baseUrl = base,
                    loginName = "u",
                    userId = "uid",
                ),
            )
            sub.star("sub-1", true)
            jf.favorite("jf-1", true)
            assertTrue(
                seen.any {
                    it.url.encodedPath == "/rest/star.view" &&
                        it.url.queryParameter("id") == "sub-1"
                },
            )
            assertTrue(
                seen.any {
                    it.method == "POST" && it.url.encodedPath == "/UserFavoriteItems/jf-1"
                },
            )
        }
    }
}
