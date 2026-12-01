package com.emile.tvlauncher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Réglages du launcher, gardés sur la TV (SharedPreferences). */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    private fun getList(key: String): List<String> {
        val array = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrElse { JSONArray() }
        return (0 until array.length()).map { array.getString(it) }
    }

    private fun putList(key: String, value: Collection<String>) {
        prefs.edit().putString(key, JSONArray(value).toString()).apply()
    }

    var favorites: List<String>
        get() = getList("favorites")
        set(value) = putList("favorites", value)

    var order: List<String>
        get() = getList("order")
        set(value) = putList("order", value)

    var hidden: Set<String>
        get() = getList("hidden").toSet()
        set(value) = putList("hidden", value)

    var recent: List<String>
        get() = getList("recent")
        set(value) = putList("recent", value)

    /** Dernière ouverture de chaque app depuis le launcher (millisecondes). */
    fun lastOpened(): Map<String, Long> {
        val json = runCatching { JSONObject(prefs.getString("lastOpened", "{}") ?: "{}") }.getOrElse { JSONObject() }
        return json.keys().asSequence().associateWith { json.optLong(it) }
    }

    fun markOpened(pkg: String, at: Long = System.currentTimeMillis()) {
        val json = runCatching { JSONObject(prefs.getString("lastOpened", "{}") ?: "{}") }.getOrElse { JSONObject() }
        json.put(pkg, at)
        prefs.edit().putString("lastOpened", json.toString()).apply()
    }

    var initialized: Boolean
        get() = prefs.getBoolean("initialized", false)
        set(value) = prefs.edit().putBoolean("initialized", value).apply()

    var wallpaperIndex: Int
        get() = prefs.getInt("wallpaperIndex", -1)
        set(value) = prefs.edit().putInt("wallpaperIndex", value).apply()

    var askedImagePermission: Boolean
        get() = prefs.getBoolean("askedImagePermission", false)
        set(value) = prefs.edit().putBoolean("askedImagePermission", value).apply()
}
