// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.servers.remote.music

import app.nagisumi.core.servers.accounts.ServerAccount
import app.nagisumi.core.servers.remote.DirectAddress
import app.nagisumi.core.servers.remote.HttpException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Pure helpers for the Subsonic API. */
object SubsonicAuth {
    const val API_VERSION = "1.16.1"
    const val CLIENT = "Nagisumi"

    fun md5Hex(s: String): String = MessageDigest.getInstance("MD5")
        .digest(s.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    /** Token auth: t = md5(password + salt). The password itself is never sent. */
    fun token(password: String, salt: String) = md5Hex(password + salt)

    fun newSalt(): String = ByteArray(8)
        .also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    fun query(user: String, password: String, salt: String = newSalt()): String =
        "u=${enc(user)}&t=${token(password, salt)}&s=$salt&v=$API_VERSION&c=$CLIENT&f=json"

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Return the subsonic-response object or throw the server's error message. */
    fun unwrap(body: String): JSONObject {
        val r = JSONObject(body).getJSONObject("subsonic-response")
        if (r.optString("status") != "ok") {
            val e = r.optJSONObject("error")
            throw HttpException(
                e?.optInt("code", 0) ?: 0,
                e?.optString("message").orEmpty().ifEmpty { "Subsonic error" },
            )
        }
        return r
    }
}

/** Subsonic / OpenSubsonic client (Navidrome, Nextcloud Music, Airsonic, Gonic, etc). */
class SubsonicClient(
    private val http: OkHttpClient,
    private val account: ServerAccount,
    private val password: String,
    /** Exactly this address, without alternate-address fallback (Test connection). */
    private val direct: Boolean = false,
) {
    fun url(endpoint: String, params: String = ""): String =
        "${account.baseUrl}/rest/$endpoint.view?" +
            SubsonicAuth.query(account.loginName, password) +
            if (params.isNotEmpty()) "&$params" else ""

    fun call(endpoint: String, params: String = ""): JSONObject {
        val builder = Request.Builder().url(url(endpoint, params))
        if (direct) builder.tag(DirectAddress::class.java, DirectAddress)
        return http.newCall(builder.build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, "$endpoint failed")
            SubsonicAuth.unwrap(r.body.string())
        }
    }

    fun ping() {
        call("ping")
    }

    fun streamUrl(id: String) = url("stream", "id=${SubsonicAuth.enc(id)}")
    fun coverUrl(id: String) = url("getCoverArt", "id=${SubsonicAuth.enc(id)}&size=600")

    fun star(id: String, starred: Boolean) {
        call(if (starred) "star" else "unstar", "id=${SubsonicAuth.enc(id)}")
    }

    /** All songs, album by album. */
    fun songs(): Sequence<JSONObject> = sequence {
        var offset = 0
        while (true) {
            val albums = call("getAlbumList2", "type=alphabeticalByName&size=500&offset=$offset")
                .optJSONObject("albumList2")?.optJSONArray("album") ?: JSONArray()
            if (albums.length() == 0) break
            for (i in 0 until albums.length()) {
                val id = albums.getJSONObject(i).getString("id")
                val songs = runCatching {
                    call("getAlbum", "id=${SubsonicAuth.enc(id)}")
                        .getJSONObject("album")
                        .optJSONArray("song")
                }.getOrNull() ?: continue
                for (j in 0 until songs.length()) yield(songs.getJSONObject(j))
            }
            if (albums.length() < 500) break
            offset += 500
        }
    }
}

object MusicDates {
    fun parseIso(s: String?): Long = if (s.isNullOrBlank()) {
        0L
    } else {
        runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
            .recoverCatching { java.time.Instant.parse(s).toEpochMilli() }
            .recoverCatching {
                java.time.LocalDateTime.parse(s.take(19))
                    .toInstant(java.time.ZoneOffset.UTC)
                    .toEpochMilli()
            }
            .getOrDefault(0L)
    }
}

// MediaSource adapters belong to :core:media (task 040), which depends on this module.
