package net.iegy.cassette.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Engine choice for a media kind. */
enum class EngineMode { AUTO, EXO, VLC }

object Prefs {
    private lateinit var sp: SharedPreferences
    private val _version = MutableStateFlow(0)
    /** Bumps whenever any setting changes, so Compose can recompose. */
    val version: StateFlow<Int> = _version

    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // Resume points and per-file speeds are written every few seconds; they must not redraw the UI.
        if (key == null || !(key.startsWith("pos_") || key.startsWith("spd_"))) _version.value++
    }

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("cassette", Context.MODE_PRIVATE)
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun i(k: String, d: Int) = sp.getInt(k, d)
    private fun f(k: String, d: Float) = sp.getFloat(k, d)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(block: SharedPreferences.Editor.() -> Unit) = sp.edit().apply(block).apply()

    var videoEngine: EngineMode
        get() = runCatching { EngineMode.valueOf(s("video_engine", "AUTO")) }.getOrDefault(EngineMode.AUTO)
        set(v) = put { putString("video_engine", v.name) }
    var audioEngine: EngineMode
        get() = runCatching { EngineMode.valueOf(s("audio_engine", "AUTO")) }.getOrDefault(EngineMode.AUTO)
        set(v) = put { putString("audio_engine", v.name) }
    var hwDecoding: Boolean get() = b("hw", true); set(v) = put { putBoolean("hw", v) }
    var subEncoding: String get() = s("sub_enc", "windows-1256"); set(v) = put { putString("sub_enc", v) }
    var subSize: Int get() = i("sub_size", 22); set(v) = put { putInt("sub_size", v) }
    var subColor: Int get() = i("sub_color", 0xFFFFFFFF.toInt()); set(v) = put { putInt("sub_color", v) }
    var subBg: Boolean get() = b("sub_bg", false); set(v) = put { putBoolean("sub_bg", v) }
    var subOutline: Boolean get() = b("sub_outline", true); set(v) = put { putBoolean("sub_outline", v) }
    var subBold: Boolean get() = b("sub_bold", true); set(v) = put { putBoolean("sub_bold", v) }
    var subMargin: Int get() = i("sub_margin", 8); set(v) = put { putInt("sub_margin", v) }
    var autoResume: Boolean get() = b("auto_resume", true); set(v) = put { putBoolean("auto_resume", v) }
    var bgPlay: Boolean get() = b("bg_play", false); set(v) = put { putBoolean("bg_play", v) }
    var autoPip: Boolean get() = b("auto_pip", true); set(v) = put { putBoolean("auto_pip", v) }
    var seekStep: Int get() = i("seek_step", 10); set(v) = put { putInt("seek_step", v) }
    var crtFilter: Boolean get() = b("crt", false); set(v) = put { putBoolean("crt", v) }
    var vcrOsd: Boolean get() = b("vcr_osd", true); set(v) = put { putBoolean("vcr_osd", v) }
    var deckSkin: Int get() = i("skin", 0); set(v) = put { putInt("skin", v) }
    var skipSilence: Boolean get() = b("skip_silence", false); set(v) = put { putBoolean("skip_silence", v) }
    var clickSound: Boolean get() = b("click", true); set(v) = put { putBoolean("click", v) }
    var eqEnabled: Boolean get() = b("eq_on", false); set(v) = put { putBoolean("eq_on", v) }
    var eqBands: FloatArray
        get() = s("eq", "").split(',').mapNotNull { it.toFloatOrNull() }.toFloatArray()
            .let { if (it.size == 10) it else FloatArray(10) }
        set(v) = put { putString("eq", v.joinToString(",")) }
    var eqPreamp: Float get() = f("eq_pre", 0f); set(v) = put { putFloat("eq_pre", v) }
    var bassBoost: Int get() = i("bass", 0); set(v) = put { putInt("bass", v) }
    /** 0 = follow system, 1 = dark, 2 = light. */
    var theme: Int get() = i("theme", 0); set(v) = put { putInt("theme", v) }
    /** 0 = classic paper J-cards with a colour band, 1 = fully coloured spines. */
    var rackStyle: Int get() = i("rack_style", 0); set(v) = put { putInt("rack_style", v) }
    /** 0 = mix styles per album, otherwise TapeStyle ordinal + 1. */
    var tapeStyle: Int get() = i("tape_style", 0); set(v) = put { putInt("tape_style", v) }
    var fadeSeconds: Int get() = i("fade_s", 0); set(v) = put { putInt("fade_s", v) }
    var onlineLyrics: Boolean get() = b("lyrics_online", true); set(v) = put { putBoolean("lyrics_online", v) }
    var osUser: String get() = s("os_user", ""); set(v) = put { putString("os_user", v) }
    var osToken: String get() = s("os_token", ""); set(v) = put { putString("os_token", v) }
    var osApiKey: String get() = s("os_key", ""); set(v) = put { putString("os_key", v) }
    var subLangs: String get() = s("sub_langs", "ar,en"); set(v) = put { putString("sub_langs", v) }
    var balance: Float get() = f("balance", 0f); set(v) = put { putFloat("balance", v) }
    var mono: Boolean get() = b("mono", false); set(v) = put { putBoolean("mono", v) }
    var normalize: Boolean get() = b("normalize", false); set(v) = put { putBoolean("normalize", v) }
    var btResume: Boolean get() = b("bt_resume", true); set(v) = put { putBoolean("bt_resume", v) }
    var excludedFolders: Set<String> get() = sp.getStringSet("excluded", emptySet()) ?: emptySet(); set(v) = put { putStringSet("excluded", v) }
    var hidden: Set<String> get() = sp.getStringSet("hidden", emptySet()) ?: emptySet(); set(v) = put { putStringSet("hidden", v) }
    var nightAudio: Boolean get() = b("night", false); set(v) = put { putBoolean("night", v) }
    var skipIntroSec: Int get() = i("skip_intro", 85); set(v) = put { putInt("skip_intro", v) }
    var autoNext: Boolean get() = b("auto_next", true); set(v) = put { putBoolean("auto_next", v) }
    /** 0 = slider, 1 = rotary knob, 2 = vertical thumb-wheel. */
    var volumeStyle: Int get() = i("vol_style", 2); set(v) = put { putInt("vol_style", v) }
    var volumeSound: Boolean get() = b("vol_sound", true); set(v) = put { putBoolean("vol_sound", v) }
    var tourDone: Boolean get() = b("tour_done", false); set(v) = put { putBoolean("tour_done", v) }
    /** 0 = music, 1 = books & lectures, 2 = Quran. */
    var deckMode: Int get() = i("deck_mode", 0); set(v) = put { putInt("deck_mode", v) }
    fun speedFor(key: String): Float = sp.getFloat("spd_" + key.hashCode(), 0f)
    fun setSpeedFor(key: String, v: Float) = put { putFloat("spd_" + key.hashCode(), v) }
    var lastTab: Int get() = i("tab", 0); set(v) = put { putInt("tab", v) }
    var lastUpdateCheck: Long get() = sp.getLong("upd_check", 0); set(v) = put { putLong("upd_check", v) }
    // Store rating prompt (Windows Store build only): 0 = may ask, 1 = rated or "no thanks".
    var rateState: Int get() = i("rate_state", 0); set(v) = put { putInt("rate_state", v) }
    var rateLaunches: Int get() = i("rate_launches", 0); set(v) = put { putInt("rate_launches", v) }
    var rateFirstSeen: Long get() = sp.getLong("rate_first", 0); set(v) = put { putLong("rate_first", v) }
    var rateNotBefore: Long get() = sp.getLong("rate_later", 0); set(v) = put { putLong("rate_later", v) }

    fun resumePos(key: String): Long = sp.getLong("pos_" + key.hashCode(), 0L)
    fun saveResume(key: String, pos: Long, dur: Long) = put {
        // Forget the position when the item was (almost) finished.
        if (dur > 0 && pos > dur - 15_000) remove("pos_" + key.hashCode())
        else if (pos > 5_000) putLong("pos_" + key.hashCode(), pos)
    }

    fun clearResume(key: String) = put { remove("pos_" + key.hashCode()) }

    /** "Watch later" list, newest first (keys are playback uris). */
    var watchLater: List<String>
        get() = s("watch_later", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("watch_later", v.distinct().joinToString("\n")) }
    var reelsAutoNext: Boolean get() = b("reels_next", true); set(v) = put { putBoolean("reels_next", v) }

    fun bookmarks(key: String): List<Long> =
        s("bm_" + key.hashCode(), "").split(',').mapNotNull { it.toLongOrNull() }.sorted()
    fun setBookmarks(key: String, list: List<Long>) = put { putString("bm_" + key.hashCode(), list.distinct().sorted().joinToString(",")) }

    var urlHistory: List<String>
        get() = s("url_hist", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("url_hist", v.take(30).joinToString("\n")) }
    var playlists: List<String>
        get() = s("m3u_list", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("m3u_list", v.joinToString("\n")) }
    /** Library folders scanned on Windows (Android uses MediaStore and ignores this). */
    var libraryFolders: List<String>
        get() = s("lib_folders", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("lib_folders", v.distinct().joinToString("\n")) }
    var servers: List<String>
        get() = s("servers", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("servers", v.joinToString("\n")) }
}
