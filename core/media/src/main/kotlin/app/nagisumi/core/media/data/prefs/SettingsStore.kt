// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.media.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.nagisumi.core.media.core.security.PinHasher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Media and feed preferences shared by the standalone suite apps. */
data class Settings(
    val pinSalt: String? = null,
    val pinHash: String? = null,
    val requirePinOnLaunch: Boolean = false,
    val secureScreen: Boolean = false,
    val defaultSpeed: Float = 1f,
    /** true = loop the current video; false = auto-advance to the next one. */
    val loopOne: Boolean = true,
    val savedNewestFirst: Boolean = true,
    val picturesNewestFirst: Boolean = true,
    /** Show the Music section. */
    val showMusic: Boolean = true,
    /** Show a song once across sources; this is view-only and deletes nothing. */
    val hideMusicDuplicates: Boolean = false,
    /** Preferred source ids for merged songs, most preferred first. */
    val musicSourceOrder: List<Long> = emptyList(),
    /** Keep the screen on while a video plays. */
    val keepScreenOn: Boolean = true,
    /** Saved-feed folder filter; empty means all folders. */
    val savedFolder: String = "",
    /** Advance after a video ends or a picture has been shown. */
    val autoScroll: Boolean = false,
    /** How long auto-scroll shows a picture, in seconds. */
    val autoScrollPhotoSeconds: Int = 5,
    /** Files app: grid instead of list. */
    val filesGrid: Boolean = false,
    /** Files app sort key: name, date, size or type. */
    val filesSort: String = "name",
    val filesAscending: Boolean = true,
) {
    val hasPin: Boolean get() = pinSalt != null && pinHash != null
}

class SettingsStore(private val context: Context) {
    private object K {
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinHash = stringPreferencesKey("pin_hash")
        val requirePin = booleanPreferencesKey("require_pin_on_launch")
        val secure = booleanPreferencesKey("secure_screen")
        val speed = floatPreferencesKey("default_speed")
        val loopOne = booleanPreferencesKey("loop_one")
        val savedNewest = booleanPreferencesKey("saved_newest_first")
        val picturesNewest = booleanPreferencesKey("pictures_newest_first")
        val showMusic = booleanPreferencesKey("show_music")
        val hideMusicDupes = booleanPreferencesKey("hide_music_duplicates")
        val musicSourceOrder = stringPreferencesKey("music_source_order")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val savedFolder = stringPreferencesKey("saved_folder")
        val autoScroll = booleanPreferencesKey("auto_scroll")
        val autoScrollPhoto = intPreferencesKey("auto_scroll_photo_seconds")
        val filesGrid = booleanPreferencesKey("files_grid")
        val filesSort = stringPreferencesKey("files_sort")
        val filesAsc = booleanPreferencesKey("files_ascending")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            pinSalt = p[K.pinSalt],
            pinHash = p[K.pinHash],
            requirePinOnLaunch = p[K.requirePin] ?: false,
            secureScreen = p[K.secure] ?: false,
            defaultSpeed = p[K.speed] ?: 1f,
            loopOne = p[K.loopOne] ?: true,
            savedNewestFirst = p[K.savedNewest] ?: true,
            picturesNewestFirst = p[K.picturesNewest] ?: true,
            showMusic = p[K.showMusic] ?: true,
            hideMusicDuplicates = p[K.hideMusicDupes] ?: false,
            musicSourceOrder = p[K.musicSourceOrder].orEmpty()
                .split(',').mapNotNull { it.trim().toLongOrNull() },
            keepScreenOn = p[K.keepScreenOn] ?: true,
            savedFolder = p[K.savedFolder].orEmpty(),
            autoScroll = p[K.autoScroll] ?: false,
            autoScrollPhotoSeconds = p[K.autoScrollPhoto] ?: 5,
            filesGrid = p[K.filesGrid] ?: false,
            filesSort = p[K.filesSort] ?: "name",
            filesAscending = p[K.filesAsc] ?: true,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setPin(pin: String) {
        val h = PinHasher.hash(pin)
        context.dataStore.edit {
            it[K.pinSalt] = h.salt
            it[K.pinHash] = h.hash
        }
    }

    suspend fun clearPin() = context.dataStore.edit {
        it.remove(K.pinSalt)
        it.remove(K.pinHash)
        it[K.requirePin] = false
    }

    suspend fun verifyPin(pin: String): Boolean {
        val s = current()
        val salt = s.pinSalt
        val hash = s.pinHash
        return s.hasPin && salt != null && hash != null && PinHasher.verify(pin, salt, hash)
    }

    suspend fun setRequirePinOnLaunch(v: Boolean) = context.dataStore.edit {
        it[K.requirePin] = v
    }

    suspend fun setSecureScreen(v: Boolean) = context.dataStore.edit { it[K.secure] = v }
    suspend fun setDefaultSpeed(v: Float) = context.dataStore.edit { it[K.speed] = v }
    suspend fun setLoopOne(v: Boolean) = context.dataStore.edit { it[K.loopOne] = v }

    suspend fun setSavedNewestFirst(v: Boolean) = context.dataStore.edit {
        it[K.savedNewest] = v
    }

    suspend fun setPicturesNewestFirst(v: Boolean) = context.dataStore.edit {
        it[K.picturesNewest] = v
    }

    suspend fun setShowMusic(v: Boolean) = context.dataStore.edit { it[K.showMusic] = v }

    suspend fun setHideMusicDuplicates(v: Boolean) = context.dataStore.edit {
        it[K.hideMusicDupes] = v
    }

    suspend fun setMusicSourceOrder(ids: List<Long>) = context.dataStore.edit {
        it[K.musicSourceOrder] = ids.joinToString(",")
    }

    suspend fun setKeepScreenOn(v: Boolean) = context.dataStore.edit { it[K.keepScreenOn] = v }
    suspend fun setAutoScroll(v: Boolean) = context.dataStore.edit { it[K.autoScroll] = v }

    suspend fun setAutoScrollPhotoSeconds(v: Int) = context.dataStore.edit {
        it[K.autoScrollPhoto] = v
    }

    suspend fun setSavedFolder(v: String) = context.dataStore.edit { it[K.savedFolder] = v }

    suspend fun setFilesGrid(v: Boolean) = context.dataStore.edit { it[K.filesGrid] = v }

    suspend fun setFilesSort(by: String, ascending: Boolean) = context.dataStore.edit {
        it[K.filesSort] = by
        it[K.filesAsc] = ascending
    }
}
