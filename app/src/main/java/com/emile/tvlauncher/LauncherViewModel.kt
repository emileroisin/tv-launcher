package com.emile.tvlauncher

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.emile.tvlauncher.data.AppEntry
import com.emile.tvlauncher.data.Store
import com.emile.tvlauncher.data.Wallpaper
import com.emile.tvlauncher.data.Weather
import com.emile.tvlauncher.data.defaultFavorites
import com.emile.tvlauncher.data.fetchWeather
import com.emile.tvlauncher.data.loadApps
import com.emile.tvlauncher.data.loadWallpaper
import com.emile.tvlauncher.data.queryWallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()
    private val store = Store(context)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var favorites by mutableStateOf(store.favorites)
        private set
    var order by mutableStateOf(store.order)
        private set
    var hidden by mutableStateOf(store.hidden)
        private set
    var recent by mutableStateOf(store.recent)
        private set
    var wallpaper by mutableStateOf<Wallpaper?>(null)
        private set
    var wallpaperCount by mutableIntStateOf(0)
        private set
    var weather by mutableStateOf<Weather?>(null)
        private set
    var lastOpened by mutableStateOf(store.lastOpened())
        private set

    val askedImagePermission get() = store.askedImagePermission
    fun markImagePermissionAsked() {
        store.askedImagePermission = true
    }

    init {
        viewModelScope.launch {
            while (true) {
                fetchWeather()?.let { weather = it }
                delay(30 * 60 * 1000L)
            }
        }
    }

    private fun appMap() = apps.associateBy { it.pkg }

    fun favoriteApps(): List<AppEntry> {
        val map = appMap()
        return favorites.filter { it !in hidden }.mapNotNull { map[it] }
    }

    fun visibleApps(): List<AppEntry> {
        val map = appMap()
        return order.filter { it !in hidden }.mapNotNull { map[it] }
    }

    fun recentApps(): List<AppEntry> {
        val map = appMap()
        return recent.filter { it !in hidden }.mapNotNull { map[it] }
    }

    fun hiddenApps(): List<AppEntry> = apps.filter { it.pkg in hidden }.sortedBy { it.label.lowercase() }

    fun isPinned(pkg: String) = pkg in favorites

    /** Ligne de contexte sous l'app sélectionnée : quand elle a été ouverte pour la dernière fois. */
    fun contextLine(pkg: String): String {
        val at = lastOpened[pkg] ?: return "Pas encore ouverte depuis le launcher"
        val minutes = (System.currentTimeMillis() - at) / 60000
        return when {
            minutes < 2 -> "Ouverte à l'instant"
            minutes < 60 -> "Ouverte il y a $minutes min"
            minutes < 24 * 60 -> "Ouverte il y a ${minutes / 60} h"
            minutes < 48 * 60 -> "Ouverte hier"
            else -> "Ouverte il y a ${minutes / (24 * 60)} jours"
        }
    }

    /** Relit la liste des apps (appelé à chaque retour sur le launcher). */
    fun refreshApps() {
        lastOpened = store.lastOpened()
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { loadApps(context) }
            apps = list
            reconcile()
        }
    }

    private fun reconcile() {
        val installed = apps.map { it.pkg }.toSet()
        val newOnes = apps.filter { it.pkg !in order }.sortedBy { it.label.lowercase() }.map { it.pkg }
        order = order.filter { it in installed } + newOnes
        if (!store.initialized && apps.isNotEmpty()) {
            favorites = defaultFavorites(apps)
            store.initialized = true
        }
        favorites = favorites.filter { it in installed }
        recent = recent.filter { it in installed }
        hidden = hidden.filter { it in installed }.toSet()
        save()
    }

    private fun save() {
        store.favorites = favorites
        store.order = order
        store.hidden = hidden
        store.recent = recent
    }

    fun launch(pkg: String) {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            toast("Impossible d'ouvrir cette app")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            recent = (listOf(pkg) + recent.filter { it != pkg }).take(10)
            store.markOpened(pkg)
            lastOpened = store.lastOpened()
            save()
        } catch (e: Exception) {
            toast("Impossible d'ouvrir cette app")
        }
    }

    fun togglePin(pkg: String) {
        if (pkg in favorites) {
            favorites = favorites.filter { it != pkg }
        } else {
            if (favoriteApps().size >= MAX_FAVORITES) {
                toast("Accueil plein : $MAX_FAVORITES apps maximum")
                return
            }
            favorites = favorites + pkg
        }
        save()
    }

    /** Déplace une app d'un cran, sur l'accueil (inFavorites) ou dans la grille. */
    fun move(pkg: String, delta: Int, inFavorites: Boolean) {
        val shown = if (inFavorites) favoriteApps().map { it.pkg } else visibleApps().map { it.pkg }
        val i = shown.indexOf(pkg)
        val j = i + delta
        if (i < 0 || j !in shown.indices) return
        val other = shown[j]
        val source = (if (inFavorites) favorites else order).toMutableList()
        val a = source.indexOf(pkg)
        val b = source.indexOf(other)
        if (a < 0 || b < 0) return
        source[a] = other
        source[b] = pkg
        if (inFavorites) favorites = source else order = source
        save()
    }

    fun hide(pkg: String) {
        hidden = hidden + pkg
        save()
        toast("App masquée. « + Ajouter une app » pour la retrouver")
    }

    fun unhide(pkg: String) {
        hidden = hidden - pkg
        save()
    }

    fun removeRecent(pkg: String) {
        recent = recent.filter { it != pkg }
        save()
    }

    fun openAppInfo(pkg: String) = startSafely(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
    )

    fun openTvSettings() = startSafely(Intent(Settings.ACTION_SETTINGS))

    private fun startSafely(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            toast("Impossible d'ouvrir cet écran")
        }
    }

    /** Charge les fonds d'écran ; advance = passer à l'image suivante (rotation à chaque ouverture). */
    fun loadWallpapers(advance: Boolean) {
        viewModelScope.launch {
            val uris = withContext(Dispatchers.IO) { queryWallpapers(context) }
            wallpaperCount = uris.size
            if (uris.isEmpty()) {
                wallpaper = null
                return@launch
            }
            var index = store.wallpaperIndex
            if (advance || index < 0) index += 1
            index = Math.floorMod(index, uris.size)
            store.wallpaperIndex = index
            withContext(Dispatchers.IO) { loadWallpaper(context, uris[index]) }?.let { wallpaper = it }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val MAX_FAVORITES = 6
    }
}
