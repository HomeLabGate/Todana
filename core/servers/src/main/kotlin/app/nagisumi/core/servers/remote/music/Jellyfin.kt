// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote.music

import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.remote.HttpException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Jellyfin music client. Username/password are used once to obtain an access token. */
object JellyfinAuth {
    fun header(deviceId: String, version: String, token: String? = null): String =
        "MediaBrowser Client=\"Nagisumi\", Device=\"Android\", DeviceId=\"$deviceId\", " +
            "Version=\"$version\"" + (token?.let { ", Token=\"$it\"" } ?: "")

    data class Session(val token: String, val userId: String, val userName: String)

    fun authenticate(
        http: OkHttpClient,
        baseUrl: String,
        user: String,
        password: String,
        deviceId: String,
        version: String,
    ): Session {
        val body = JSONObject()
            .put("Username", user)
            .put("Pw", password)
            .toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$baseUrl/Users/AuthenticateByName")
            .post(body)
            .header("Authorization", header(deviceId, version))
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 401) throw HttpException(401, "Wrong username or password")
            if (!r.isSuccessful) {
                throw HttpException(r.code, "This does not look like a Jellyfin server")
            }
            val o = JSONObject(r.body.string())
            val u = o.getJSONObject("User")
            return Session(o.getString("AccessToken"), u.getString("Id"), u.optString("Name", user))
        }
    }

    fun authHeaders(deviceId: String, version: String, token: String) = mapOf(
        "Authorization" to header(deviceId, version, token),
        "X-Emby-Token" to token,
    )
}

class JellyfinClient(private val http: OkHttpClient, private val account: ServerAccount) {
    private val base = account.baseUrl

    /** The account id doubles as the stable DeviceId. */
    private val deviceId = account.id

    /** Direct play when supported, otherwise progressive MP3 transcoding. */
    fun streamUrl(id: String) =
        "$base/Audio/$id/universal?UserId=${account.userId}&DeviceId=$deviceId" +
            "&MaxStreamingBitrate=320000" +
            "&Container=opus,webm|opus,mp3,aac,m4a|aac,m4b|aac,flac,webma,webm|webma,wav,ogg" +
            "&TranscodingContainer=mp3&TranscodingProtocol=http&AudioCodec=mp3"

    fun imageUrl(id: String) = "$base/Items/$id/Images/Primary?maxHeight=600&quality=90"

    fun items(start: Int, limit: Int): JSONObject {
        val url = "$base/Items?userId=${account.userId}&IncludeItemTypes=Audio&Recursive=true" +
            "&SortBy=SortName&Fields=DateCreated,MediaSources&StartIndex=$start&Limit=$limit" +
            "&EnableImages=true"
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, "Jellyfin items failed")
            return JSONObject(r.body.string())
        }
    }

    fun favorite(id: String, fav: Boolean) {
        fun send(url: String): Int {
            val b = Request.Builder().url(url)
            if (fav) b.post(ByteArray(0).toRequestBody(null)) else b.delete()
            return http.newCall(b.build()).execute().use { it.code }
        }
        // Jellyfin 10.9+ route first, then the legacy route.
        val code = send("$base/UserFavoriteItems/$id?userId=${account.userId}")
        if (code == 404 || code == 405) {
            send("$base/Users/${account.userId}/FavoriteItems/$id")
        }
    }
}

// MediaSource adapters belong to :core:media (task 040), which depends on this module.
