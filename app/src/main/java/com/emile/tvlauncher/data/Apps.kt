package com.emile.tvlauncher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * Une app installée :
 * - banner : sa bannière TV officielle (affichée en couleur quand l'app est sélectionnée)
 * - icon : son icône classique
 * - logo : son logo détouré (fond transparent), affiché en filigrane blanc ; null si l'app n'en fournit pas
 */
data class AppEntry(
    val pkg: String,
    val label: String,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val logo: ImageBitmap?,
)

/** Liste toutes les apps lançables : apps TV d'abord, puis apps téléphone installées sur la TV. */
fun loadApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val tvApps = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0
    )
    val otherApps = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
    )

    val byPackage = LinkedHashMap<String, ResolveInfo>()
    (tvApps + otherApps).forEach { info ->
        val pkg = info.activityInfo.packageName
        if (pkg != context.packageName && pkg !in byPackage) byPackage[pkg] = info
    }

    return byPackage.values.map { info ->
        val activity = info.activityInfo
        val bannerDrawable = activity.loadBanner(pm) ?: activity.applicationInfo.loadBanner(pm)
        val banner = bannerDrawable?.let { d ->
            runCatching { d.toBitmap(320, 180).asImageBitmap() }.getOrNull()
        }
        val iconDrawable = runCatching { info.loadIcon(pm) }.getOrNull()
        val icon = iconDrawable?.let { d -> runCatching { d.toBitmap(144, 144).asImageBitmap() }.getOrNull() }
        AppEntry(
            pkg = activity.packageName,
            label = info.loadLabel(pm).toString(),
            banner = banner,
            icon = icon,
            logo = iconDrawable?.let { extractLogo(it) },
        )
    }
}

/**
 * Cherche un logo détouré : le calque monochrome (icônes à thème, Android 13+),
 * sinon le calque avant de l'icône adaptative, sinon l'icône si son fond est transparent.
 * On ne garde le résultat que s'il ressemble à un logo (ni vide, ni carré plein).
 */
private fun extractLogo(icon: Drawable): ImageBitmap? {
    val candidates = mutableListOf<Drawable>()
    if (icon is AdaptiveIconDrawable) {
        if (Build.VERSION.SDK_INT >= 33) icon.monochrome?.let { candidates += it }
        icon.foreground?.let { candidates += it }
    } else {
        candidates += icon
    }
    for (drawable in candidates) {
        val bitmap = runCatching { drawable.toBitmap(192, 192, Bitmap.Config.ARGB_8888) }.getOrNull() ?: continue
        val coverage = alphaCoverage(bitmap)
        if (coverage in 0.02f..0.55f) return bitmap.asImageBitmap()
    }
    return null
}

/** Part de pixels visibles dans l'image (0 = vide, 1 = carré plein). */
private fun alphaCoverage(bitmap: Bitmap): Float {
    val step = 4
    var visible = 0
    var total = 0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            if ((bitmap.getPixel(x, y) ushr 24) > 40) visible++
            total++
            x += step
        }
        y += step
    }
    return if (total == 0) 0f else visible.toFloat() / total
}

/** Apps épinglées au premier lancement, si elles sont installées. */
fun defaultFavorites(apps: List<AppEntry>): List<String> {
    val wanted = listOf("stremio", "netflix", "youtube", "canal", "prime video", "crunchyroll")
    return wanted.mapNotNull { key ->
        apps.firstOrNull { it.label.lowercase() == key }
            ?: apps.firstOrNull { it.label.lowercase().startsWith(key) }
            ?: apps.firstOrNull { it.label.lowercase().contains(key) }
    }.map { it.pkg }.distinct()
}
